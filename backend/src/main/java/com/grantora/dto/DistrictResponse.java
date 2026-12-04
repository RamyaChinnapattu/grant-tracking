package com.grantora.dto;

import java.util.List;

public record DistrictResponse(
        Long id,
        Long stateId,
        String stateCode,
        String stateName,
        String code,
        String name,
        String lgdCode,
        boolean active,
        List<String> aliases,
        List<DistrictOfficerSummary> assignedFieldOfficers,
        List<DistrictOfficerSummary> assignedDistrictOfficers
) {
    public DistrictResponse(
            Long id,
            Long stateId,
            String stateCode,
            String stateName,
            String code,
            String name,
            String lgdCode,
            boolean active) {
        this(id, stateId, stateCode, stateName, code, name, lgdCode, active, List.of(), List.of(), List.of());
    }
}
