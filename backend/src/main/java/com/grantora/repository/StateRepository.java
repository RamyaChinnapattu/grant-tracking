package com.grantora.repository;

import com.grantora.entity.State;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StateRepository extends JpaRepository<State, Long> {
    List<State> findAllByOrderByNameAsc();

    List<State> findByActiveTrueOrderByNameAsc();

    Optional<State> findByCodeIgnoreCase(String code);

    Optional<State> findByNormalizedName(String normalizedName);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByNormalizedName(String normalizedName);
}
