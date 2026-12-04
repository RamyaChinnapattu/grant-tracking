package com.grantora.repository;

import com.grantora.entity.BatchReleaseStatus;
import com.grantora.entity.DisbursementReleaseBatch;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DisbursementReleaseBatchRepository extends JpaRepository<DisbursementReleaseBatch, Long> {

    List<DisbursementReleaseBatch> findAllByOrderByCreatedAtDesc();

    List<DisbursementReleaseBatch> findByStatusOrderByCreatedAtDesc(BatchReleaseStatus status);

    boolean existsByReleaseReference(String releaseReference);

    boolean existsByBatchCode(String batchCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM DisbursementReleaseBatch b WHERE b.id = :id")
    Optional<DisbursementReleaseBatch> findByIdForUpdate(@Param("id") Long id);
}
