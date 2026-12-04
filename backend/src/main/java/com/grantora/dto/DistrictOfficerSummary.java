package com.grantora.dto;

public record DistrictOfficerSummary(
        Long assignmentId,
        Long officerId,
        String fullName,
        String email,
        String officerLevel,
        boolean active
) {}
