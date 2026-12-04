package com.grantora.repository;

import com.grantora.entity.Beneficiary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface BeneficiaryRepository
        extends JpaRepository<Beneficiary, Long> {

    boolean existsByUser_Id(Long userId);

    Optional<Beneficiary> findByUser_Id(Long userId);

    Optional<Beneficiary> findByUser_Email(String email);

    @Query("""
            SELECT COUNT(b.id)
            FROM Beneficiary b
            JOIN b.user u
            WHERE (:start IS NULL OR u.createdAt >= :start)
              AND (:end IS NULL OR u.createdAt < :end)
            """)
    long countRegisteredInRange(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT YEAR(u.createdAt), MONTH(u.createdAt), COUNT(b.id)
            FROM Beneficiary b
            JOIN b.user u
            WHERE u.createdAt IS NOT NULL
              AND (:start IS NULL OR u.createdAt >= :start)
              AND (:end IS NULL OR u.createdAt < :end)
            GROUP BY YEAR(u.createdAt), MONTH(u.createdAt)
            ORDER BY YEAR(u.createdAt) ASC, MONTH(u.createdAt) ASC
            """)
    List<Object[]> aggregateRegistrationsByMonth(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);

    @Query("""
            SELECT DISTINCT YEAR(u.createdAt)
            FROM Beneficiary b
            JOIN b.user u
            WHERE u.createdAt IS NOT NULL
            ORDER BY YEAR(u.createdAt) DESC
            """)
    List<Integer> findDistinctRegistrationYears();
}
