package com.grantora.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "disbursement_batch_items", uniqueConstraints = {
        @UniqueConstraint(name = "uk_batch_item_active_installment", columnNames = { "active_installment_lock" })
})
public class DisbursementBatchItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false)
    private DisbursementReleaseBatch batch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private DisbursementPlan plan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "installment_id", nullable = false)
    private DisbursementInstallment installment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private GrantApplication application;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "beneficiary_id", nullable = false)
    private Beneficiary beneficiary;

    @Column(name = "allocated_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal allocatedAmount;

    @Column(name = "released_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal releasedAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_status", nullable = false, length = 30)
    private BatchReleaseStatus itemStatus = BatchReleaseStatus.READY_FOR_RELEASE;

    /**
     * Uniqueness lock column populated as "INST-" + installment.getId() while this item
     * is part of an active/pending/on-hold/released batch, and cleared (NULL) on REJECTED.
     * Prevents duplicate or concurrent batches from claiming the same stage installment.
     */
    @Column(name = "active_installment_lock", length = 80)
    private String activeInstallmentLock;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public DisbursementReleaseBatch getBatch() { return batch; }
    public void setBatch(DisbursementReleaseBatch batch) { this.batch = batch; }

    public DisbursementPlan getPlan() { return plan; }
    public void setPlan(DisbursementPlan plan) { this.plan = plan; }

    public DisbursementInstallment getInstallment() { return installment; }
    public void setInstallment(DisbursementInstallment installment) { this.installment = installment; }

    public GrantApplication getApplication() { return application; }
    public void setApplication(GrantApplication application) { this.application = application; }

    public Beneficiary getBeneficiary() { return beneficiary; }
    public void setBeneficiary(Beneficiary beneficiary) { this.beneficiary = beneficiary; }

    public BigDecimal getAllocatedAmount() { return allocatedAmount; }
    public void setAllocatedAmount(BigDecimal allocatedAmount) { this.allocatedAmount = allocatedAmount; }

    public BigDecimal getReleasedAmount() { return releasedAmount; }
    public void setReleasedAmount(BigDecimal releasedAmount) { this.releasedAmount = releasedAmount; }

    public BatchReleaseStatus getItemStatus() { return itemStatus; }
    public void setItemStatus(BatchReleaseStatus itemStatus) { this.itemStatus = itemStatus; }

    public String getActiveInstallmentLock() { return activeInstallmentLock; }
    public void setActiveInstallmentLock(String activeInstallmentLock) { this.activeInstallmentLock = activeInstallmentLock; }
}
