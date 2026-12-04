package com.grantora.repository;

import com.grantora.entity.BatchReleaseStatus;
import com.grantora.entity.DisbursementBatchItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DisbursementBatchItemRepository extends JpaRepository<DisbursementBatchItem, Long> {

    List<DisbursementBatchItem> findByPlan_IdOrderByIdAsc(Long planId);

    List<DisbursementBatchItem> findByInstallment_IdOrderByIdAsc(Long installmentId);

    Optional<DisbursementBatchItem> findFirstByInstallment_IdAndItemStatusInOrderByIdDesc(
            Long installmentId, Collection<BatchReleaseStatus> statuses);

    boolean existsByActiveInstallmentLock(String activeInstallmentLock);

    boolean existsByPlan_IdAndItemStatus(Long planId, BatchReleaseStatus status);
}
