package com.grantora.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record DistrictOfficerAssignmentRequest(
        @NotNull(message = "Officer is required")
        Long officerId,

        @NotBlank(message = "Officer level is required (FIELD or DISTRICT)")
        String officerLevel
) {}
