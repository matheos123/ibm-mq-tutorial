package com.documentprocessor.log.repository;

import com.documentprocessor.log.entity.ProcessingLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ProcessingLog} audit records.
 */
@Repository
public interface ProcessingLogRepository extends JpaRepository<ProcessingLog, UUID> {

    List<ProcessingLog> findByActionRequestIdOrderByCreatedAtAsc(UUID actionRequestId);

    List<ProcessingLog> findByCorrelationId(String correlationId);

    List<ProcessingLog> findByMessageId(String messageId);
}
