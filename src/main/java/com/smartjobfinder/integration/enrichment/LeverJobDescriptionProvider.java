package com.smartjobfinder.integration.enrichment;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.enums.DescriptionSource;
import com.smartjobfinder.enums.PostedDateSource;
import com.smartjobfinder.integration.lever.LeverJobSource;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds descriptions on the Lever sites listed in LEVER_SITES, using Lever's public postings API. */
@Component
public class LeverJobDescriptionProvider implements JobDescriptionProvider {

    private static final Pattern POSTING_URL = Pattern.compile(
            "(?i)jobs\\.lever\\.co/([^/?#]+)/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    private final LeverJobSource lever;
    private final Map<String, List<DiscoveredJobDto>> siteJobs = new ConcurrentHashMap<>();
    /** A site that failed is not asked again in the same scan. */
    private final Map<String, Exception> failedSites = new ConcurrentHashMap<>();

    public LeverJobDescriptionProvider(LeverJobSource lever) {
        this.lever = lever;
    }

    @Override
    public DescriptionSource getSource() {
        return DescriptionSource.LEVER;
    }

    @Override
    public boolean isEnabled() {
        return lever.isEnabled();
    }

    @Override
    public void startScan() {
        siteJobs.clear();
        failedSites.clear();
    }

    /** Checks every site; a failed site is reported only when no other site has the job. */
    @Override
    public Optional<DescriptionMatch> findDescription(DiscoveredJobDto job) throws Exception {
        Matcher postingUrl = POSTING_URL.matcher(job.getOriginalUrl() != null ? job.getOriginalUrl() : "");
        boolean hasPostingId = postingUrl.find();
        Exception failure = null;
        for (BoardEntry site : lever.getSites()) {
            boolean relevant = hasPostingId
                    ? site.token().equalsIgnoreCase(postingUrl.group(1))
                    : JobMatchingRules.sameCompany(job.getCompany(), lever.companyName(site));
            if (!relevant) {
                continue;
            }
            List<DiscoveredJobDto> postings;
            try {
                postings = postings(site);
            } catch (Exception e) {
                failure = e;
                continue;
            }
            Optional<DiscoveredJobDto> match;
            String evidence;
            if (hasPostingId) {
                String id = postingUrl.group(2);
                match = postings.stream().filter(p -> id.equalsIgnoreCase(p.getExternalJobId())).findFirst();
                evidence = "Lever posting ID " + id;
            } else {
                match = JobMatchingRules.uniqueMatch(job.getTitle(), job.getLocation(), postings,
                        DiscoveredJobDto::getTitle, DiscoveredJobDto::getLocation);
                evidence = "same company and exact title on Lever site '" + site.token() + "'";
            }
            if (match.isPresent()) {
                DiscoveredJobDto posting = match.get();
                return Optional.of(new DescriptionMatch(DescriptionSource.LEVER, posting.getJobDescription(),
                        posting.getOriginalUrl(), posting.getPostedAt(),
                        posting.getPostedAt() != null ? PostedDateSource.LEVER : null,
                        posting.getLocation(), evidence, posting.getExternalJobId()));
            }
        }
        if (failure != null) {
            throw failure;
        }
        return Optional.empty();
    }

    private List<DiscoveredJobDto> postings(BoardEntry site) throws Exception {
        Exception failed = failedSites.get(site.token());
        if (failed != null) {
            throw failed;
        }
        List<DiscoveredJobDto> cached = siteJobs.get(site.token());
        if (cached == null) {
            try {
                cached = lever.fetchSiteJobs(site);
            } catch (Exception e) {
                failedSites.put(site.token(), e);
                throw e;
            }
            siteJobs.put(site.token(), cached);
        }
        return cached;
    }
}
