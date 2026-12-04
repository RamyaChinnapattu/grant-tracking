package com.grantora.repository;

import com.grantora.entity.BeneficiaryEmailLog;
import com.grantora.entity.EmailDeliveryStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface BeneficiaryEmailLogRepository extends JpaRepository<BeneficiaryEmailLog, Long> {

    boolean existsByIdempotencyKey(String idempotencyKey);

    Optional<BeneficiaryEmailLog> findByIdempotencyKey(String idempotencyKey);

    List<BeneficiaryEmailLog> findByBeneficiaryIdOrderByCreatedAtDesc(Long beneficiaryId);

    List<BeneficiaryEmailLog> findByApplicationIdOrderByCreatedAtDesc(Long applicationId);

    List<BeneficiaryEmailLog> findAllByOrderByCreatedAtDesc();

    List<BeneficiaryEmailLog> findByStatusInOrderByCreatedAtDesc(Collection<EmailDeliveryStatus> statuses);

    long countByStatusIn(Collection<EmailDeliveryStatus> statuses);

    @Query("""
            SELECT l FROM BeneficiaryEmailLog l
            WHERE l.status IN :statuses
              AND l.attemptCount < :maxAttempts
              AND (l.nextRetryAt IS NULL OR l.nextRetryAt <= :now)
            ORDER BY l.createdAt ASC
            """)
    List<BeneficiaryEmailLog> findRetryEligible(
            @Param("statuses") Collection<EmailDeliveryStatus> statuses,
            @Param("maxAttempts") int maxAttempts,
            @Param("now") LocalDateTime now);
}
