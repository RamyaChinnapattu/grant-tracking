package com.grantora.repository;

import com.grantora.entity.GrantApplication;
import com.grantora.entity.GrantApplicationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GrantApplicationRepository
        extends JpaRepository<GrantApplication, Long> {

    boolean existsByBeneficiary_IdAndScheme_Id(Long beneficiaryId, Long schemeId);

    boolean existsByScheme_Id(Long schemeId);

    List<GrantApplication> findByScheme_Id(Long schemeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select application from GrantApplication application where application.id = :id")
    Optional<GrantApplication> findByIdForUpdate(@Param("id") Long id);

    List<GrantApplication> findAllByOrderByIdDesc();

    Page<GrantApplication> findAllByOrderByIdDesc(Pageable pageable);

    Page<GrantApplication> findAllByStatusOrderByIdDesc(
            GrantApplicationStatus status, Pageable pageable);

    List<GrantApplication> findByBeneficiary_IdOrderByIdDesc(Long beneficiaryId);

    List<GrantApplication> findByAssignedOfficer_IdAndStatusInOrderByIdDesc(
            Long officerId, List<GrantApplicationStatus> statuses);

    long countByStatus(GrantApplicationStatus status);

    @Query("""
            SELECT COUNT(a.id)
            FROM GrantApplication a
            WHERE a.submittedAt IS NOT NULL
              AND (:start IS NULL OR a.submittedAt >= :start)
              AND (:end IS NULL OR a.submittedAt < :end)
            """)
    long countSubmittedInRange(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT COUNT(a.id)
            FROM GrantApplication a
            WHERE a.submittedAt IS NOT NULL
              AND a.status IN :statuses
              AND (:start IS NULL OR a.submittedAt >= :start)
              AND (:end IS NULL OR a.submittedAt < :end)
            """)
    long countSubmittedByStatusInRange(
            @Param("statuses") Collection<GrantApplicationStatus> statuses,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT a.status, COUNT(a.id)
            FROM GrantApplication a
            WHERE a.submittedAt IS NOT NULL
              AND (:start IS NULL OR a.submittedAt >= :start)
              AND (:end IS NULL OR a.submittedAt < :end)
            GROUP BY a.status
            """)
    List<Object[]> aggregateStatusDistribution(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT YEAR(a.submittedAt), MONTH(a.submittedAt), COUNT(a.id)
            FROM GrantApplication a
            WHERE a.submittedAt IS NOT NULL
              AND (:start IS NULL OR a.submittedAt >= :start)
              AND (:end IS NULL OR a.submittedAt < :end)
            GROUP BY YEAR(a.submittedAt), MONTH(a.submittedAt)
            ORDER BY YEAR(a.submittedAt) ASC, MONTH(a.submittedAt) ASC
            """)
    List<Object[]> aggregateSubmissionsByMonth(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT s.id,
                   s.schemeName,
                   s.department,
                   s.status,
                   COUNT(a.id),
                   COALESCE(SUM(CASE WHEN a.status = com.grantora.entity.GrantApplicationStatus.APPROVED THEN 1 ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN a.status = com.grantora.entity.GrantApplicationStatus.REJECTED THEN 1 ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN a.status IN :pendingStatuses THEN 1 ELSE 0 END), 0),
                   COALESCE(SUM(CASE WHEN a.status = com.grantora.entity.GrantApplicationStatus.NEEDS_CORRECTION THEN 1 ELSE 0 END), 0)
            FROM Scheme s
            LEFT JOIN GrantApplication a
              ON a.scheme.id = s.id
             AND a.submittedAt IS NOT NULL
             AND (:start IS NULL OR a.submittedAt >= :start)
             AND (:end IS NULL OR a.submittedAt < :end)
            GROUP BY s.id, s.schemeName, s.department, s.status
            ORDER BY COUNT(a.id) DESC, s.schemeName ASC
            """)
    List<Object[]> aggregateSchemePerformance(
            @Param("pendingStatuses") Collection<GrantApplicationStatus> pendingStatuses,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT DISTINCT YEAR(a.submittedAt)
            FROM GrantApplication a
            WHERE a.submittedAt IS NOT NULL
            ORDER BY YEAR(a.submittedAt) DESC
            """)
    List<Integer> findDistinctSubmissionYears();
}
