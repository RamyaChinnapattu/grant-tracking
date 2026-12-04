package com.grantora.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "disbursement_release_batches", uniqueConstraints = {
        @UniqueConstraint(name = "uk_release_batch_code", columnNames = { "batch_code" }),
        @UniqueConstraint(name = "uk_release_batch_reference", columnNames = { "release_reference" })
})
public class DisbursementReleaseBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "batch_code", nullable = false, length = 60)
    private String batchCode;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scheme_id", nullable = false)
    private Scheme scheme;

    @Column(name = "stage_number", nullable = false)
    private Integer stageNumber;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "planned_release_date")
    private LocalDate plannedReleaseDate;

    @Column(name = "actual_release_date")
    private LocalDateTime actualReleaseDate;

    @Column(name = "total_batch_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalBatchAmount;

    @Column(name = "released_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal releasedAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private BatchReleaseStatus status = BatchReleaseStatus.READY_FOR_RELEASE;

    @Column(name = "release_reference", length = 100)
    private String releaseReference;

    @Column(name = "payment_method", length = 50)
    private String paymentMethod;

    @Column(name = "release_instruction_note", length = 300)
    private String releaseInstructionNote;

    @Column(name = "remarks", columnDefinition = "TEXT")
    private String remarks;

    @Column(name = "decision_reason", columnDefinition = "TEXT")
    private String decisionReason;

    @Column(name = "condition_summary", length = 500)
    private String conditionSummary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "prepared_by_user_id")
    private User preparedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_by_user_id")
    private User confirmedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @OneToMany(mappedBy = "batch", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<DisbursementBatchItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "batch", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("occurredAt ASC")
    private List<DisbursementReleaseTransaction> transactions = new ArrayList<>();

    @PrePersist
    void prePersist() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (updatedAt == null) updatedAt = LocalDateTime.now();
        if (releasedAmount == null) releasedAmount = BigDecimal.ZERO;
        if (version == null) version = 0L;
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getBatchCode() { return batchCode; }
    public void setBatchCode(String batchCode) { this.batchCode = batchCode; }

    public Scheme getScheme() { return scheme; }
    public void setScheme(Scheme scheme) { this.scheme = scheme; }

    public Integer getStageNumber() { return stageNumber; }
    public void setStageNumber(Integer stageNumber) { this.stageNumber = stageNumber; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public LocalDate getPlannedReleaseDate() { return plannedReleaseDate; }
    public void setPlannedReleaseDate(LocalDate plannedReleaseDate) { this.plannedReleaseDate = plannedReleaseDate; }

    public LocalDateTime getActualReleaseDate() { return actualReleaseDate; }
    public void setActualReleaseDate(LocalDateTime actualReleaseDate) { this.actualReleaseDate = actualReleaseDate; }

    public BigDecimal getTotalBatchAmount() { return totalBatchAmount; }
    public void setTotalBatchAmount(BigDecimal totalBatchAmount) { this.totalBatchAmount = totalBatchAmount; }

    public BigDecimal getReleasedAmount() { return releasedAmount; }
    public void setReleasedAmount(BigDecimal releasedAmount) { this.releasedAmount = releasedAmount; }

    public BatchReleaseStatus getStatus() { return status; }
    public void setStatus(BatchReleaseStatus status) { this.status = status; }

    public String getReleaseReference() { return releaseReference; }
    public void setReleaseReference(String releaseReference) { this.releaseReference = releaseReference; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getReleaseInstructionNote() { return releaseInstructionNote; }
    public void setReleaseInstructionNote(String releaseInstructionNote) { this.releaseInstructionNote = releaseInstructionNote; }

    public String getRemarks() { return remarks; }
    public void setRemarks(String remarks) { this.remarks = remarks; }

    public String getDecisionReason() { return decisionReason; }
    public void setDecisionReason(String decisionReason) { this.decisionReason = decisionReason; }

    public String getConditionSummary() { return conditionSummary; }
    public void setConditionSummary(String conditionSummary) { this.conditionSummary = conditionSummary; }

    public User getPreparedBy() { return preparedBy; }
    public void setPreparedBy(User preparedBy) { this.preparedBy = preparedBy; }

    public User getConfirmedBy() { return confirmedBy; }
    public void setConfirmedBy(User confirmedBy) { this.confirmedBy = confirmedBy; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(LocalDateTime confirmedAt) { this.confirmedAt = confirmedAt; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public List<DisbursementBatchItem> getItems() { return items; }
    public void addItem(DisbursementBatchItem item) {
        item.setBatch(this);
        this.items.add(item);
    }

    public List<DisbursementReleaseTransaction> getTransactions() { return transactions; }
    public void addTransaction(DisbursementReleaseTransaction tx) {
        tx.setBatch(this);
        this.transactions.add(tx);
    }
}
