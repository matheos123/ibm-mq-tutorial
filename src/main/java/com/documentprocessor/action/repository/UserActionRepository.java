package com.documentprocessor.action.repository;

import com.documentprocessor.action.entity.UserActionRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link UserActionRecord}.
 */
@Repository
public interface UserActionRepository extends JpaRepository<UserActionRecord, UUID> {

    Optional<UserActionRecord> findByEventId(String eventId);

    List<UserActionRecord> findByUserIdOrderByCreatedAtDesc(String userId);
}
