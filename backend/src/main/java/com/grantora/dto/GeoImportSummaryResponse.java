package com.grantora.dto;

import java.util.List;

public record GeoImportSummaryResponse(
        long totalStates,
        long totalDistricts,
        int statesCreated,
        int statesUpdated,
        int districtsCreated,
        int districtsUpdated,
        int districtsSkippedExisting,
        int existingBeneficiariesLinked,
        int existingOfficersLinked,
        int existingApplicationsLinked,
        List<String> warnings,
        List<String> ambiguousRecords
) {}
