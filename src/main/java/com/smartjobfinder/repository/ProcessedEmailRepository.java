package com.smartjobfinder.repository;

import com.smartjobfinder.entity.ProcessedEmail;
import com.smartjobfinder.enums.GmailMessageStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProcessedEmailRepository extends JpaRepository<ProcessedEmail, Long> {

    boolean existsByMessageId(String messageId);

    Optional<ProcessedEmail> findByMessageId(String messageId);

    List<ProcessedEmail> findByMessageIdIn(Collection<String> messageIds);

    long countByStatusIn(Collection<GmailMessageStatus> statuses);

    List<ProcessedEmail> findByStatusAndIdGreaterThanOrderByIdAsc(GmailMessageStatus status, Long afterId, Pageable page);
}

