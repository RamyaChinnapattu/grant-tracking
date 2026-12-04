package com.grantora.controller;

import com.grantora.dto.DistrictOfficerAssignmentRequest;
import com.grantora.dto.DistrictRequest;
import com.grantora.dto.DistrictResponse;
import com.grantora.dto.GeoImportPayload;
import com.grantora.dto.GeoImportSummaryResponse;
import com.grantora.dto.StateResponse;
import com.grantora.service.GeoMasterService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/geo")
public class GeoController {

    private final GeoMasterService geoMasterService;

    public GeoController(GeoMasterService geoMasterService) {
        this.geoMasterService = geoMasterService;
    }

    @GetMapping("/states")
    public List<StateResponse> getActiveStates() {
        return geoMasterService.getActiveStates();
    }

    @GetMapping("/states/{stateId}/districts")
    public List<DistrictResponse> getActiveDistrictsByState(@PathVariable Long stateId) {
        return geoMasterService.getActiveDistrictsByState(stateId);
    }

    @GetMapping("/admin/states")
    public List<StateResponse> getAllStatesForAdmin() {
        return geoMasterService.getAllStates();
    }

    @GetMapping("/admin/districts")
    public List<DistrictResponse> getDistrictsForAdmin(
            @RequestParam(required = false) Long stateId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String search) {
        return geoMasterService.getAdminDistricts(stateId, active, search);
    }

    @PostMapping("/admin/districts")
    public ResponseEntity<DistrictResponse> createDistrict(
            @Valid @RequestBody DistrictRequest request,
            Authentication authentication) {
        DistrictResponse created = geoMasterService.createDistrict(
                request, authentication != null ? authentication.getName() : null);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/admin/districts/{id}")
    public DistrictResponse updateDistrict(
            @PathVariable Long id,
            @Valid @RequestBody DistrictRequest request,
            Authentication authentication) {
        return geoMasterService.updateDistrict(
                id, request, authentication != null ? authentication.getName() : null);
    }

    @PatchMapping("/admin/districts/{id}/status")
    public DistrictResponse toggleDistrictStatus(
            @PathVariable Long id,
            @RequestBody Map<String, Boolean> body,
            Authentication authentication) {
        Boolean active = body == null ? null : body.get("active");
        if (active == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Field 'active' is required.");
        }
        return geoMasterService.setDistrictActive(
                id, active, authentication != null ? authentication.getName() : null);
    }

    @PostMapping("/admin/districts/{districtId}/officers")
    public DistrictResponse assignOfficerToDistrict(
            @PathVariable Long districtId,
            @Valid @RequestBody DistrictOfficerAssignmentRequest request,
            Authentication authentication) {
        return geoMasterService.assignOfficerToDistrict(
                districtId,
                request.officerId(),
                request.officerLevel(),
                authentication != null ? authentication.getName() : null);
    }

    @DeleteMapping("/admin/districts/{districtId}/officers/{officerId}")
    public DistrictResponse removeOfficerFromDistrict(
            @PathVariable Long districtId,
            @PathVariable Long officerId,
            @RequestParam String officerLevel,
            Authentication authentication) {
        return geoMasterService.removeOfficerFromDistrict(
                districtId,
                officerId,
                officerLevel,
                authentication != null ? authentication.getName() : null);
    }

    @PostMapping("/admin/import")
    public GeoImportSummaryResponse importJsonPayload(
            @RequestBody GeoImportPayload payload,
            Authentication authentication) {
        return geoMasterService.importMasterData(
                payload, authentication != null ? authentication.getName() : null, false);
    }

    @PostMapping(value = "/admin/import-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public GeoImportSummaryResponse importMasterFile(
            @RequestPart("file") MultipartFile file,
            Authentication authentication) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a non-empty JSON or CSV file.");
        }
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        String adminEmail = authentication != null ? authentication.getName() : null;
        try {
            if (fileName.endsWith(".csv")) {
                String csv = new String(file.getBytes(), StandardCharsets.UTF_8);
                return geoMasterService.importCsv(csv, adminEmail);
            }
            return geoMasterService.importFromResource(file.getResource());
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read uploaded master data file.", ex);
        }
    }

    @PostMapping("/admin/import-csv")
    public GeoImportSummaryResponse importCsvText(
            @RequestBody Map<String, String> body,
            Authentication authentication) {
        String csv = body == null ? null : body.get("csv");
        return geoMasterService.importCsv(csv, authentication != null ? authentication.getName() : null);
    }

    @PostMapping("/admin/link-existing")
    public GeoMasterService.LinkResult linkExistingRecords() {
        return geoMasterService.linkExistingDatabaseRecords();
    }
}
