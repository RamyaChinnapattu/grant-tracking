package com.grantora.bootstrap;

import com.grantora.dto.GeoImportSummaryResponse;
import com.grantora.service.GeoMasterService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

/**
 * Idempotently seeds all Indian states, Union Territories, and official districts
 * from the configured external LGD dataset and safely links existing beneficiaries,
 * officers, and applications without duplicating or overwriting existing records.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class GeoMasterBootstrapRunner implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(GeoMasterBootstrapRunner.class);

    private final GeoMasterService geoMasterService;
    private final ResourceLoader resourceLoader;

    @Value("${grantora.geo.seed-file:classpath:geo/india-lgd-states-districts.json}")
    private String seedFileLocation;

    @Value("${grantora.geo.bootstrap.enabled:true}")
    private boolean enabled;

    public GeoMasterBootstrapRunner(
            GeoMasterService geoMasterService,
            ResourceLoader resourceLoader) {
        this.geoMasterService = geoMasterService;
        this.resourceLoader = resourceLoader;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            logger.info("Geographical master data bootstrap disabled.");
            return;
        }

        Resource resource = resourceLoader.getResource(seedFileLocation);
        if (!resource.exists()) {
            logger.warn("Geographical master seed resource not found at {}; skipping seed.", seedFileLocation);
            return;
        }

        try {
            GeoImportSummaryResponse summary = geoMasterService.importFromResource(resource);
            logger.info(
                    "Geo master data ready: {} states/UTs, {} districts (created +{} states / +{} districts, skipped {} existing). Linked existing records: {} beneficiaries, {} officers, {} applications.",
                    summary.totalStates(),
                    summary.totalDistricts(),
                    summary.statesCreated(),
                    summary.districtsCreated(),
                    summary.districtsSkippedExisting(),
                    summary.existingBeneficiariesLinked(),
                    summary.existingOfficersLinked(),
                    summary.existingApplicationsLinked());

            for (String warning : summary.warnings()) {
                logger.warn("Geo master warning: {}", warning);
            }
            for (String ambiguous : summary.ambiguousRecords()) {
                logger.warn("Geo migration ambiguous/unmapped record: {}", ambiguous);
            }
        } catch (Exception ex) {
            logger.error("Failed to bootstrap geographical master data from {}: {}", seedFileLocation, ex.getMessage(), ex);
        }
    }
}
