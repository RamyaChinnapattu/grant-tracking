package com.grantora.repository;

import com.grantora.entity.DistrictOfficerAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DistrictOfficerAssignmentRepository extends JpaRepository<DistrictOfficerAssignment, Long> {

    @Query("""
            select a from DistrictOfficerAssignment a
            join fetch a.officer o
            join fetch a.district d
            join fetch d.state s
            where d.id = :districtId and a.active = true and o.active = true
            order by a.officerLevel asc, o.id asc
            """)
    List<DistrictOfficerAssignment> findActiveByDistrictId(@Param("districtId") Long districtId);

    @Query("""
            select a from DistrictOfficerAssignment a
            join fetch a.officer o
            join fetch a.district d
            where d.id = :districtId and a.officerLevel = :level and a.active = true and o.active = true
            order by o.id asc
            """)
    List<DistrictOfficerAssignment> findActiveByDistrictIdAndLevel(
            @Param("districtId") Long districtId,
            @Param("level") String level);

    @Query("""
            select a from DistrictOfficerAssignment a
            join fetch a.officer o
            join fetch a.district d
            join fetch d.state s
            where a.active = true
            order by s.name asc, d.name asc, a.officerLevel asc, o.fullName asc
            """)
    List<DistrictOfficerAssignment> findAllActiveDetailed();

    @Query("""
            select a from DistrictOfficerAssignment a
            join fetch a.district d
            join fetch d.state s
            where a.officer.id = :officerId and a.active = true
            """)
    List<DistrictOfficerAssignment> findActiveByOfficerId(@Param("officerId") Long officerId);

    Optional<DistrictOfficerAssignment> findByDistrict_IdAndOfficer_IdAndOfficerLevel(
            Long districtId,
            Long officerId,
            String officerLevel);

    boolean existsByDistrict_IdAndOfficer_IdAndOfficerLevelAndActiveTrue(
            Long districtId,
            Long officerId,
            String officerLevel);
}
