package com.smartjobfinder.repository;

import com.smartjobfinder.entity.JobPosting;
import com.smartjobfinder.enums.DescriptionStatus;
import com.smartjobfinder.enums.MatchStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface JobPostingRepository extends JpaRepository<JobPosting, Long> {

    Optional<JobPosting> findBySourceAndExternalJobId(String source, String externalJobId);

    @Override
    @EntityGraph(attributePaths = "skillMatches")
    Optional<JobPosting> findById(Long id);

    List<JobPosting> findByNormalizedUrlHash(String normalizedUrlHash);

    @Query("SELECT j FROM JobPosting j WHERE LOWER(j.company) = LOWER(:company) AND LOWER(j.title) = LOWER(:title) AND LOWER(j.location) = LOWER(:location)")
    List<JobPosting> findByCompanyTitleLocation(@Param("company") String company,
                                               @Param("title") String title,
                                               @Param("location") String location);

    @EntityGraph(attributePaths = "skillMatches")
    List<JobPosting> findByMatchStatusOrderByPostedAtDesc(MatchStatus matchStatus);

    List<JobPosting> findByMatchScoreGreaterThanEqualOrderByMatchScoreDesc(BigDecimal minimumScore);

    long countByMatchStatus(MatchStatus matchStatus);

    long countBySource(String source);

    long countBySourceAndCompany(String source, String company);

    long countBySourceAndLocation(String source, String location);

    @Query("SELECT COUNT(j) FROM JobPosting j WHERE j.source = :source AND (j.title LIKE :separator OR LOWER(j.title) LIKE '%actively recruiting%' OR LOWER(j.title) LIKE '%easy apply%')")
    long countMergedTitles(@Param("source") String source, @Param("separator") String separator);

    List<JobPosting> findByDescriptionStatusNotAndMatchStatusNot(DescriptionStatus descriptionStatus, MatchStatus matchStatus);

    long countByDescriptionStatusNotAndMatchStatusNot(DescriptionStatus descriptionStatus, MatchStatus matchStatus);

    @Query("SELECT COUNT(j) FROM JobPosting j WHERE j.postedAt >= :since")
    long countPostedSince(@Param("since") LocalDateTime since);

    @EntityGraph(attributePaths = "skillMatches")
    List<JobPosting> findAllByOrderByCreatedAtDesc();
}

