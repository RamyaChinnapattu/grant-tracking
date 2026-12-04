package com.grantora.repository;

import com.grantora.entity.DisbursementReleaseTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisbursementReleaseTransactionRepository extends JpaRepository<DisbursementReleaseTransaction, Long> {

    List<DisbursementReleaseTransaction> findAllByOrderByOccurredAtDesc();

    List<DisbursementReleaseTransaction> findByPlan_IdOrderByOccurredAtDesc(Long planId);

    List<DisbursementReleaseTransaction> findByBatch_IdOrderByOccurredAtAsc(Long batchId);
}
