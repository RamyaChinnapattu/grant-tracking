package com.grantora.repository;

import com.grantora.entity.District;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DistrictRepository extends JpaRepository<District, Long> {
    List<District> findByState_IdOrderByNameAsc(Long stateId);

    List<District> findByState_IdAndActiveTrueOrderByNameAsc(Long stateId);

    @Query("select d from District d join fetch d.state order by d.state.name asc, d.name asc")
    List<District> findAllWithStateOrderByStateNameAscNameAsc();

    @Query("select d from District d join fetch d.state where d.id = :id")
    Optional<District> findByIdWithState(@Param("id") Long id);

    Optional<District> findByCodeIgnoreCase(String code);

    Optional<District> findByState_IdAndNormalizedName(Long stateId, String normalizedName);

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByState_IdAndNormalizedName(Long stateId, String normalizedName);

    long countByState_Id(Long stateId);
}
