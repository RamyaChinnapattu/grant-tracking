package com.grantora.dto;

public record StateResponse(
        Long id,
        String code,
        String name,
        String type,
        String lgdCode,
        boolean active,
        long districtCount,
        long activeDistrictCount
) {}
