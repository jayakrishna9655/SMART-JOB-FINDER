package com.smartjobfinder.integration.gmail;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp;
import com.google.api.client.extensions.java6.auth.oauth2.VerificationCodeReceiver;
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.GmailScopes;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.Message;
import com.smartjobfinder.config.JobFinderProperties;
import com.smartjobfinder.exception.JobFinderException;
import com.smartjobfinder.integration.http.RetryPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class GmailClientService {

    private static final Logger log = LoggerFactory.getLogger(GmailClientService.class);
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();
    private static final List<String> SCOPES = Collections.singletonList(GmailScopes.GMAIL_READONLY);
    private static final String USER_ID = "user";
    private static final long AUTHORIZE_TIMEOUT_MINUTES = 5;
    /** The most message IDs Gmail returns per page. */
    private static final int PAGE_SIZE = 500;
    private static final String AUTHORIZE_HINT = "Call POST /api/gmail/authorize and sign in with Google to authorize Gmail again.";

    private static final java.util.Set<String> QUOTA_REASONS = java.util.Set.of(
            "ratelimitexceeded", "userratelimitexceeded", "rate_limit_exceeded", "quotaexceeded", "dailylimitexceeded");

    /** Gmail requests made since the last reset, and the quota they are estimated to cost. */
    public record GmailUsage(int fullMessageRequests, int listRequests, int rateLimitErrors, int estimatedQuotaUnits) {
    }

    private final JobFinderProperties properties;
    private final GmailRateLimiter rateLimiter;
    private final ReentrantLock authorizeLock = new ReentrantLock();
    /** Held for each full message request, so two never run at the same time. */
    private final ReentrantLock fullMessageLock = new ReentrantLock(true);
    private final AtomicInteger fullMessageRequests = new AtomicInteger();
    private final AtomicInteger listRequests = new AtomicInteger();
    private final AtomicInteger rateLimitErrors = new AtomicInteger();
    private volatile Gmail gmailService;

    @Autowired
    public GmailClientService(JobFinderProperties properties, GmailRateLimiter rateLimiter) {
        this.properties = properties;
        this.rateLimiter = rateLimiter;
    }

    GmailClientService(JobFinderProperties properties) {
        this(properties, new GmailRateLimiter(properties));
    }

    public void resetUsage() {
        fullMessageRequests.set(0);
        listRequests.set(0);
        rateLimitErrors.set(0);
    }

    public GmailUsage usage() {
        JobFinderProperties.Gmail.RateLimit costs = properties.getGmail().getRateLimit();
        int full = fullMessageRequests.get();
        int list = listRequests.get();
        return new GmailUsage(full, list, rateLimitErrors.get(),
                full * costs.getFullMessageQuotaUnits() + list * costs.getListQuotaUnits());
    }

    public boolean isConfigured() {
        String credsPath = properties.getGmail().getCredentialsPath();
        File credsFile = new File(credsPath);
        return credsFile.exists() && credsFile.isFile() && credsFile.length() > 0;
    }

    public synchronized Gmail getGmailService() {
        if (gmailService != null) {
            return gmailService;
        }

        if (!isConfigured()) {
            throw new JobFinderException("Gmail OAuth credentials file not found at: "
                    + properties.getGmail().getCredentialsPath() + ". Please follow GMAIL_OAUTH_SETUP.md to configure.");
        }

        try {
            final HttpTransport httpTransport = newTransport();
            // Scans run unattended, so never wait for a browser sign-in here
            Credential credential = buildFlow(httpTransport).loadCredential(USER_ID);
            if (credential == null) {
                throw new JobFinderException("Gmail is not authorized yet: no saved sign-in in "
                        + new File(properties.getGmail().getTokensDir()).getAbsolutePath() + ". " + AUTHORIZE_HINT);
            }

            gmailService = new Gmail.Builder(httpTransport, JSON_FACTORY, credential)
                    .setApplicationName(properties.getGmail().getApplicationName())
                    .build();

            log.info("Gmail service initialized successfully with read-only permissions.");
            return gmailService;
        } catch (IOException | GeneralSecurityException e) {
            throw new JobFinderException("Failed to initialize Gmail service: " + e.getMessage(), e);
        }
    }

    /** Opens the Google sign-in flow and replaces any stored token. Blocks until sign-in finishes or times out. */
    public void authorizeInteractively() {
        if (!isConfigured()) {
            throw new JobFinderException("Gmail OAuth credentials file not found at: " + properties.getGmail().getCredentialsPath());
        }
        if (!authorizeLock.tryLock()) {
            throw new JobFinderException("Gmail authorization is already in progress.");
        }

        ExecutorService executor = Executors.newSingleThreadExecutor();
        VerificationCodeReceiver receiver = newReceiver();
        try {
            GoogleAuthorizationCodeFlow flow = buildFlow(newTransport());

            Future<Credential> result = executor.submit(() -> signInAndStoreToken(flow, receiver));
            result.get(AUTHORIZE_TIMEOUT_MINUTES, TimeUnit.MINUTES);

            synchronized (this) {
                gmailService = null;
            }
            log.info("Gmail authorization completed.");
        } catch (TimeoutException e) {
            throw new JobFinderException("Gmail sign-in was not completed within " + AUTHORIZE_TIMEOUT_MINUTES + " minutes.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new JobFinderException("Gmail authorization was interrupted.", e);
        } catch (IOException | GeneralSecurityException | ExecutionException e) {
            throw new JobFinderException("Gmail authorization failed: " + e.getMessage(), e);
        } finally {
            stopQuietly(receiver);
            executor.shutdownNow();
            authorizeLock.unlock();
        }
    }

    /** The old token stays saved until the new one replaces it, so a failed sign-in cannot lose it. */
    private Credential signInAndStoreToken(GoogleAuthorizationCodeFlow flow, VerificationCodeReceiver receiver) throws IOException {
        String redirectUri = receiver.getRedirectUri();
        openBrowser(flow.newAuthorizationUrl().setRedirectUri(redirectUri).build());
        String code = receiver.waitForCode();
        TokenResponse token = flow.newTokenRequest(code).setRedirectUri(redirectUri).execute();
        return flow.createAndStoreCredential(token, USER_ID);
    }

    HttpTransport newTransport() throws IOException, GeneralSecurityException {
        return GoogleNetHttpTransport.newTrustedTransport();
    }

    VerificationCodeReceiver newReceiver() {
        return new LocalServerReceiver.Builder().setPort(8888).build();
    }

    void openBrowser(String url) {
        AuthorizationCodeInstalledApp.browse(url);
    }

    /** Lists message IDs only (messages.list), which is cheap; not paced by the full message limiter. */
    public List<Message> fetchMessages(String query, long maxResults) {
        rateLimiter.checkNotCoolingDown();
        Gmail service = getGmailService();
        return listAllPages(maxResults, pageToken -> withRetry("Error querying Gmail messages", () -> {
            listRequests.incrementAndGet();
            return service.users().messages().list("me")
                    .setQ(query)
                    .setMaxResults((long) PAGE_SIZE)
                    .setPageToken(pageToken)
                    .execute();
        }));
    }

    interface PageFetcher {
        ListMessagesResponse fetch(String pageToken);
    }

    /** Follows Gmail's page tokens, newest first, until there are no more pages or the limit is reached. */
    static List<Message> listAllPages(long maxResults, PageFetcher fetcher) {
        List<Message> all = new ArrayList<>();
        String pageToken = null;
        do {
            ListMessagesResponse page = fetcher.fetch(pageToken);
            if (page.getMessages() != null) {
                for (Message message : page.getMessages()) {
                    if (all.size() >= maxResults) {
                        return all;
                    }
                    all.add(message);
                }
            }
            pageToken = page.getNextPageToken();
        } while (pageToken != null && all.size() < maxResults);
        return all;
    }

    /**
     * Reads one full message (messages.get, format=full). Requests are made one at a time
     * and paced by the shared rate limiter, whichever thread calls.
     */
    public Message getMessageDetails(String messageId) {
        Gmail service = getGmailService();
        fullMessageLock.lock();
        try {
            Message message = withRetry("Error retrieving Gmail message " + messageId, () -> {
                rateLimiter.acquire();
                fullMessageRequests.incrementAndGet();
                return service.users().messages().get("me", messageId)
                        .setFormat("full")
                        .execute();
            });
            rateLimiter.recordSuccess();
            return message;
        } finally {
            fullMessageLock.unlock();
        }
    }

    /** True for Gmail's rate limit and quota errors, which come as HTTP 429 or as HTTP 403 with a quota reason. */
    static boolean isQuotaError(GoogleJsonResponseException e) {
        if (e.getStatusCode() == 429) {
            return true;
        }
        if (e.getStatusCode() != 403) {
            return false;
        }
        com.google.api.client.googleapis.json.GoogleJsonError details = e.getDetails();
        if (details != null) {
            if (details.getErrors() != null) {
                for (com.google.api.client.googleapis.json.GoogleJsonError.ErrorInfo info : details.getErrors()) {
                    if (info.getReason() != null && QUOTA_REASONS.contains(info.getReason().toLowerCase())) {
                        return true;
                    }
                }
            }
            if (details.getDetails() != null) {
                for (com.google.api.client.googleapis.json.GoogleJsonError.Details detail : details.getDetails()) {
                    if (detail.getReason() != null && QUOTA_REASONS.contains(detail.getReason().toLowerCase())) {
                        return true;
                    }
                }
            }
        }
        // Newer errors carry the quota name only in the raw response, e.g. quota_limit: totalQueryCostPerMinutePerUser
        String content = e.getContent() != null ? e.getContent() : e.getMessage();
        return content != null && (content.contains("RATE_LIMIT_EXCEEDED") || content.contains("rateLimitExceeded")
                || content.contains("userRateLimitExceeded") || content.contains("totalQueryCostPerMinutePerUser"));
    }

    interface GmailCall<T> {
        T run() throws IOException, InterruptedException;
    }

    /**
     * Retries as RetryPolicy allows: network failures and Google server errors with exponential backoff,
     * a rate limit only when Google says how long to wait. A refused or expired sign-in fails at once.
     */
    <T> T withRetry(String context, GmailCall<T> call) {
        for (int attempt = 1; ; attempt++) {
            IOException failure;
            int status;
            String retryAfter = null;
            try {
                return call.run();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new JobFinderException(context + ": interrupted while waiting for the Gmail rate limit", e);
            } catch (GoogleJsonResponseException e) {
                failure = e;
                status = e.getStatusCode();
                retryAfter = e.getHeaders() != null ? e.getHeaders().getFirstHeaderStringValue("Retry-After") : null;
                if (isQuotaError(e)) {
                    // Not a sign-in problem: keep the client and token, stop asking, and continue on a later scan
                    rateLimitErrors.incrementAndGet();
                    long retryAfterMs = Math.max(0, RetryPolicy.parseRetryAfterMillis(retryAfter, Instant.now()));
                    Instant resumeAfter = rateLimiter.recordQuotaError(retryAfterMs);
                    throw new GmailQuotaException(context + ": Gmail quota reached (HTTP " + status + "). "
                            + "Paused until " + resumeAfter + "; the rest continues on the next scan.", resumeAfter, e);
                }
                if (status == 404) {
                    throw new GmailMessageGoneException(context + ": the email no longer exists in Gmail.", e);
                }
            } catch (IOException e) {
                failure = e;
                status = RetryPolicy.NO_RESPONSE;
            }
            long delay = RetryPolicy.delayBeforeRetry(attempt, status, retryAfter, Instant.now());
            if (delay < 0) {
                log.warn("{} (attempt {}): {}; giving up.", context, attempt, failure.getMessage());
                throw gmailFailure(context, failure);
            }
            log.warn("{} (attempt {}): {}; trying again in {} ms.", context, attempt, failure.getMessage(), delay);
            try {
                pause(delay);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw gmailFailure(context, failure);
            }
        }
    }

    void pause(long millis) throws InterruptedException {
        Thread.sleep(millis);
    }

    private JobFinderException gmailFailure(String context, IOException cause) {
        // The cached client may hold a dead token; rebuild it on the next scan
        synchronized (this) {
            gmailService = null;
        }
        return new JobFinderException(context + ": " + cause.getMessage()
                + ". If the token expired or was revoked: " + AUTHORIZE_HINT, cause);
    }

    private GoogleAuthorizationCodeFlow buildFlow(HttpTransport httpTransport) throws IOException {
        GoogleClientSecrets clientSecrets;
        try (InputStreamReader reader = new InputStreamReader(
                new FileInputStream(properties.getGmail().getCredentialsPath()), StandardCharsets.UTF_8)) {
            clientSecrets = GoogleClientSecrets.load(JSON_FACTORY, reader);
        }

        File tokensFolder = new File(properties.getGmail().getTokensDir());
        if (!tokensFolder.exists()) {
            tokensFolder.mkdirs();
        }

        return new GoogleAuthorizationCodeFlow.Builder(httpTransport, JSON_FACTORY, clientSecrets, SCOPES)
                .setDataStoreFactory(new FileDataStoreFactory(tokensFolder))
                .setAccessType("offline")
                .setApprovalPrompt("force")
                .build();
    }

    private void stopQuietly(VerificationCodeReceiver receiver) {
        try {
            receiver.stop();
        } catch (IOException e) {
            log.warn("Could not stop Gmail sign-in receiver: {}", e.getMessage());
        }
    }
}
