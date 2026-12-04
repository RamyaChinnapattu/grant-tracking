package com.grantora.repository;

import com.grantora.entity.Role;
import com.grantora.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.Optional;
@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByEmail(String email);
    boolean existsByRole(Role role);
    Optional<User> findByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select account from User account where account.email = :email")
    Optional<User> findByEmailForUpdate(@Param("email") String email);

    @Query("""
            SELECT COUNT(u.id)
            FROM User u
            WHERE u.role = :role
              AND (:start IS NULL OR u.createdAt >= :start)
              AND (:end IS NULL OR u.createdAt < :end)
            """)
    long countByRoleInRange(
            @Param("role") Role role,
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);
}