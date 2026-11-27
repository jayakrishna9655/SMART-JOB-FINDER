package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.integration.greenhouse.GreenhouseJobSource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds descriptions on the Greenhouse boards listed in GREENHOUSE_BOARDS, using Greenhouse's public board API. */
@Component
public class GreenhouseJobDescriptionProvider implements JobDescriptionProvider {

    private static final Pattern BOARD_JOB_URL = Pattern.compile("(?i)greenhouse\\.io/[^/?#]+/jobs/(\\d+)");
    private static final Pattern GH_JID_PARAM = Pattern.compile("(?i)[?&]gh_jid=(\\d+)");

    private final GreenhouseJobSource greenhouse;
    private final Map<String, List<DiscoveredJobDto>> boardJobs = new ConcurrentHashMap<>();
    /** A board that failed is not asked again in the same scan. */
    private final Map<String, Exception> failedBoards = new ConcurrentHashMap<>();

    public GreenhouseJobDescriptionProvider(GreenhouseJobSource greenhouse) {
        this.greenhouse = greenhouse;
    }

    @Override
    public DescriptionSource getSource() {
        return DescriptionSource.GREENHOUSE;
    }

    @Override
    public boolean isEnabled() {
        return greenhouse.isEnabled();
    }

    @Override
    public void startScan() {
        boardJobs.clear();
        failedBoards.clear();
    }

    /** Checks every board; a failed board is reported only when no other board has the job. */
    @Override
    public Optional<DescriptionMatch> findDescription(DiscoveredJobDto job) throws Exception {
        Optional<String> postingId = postingId(job.getOriginalUrl());
        Exception failure = null;
        for (BoardEntry board : greenhouse.getBoards()) {
            boolean relevant = postingId.isPresent() || JobMatchingRules.sameCompany(job.getCompany(), greenhouse.companyName(board));
            if (!relevant) {
                continue;
            }
            List<DiscoveredJobDto> postings;
            try {
                postings = postings(board);
            } catch (Exception e) {
                failure = e;
                continue;
            }
            Optional<DiscoveredJobDto> match;
            String evidence;
            if (postingId.isPresent()) {
                // The job address names a Greenhouse job, so its ID decides
                match = postings.stream().filter(p -> postingId.get().equals(p.getExternalJobId())).findFirst();
                evidence = "Greenhouse job ID " + postingId.get();
            } else {
                match = JobMatchingRules.uniqueMatch(job.getTitle(), job.getLocation(), postings,
                        DiscoveredJobDto::getTitle, DiscoveredJobDto::getLocation);
                evidence = "same company and exact title on Greenhouse board '" + board.token() + "'";
            }
            if (match.isPresent()) {
                DiscoveredJobDto posting = match.get();
                return Optional.of(new DescriptionMatch(DescriptionSource.GREENHOUSE, posting.getJobDescription(),
                        posting.getOriginalUrl(), posting.getPostedAt(),
                        posting.getPostedAt() != null ? PostedDateSource.GREENHOUSE : null,
                        posting.getLocation(), evidence, posting.getExternalJobId()));
            }
        }
        if (failure != null) {
            throw failure;
        }
        return Optional.empty();
    }

    private List<DiscoveredJobDto> postings(BoardEntry board) throws Exception {
        Exception failed = failedBoards.get(board.token());
        if (failed != null) {
            throw failed;
        }
        List<DiscoveredJobDto> cached = boardJobs.get(board.token());
        if (cached == null) {
            try {
                cached = greenhouse.fetchBoardJobs(board);
            } catch (Exception e) {
                failedBoards.put(board.token(), e);
                throw e;
            }
            boardJobs.put(board.token(), cached);
        }
        return cached;
    }

    static Optional<String> postingId(String url) {
        if (url == null) {
            return Optional.empty();
        }
        for (Pattern pattern : List.of(BOARD_JOB_URL, GH_JID_PARAM)) {
            Matcher matcher = pattern.matcher(url);
            if (matcher.find()) {
                return Optional.of(matcher.group(1));
            }
        }
        return Optional.empty();
    }
}
