package com.grantora.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record DistrictRequest(
        @NotNull(message = "State is required")
        Long stateId,

        @NotBlank(message = "District name is required")
        @Size(max = 150, message = "District name must not exceed 150 characters")
        String name,

        @Size(max = 30, message = "District code must not exceed 30 characters")
        String code,

        @Size(max = 20, message = "LGD code must not exceed 20 characters")
        String lgdCode,

        Boolean active,

        List<String> aliases
) {}
