package com.smartjobfinder.service.job;

import com.smartjobfinder.dto.DiscoveredJobDto;
import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.enums.JobSourceType;
import com.smartjobfinder.repository.JobPostingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobDeduplicationServiceTest {

    @Mock
    private JobPostingRepository jobPostingRepository;

    private JobDeduplicationService service;

    @BeforeEach
    void setUp() {
        service = new JobDeduplicationService(jobPostingRepository);
    }

    @Test
    @DisplayName("Should detect duplicate by source and external job ID")
    void testDuplicateBySourceAndExternalId() {
        DiscoveredJobDto dto = new DiscoveredJobDto();
        dto.setSource(JobSourceType.LINKEDIN_EMAIL);
        dto.setExternalJobId("123456");

        JobPosting existing = new JobPosting();
        existing.setId(1L);

        when(jobPostingRepository.findBySourceAndExternalJobId("LINKEDIN_EMAIL", "123456"))
                .thenReturn(Optional.of(existing));

        Optional<JobPosting> result = service.findDuplicate(dto);
        assertTrue(result.isPresent());
    }

    @Test
    @DisplayName("Should detect duplicate by normalized URL")
    void testDuplicateByNormalizedUrl() {
        DiscoveredJobDto dto = new DiscoveredJobDto();
        dto.setSource(JobSourceType.LINKEDIN_EMAIL);
        dto.setExternalJobId("diff-id");
        dto.setNormalizedUrl("https://www.linkedin.com/jobs/view/999999");

        JobPosting existing = new JobPosting();
        existing.setId(2L);
        existing.setNormalizedUrl("https://www.linkedin.com/jobs/view/999999");

        when(jobPostingRepository.findBySourceAndExternalJobId("LINKEDIN_EMAIL", "diff-id"))
                .thenReturn(Optional.empty());
        when(jobPostingRepository.findByNormalizedUrlHash(
                com.smartjobfinder.util.UrlNormalizationUtils.sha256Hex("https://www.linkedin.com/jobs/view/999999")))
                .thenReturn(List.of(existing));

        Optional<JobPosting> result = service.findDuplicate(dto);
        assertTrue(result.isPresent());
    }

    @Test
    @DisplayName("Should detect duplicate by Company, Title and Location")
    void testDuplicateByCompanyTitleLocation() {
        DiscoveredJobDto dto = new DiscoveredJobDto();
        dto.setSource(JobSourceType.MANUAL);
        dto.setTitle("Java Backend Developer");
        dto.setCompany("Infosys");
        dto.setLocation("Chennai");

        JobPosting existing = new JobPosting();
        existing.setId(3L);

        when(jobPostingRepository.findByCompanyTitleLocation("Infosys", "Java Backend Developer", "Chennai"))
                .thenReturn(List.of(existing));

        Optional<JobPosting> result = service.findDuplicate(dto);
        assertTrue(result.isPresent());
    }

    @Test
    @DisplayName("Should return empty when no duplicate exists")
    void testNoDuplicate() {
        DiscoveredJobDto dto = new DiscoveredJobDto();
        dto.setSource(JobSourceType.LINKEDIN_EMAIL);
        dto.setExternalJobId("brand-new-id");
        dto.setNormalizedUrl("https://www.linkedin.com/jobs/view/new");
        dto.setCompany("New Company");
        dto.setTitle("New Role");
        dto.setLocation("Chennai");

        when(jobPostingRepository.findBySourceAndExternalJobId("LINKEDIN_EMAIL", "brand-new-id"))
                .thenReturn(Optional.empty());
        when(jobPostingRepository.findByNormalizedUrlHash(
                com.smartjobfinder.util.UrlNormalizationUtils.sha256Hex("https://www.linkedin.com/jobs/view/new")))
                .thenReturn(Collections.emptyList());
        when(jobPostingRepository.findByCompanyTitleLocation("New Company", "New Role", "Chennai"))
                .thenReturn(Collections.emptyList());

        Optional<JobPosting> result = service.findDuplicate(dto);
        assertFalse(result.isPresent());
    }

    @Test
    @DisplayName("Should keep jobs apart when one source gives them different IDs")
    void testDifferentExternalIdsAreDifferentJobs() {
        DiscoveredJobDto dto = new DiscoveredJobDto();
        dto.setSource(JobSourceType.GREENHOUSE);
        dto.setExternalJobId("222");
        dto.setNormalizedUrl("https://www.acme.com/careers");
        dto.setCompany("Acme");
        dto.setTitle("Java Developer");
        dto.setLocation("Chennai");

        JobPosting other = new JobPosting();
        other.setSource("GREENHOUSE");
        other.setExternalJobId("111");

        other.setNormalizedUrl("https://www.acme.com/careers");
        when(jobPostingRepository.findBySourceAndExternalJobId("GREENHOUSE", "222")).thenReturn(Optional.empty());
        when(jobPostingRepository.findByNormalizedUrlHash(
                com.smartjobfinder.util.UrlNormalizationUtils.sha256Hex("https://www.acme.com/careers")))
                .thenReturn(List.of(other));
        when(jobPostingRepository.findByCompanyTitleLocation("Acme", "Java Developer", "Chennai")).thenReturn(List.of(other));

        assertFalse(service.findDuplicate(dto).isPresent());
    }
}
