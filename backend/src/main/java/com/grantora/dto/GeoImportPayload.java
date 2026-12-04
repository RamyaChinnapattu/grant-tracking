package com.grantora.dto;

import java.util.List;

public record GeoImportPayload(
        String source,
        String version,
        List<StateImportEntry> states
) {
    public record StateImportEntry(
            String code,
            String name,
            String type,
            String lgdCode,
            List<String> aliases,
            Boolean active,
            List<DistrictImportEntry> districts
    ) {}

    public record DistrictImportEntry(
            String name,
            String code,
            String lgdCode,
            List<String> aliases,
            Boolean active
    ) {}
}
