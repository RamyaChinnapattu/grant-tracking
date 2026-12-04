package com.grantora.dto;

import java.time.LocalDateTime;

public record UserResponse(
    Long id,
    String fullName,
    String email,
    String phone,
    String role,
    boolean active,
    LocalDateTime createdAt,
    String officerLevel,
    String jurisdictionState,
    String jurisdictionDistrict,
    Long jurisdictionStateId,
    Long jurisdictionDistrictId,
    String jurisdictionDistrictCode
) {
    public UserResponse(
            Long id,
            String fullName,
            String email,
            String phone,
            String role,
            boolean active,
            LocalDateTime createdAt,
            String officerLevel,
            String jurisdictionState,
            String jurisdictionDistrict) {
        this(id, fullName, email, phone, role, active, createdAt, officerLevel,
                jurisdictionState, jurisdictionDistrict, null, null, null);
    }
}
