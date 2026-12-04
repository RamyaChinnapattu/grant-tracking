package com.grantora.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grantora.dto.DistrictOfficerSummary;
import com.grantora.dto.DistrictRequest;
import com.grantora.dto.DistrictResponse;
import com.grantora.dto.GeoImportPayload;
import com.grantora.dto.GeoImportSummaryResponse;
import com.grantora.dto.StateResponse;
import com.grantora.entity.Beneficiary;
import com.grantora.entity.District;
import com.grantora.entity.DistrictOfficerAssignment;
import com.grantora.entity.GrantApplication;
import com.grantora.entity.Role;
import com.grantora.entity.State;
import com.grantora.entity.StateType;
import com.grantora.entity.User;
import com.grantora.repository.BeneficiaryRepository;
import com.grantora.repository.DistrictOfficerAssignmentRepository;
import com.grantora.repository.DistrictRepository;
import com.grantora.repository.GrantApplicationRepository;
import com.grantora.repository.StateRepository;
import com.grantora.repository.UserRepository;
import com.grantora.util.DistrictCodeGenerator;
import com.grantora.util.LocationNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Transactional
public class GeoMasterService {

    private static final Logger logger = LoggerFactory.getLogger(GeoMasterService.class);

    private final StateRepository stateRepository;
    private final DistrictRepository districtRepository;
    private final DistrictOfficerAssignmentRepository assignmentRepository;
    private final UserRepository userRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final GrantApplicationRepository applicationRepository;
    private final ObjectMapper objectMapper;
    private AuditService auditService;

    @Autowired
    public GeoMasterService(
            StateRepository stateRepository,
            DistrictRepository districtRepository,
            DistrictOfficerAssignmentRepository assignmentRepository,
            UserRepository userRepository,
            BeneficiaryRepository beneficiaryRepository,
            GrantApplicationRepository applicationRepository) {
        this(
                stateRepository,
                districtRepository,
                assignmentRepository,
                userRepository,
                beneficiaryRepository,
                applicationRepository,
                new ObjectMapper());
    }

    public GeoMasterService(
            StateRepository stateRepository,
            DistrictRepository districtRepository,
            DistrictOfficerAssignmentRepository assignmentRepository,
            UserRepository userRepository,
            BeneficiaryRepository beneficiaryRepository,
            GrantApplicationRepository applicationRepository,
            ObjectMapper objectMapper) {
        this.stateRepository = stateRepository;
        this.districtRepository = districtRepository;
        this.assignmentRepository = assignmentRepository;
        this.userRepository = userRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.applicationRepository = applicationRepository;
        this.objectMapper = objectMapper;
    }

    @Autowired(required = false)
    public void setAuditService(AuditService auditService) {
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<StateResponse> getActiveStates() {
        List<District> allDistricts = districtRepository.findAllWithStateOrderByStateNameAscNameAsc();
        return stateRepository.findByActiveTrueOrderByNameAsc().stream()
                .map(s -> toStateResponse(s, allDistricts))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StateResponse> getAllStates() {
        List<District> allDistricts = districtRepository.findAllWithStateOrderByStateNameAscNameAsc();
        return stateRepository.findAllByOrderByNameAsc().stream()
                .map(s -> toStateResponse(s, allDistricts))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DistrictResponse> getActiveDistrictsByState(Long stateId) {
        State state = stateRepository.findById(stateId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "State not found."));
        if (!Boolean.TRUE.equals(state.getActive())) {
            return List.of();
        }
        return districtRepository.findByState_IdAndActiveTrueOrderByNameAsc(stateId).stream()
                .map(d -> new DistrictResponse(
                        d.getId(),
                        state.getId(),
                        state.getCode(),
                        state.getName(),
                        d.getCode(),
                        d.getName(),
                        d.getLgdCode(),
                        Boolean.TRUE.equals(d.getActive()),
                        parseAliases(d.getAliases()),
                        List.of(),
                        List.of()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<DistrictResponse> getAdminDistricts(Long stateId, Boolean active, String search) {
        List<District> districts = stateId == null
                ? districtRepository.findAllWithStateOrderByStateNameAscNameAsc()
                : districtRepository.findByState_IdOrderByNameAsc(stateId);

        List<DistrictOfficerAssignment> allActiveAssignments = assignmentRepository.findAllActiveDetailed();
        Map<Long, List<DistrictOfficerAssignment>> assignmentsByDistrict = allActiveAssignments.stream()
                .collect(Collectors.groupingBy(a -> a.getDistrict().getId()));

        String normalizedSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);

        return districts.stream()
                .filter(d -> active == null || Objects.equals(Boolean.TRUE.equals(d.getActive()), active))
                .filter(d -> normalizedSearch.isEmpty()
                        || d.getName().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || d.getCode().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || (d.getLgdCode() != null && d.getLgdCode().toLowerCase(Locale.ROOT).contains(normalizedSearch))
                        || d.getState().getName().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || d.getState().getCode().toLowerCase(Locale.ROOT).contains(normalizedSearch))
                .map(d -> toDistrictResponse(d, assignmentsByDistrict.getOrDefault(d.getId(), List.of())))
                .toList();
    }

    public DistrictResponse createDistrict(DistrictRequest request, String adminEmail) {
        State state = stateRepository.findById(request.stateId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "State not found."));

        String cleanName = cleanDisplayName(request.name());
        String normalizedName = LocationNormalizer.normalizeKey(cleanName);
        if (districtRepository.existsByState_IdAndNormalizedName(state.getId(), normalizedName)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A district named '" + cleanName + "' already exists in " + state.getName() + ".");
        }

        String code = resolveCodeForCreate(state.getCode(), cleanName, request.code());

        District district = new District();
        district.setState(state);
        district.setName(cleanName);
        district.setNormalizedName(normalizedName);
        district.setCode(code);
        district.setLgdCode(blankToNull(request.lgdCode()));
        district.setAliases(joinAliases(request.aliases()));
        district.setActive(request.active() == null || request.active());

        District saved = districtRepository.save(district);
        recordAudit(
                "DISTRICT_CREATED",
                saved.getId(),
                "Created district " + saved.getName() + " (" + saved.getCode() + ") under " + state.getName(),
                adminEmail);
        return toDistrictResponse(saved, List.of());
    }

    public DistrictResponse updateDistrict(Long id, DistrictRequest request, String adminEmail) {
        District existing = districtRepository.findByIdWithState(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "District not found."));

        State targetState = existing.getState();
        if (request.stateId() != null && !Objects.equals(request.stateId(), existing.getState().getId())) {
            targetState = stateRepository.findById(request.stateId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "State not found."));
        }

        String cleanName = cleanDisplayName(request.name());
        String normalizedName = LocationNormalizer.normalizeKey(cleanName);
        Optional<District> duplicate = districtRepository.findByState_IdAndNormalizedName(targetState.getId(), normalizedName);
        if (duplicate.isPresent() && !Objects.equals(duplicate.get().getId(), existing.getId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A district named '" + cleanName + "' already exists in " + targetState.getName() + ".");
        }

        // Never silently overwrite an existing district code. Only change if an explicit distinct code is requested and unused.
        if (request.code() != null && !request.code().isBlank()) {
            String requestedCode = request.code().trim().toUpperCase(Locale.ROOT);
            if (!requestedCode.equalsIgnoreCase(existing.getCode())) {
                Optional<District> codeOwner = districtRepository.findByCodeIgnoreCase(requestedCode);
                if (codeOwner.isPresent() && !Objects.equals(codeOwner.get().getId(), existing.getId())) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "District code '" + requestedCode + "' is already assigned to another district.");
                }
                existing.setCode(requestedCode);
            }
        }

        existing.setState(targetState);
        existing.setName(cleanName);
        existing.setNormalizedName(normalizedName);
        existing.setLgdCode(blankToNull(request.lgdCode()));
        if (request.aliases() != null) {
            existing.setAliases(joinAliases(request.aliases()));
        }
        if (request.active() != null) {
            existing.setActive(request.active());
        }

        District saved = districtRepository.save(existing);
        List<DistrictOfficerAssignment> assignments = assignmentRepository.findActiveByDistrictId(saved.getId());
        recordAudit(
                "DISTRICT_UPDATED",
                saved.getId(),
                "Updated district " + saved.getName() + " (" + saved.getCode() + ")",
                adminEmail);
        return toDistrictResponse(saved, assignments);
    }

    public DistrictResponse setDistrictActive(Long id, boolean active, String adminEmail) {
        District existing = districtRepository.findByIdWithState(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "District not found."));
        existing.setActive(active);
        District saved = districtRepository.save(existing);
        List<DistrictOfficerAssignment> assignments = assignmentRepository.findActiveByDistrictId(saved.getId());
        recordAudit(
                active ? "DISTRICT_ACTIVATED" : "DISTRICT_DEACTIVATED",
                saved.getId(),
                (active ? "Activated" : "Deactivated") + " district " + saved.getName() + " (" + saved.getCode() + ")",
                adminEmail);
        return toDistrictResponse(saved, assignments);
    }

    public DistrictResponse assignOfficerToDistrict(
            Long districtId,
            Long officerId,
            String requestedLevel,
            String adminEmail) {

        District district = districtRepository.findByIdWithState(districtId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "District not found."));
        if (!Boolean.TRUE.equals(district.getActive())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot assign officers to an inactive district.");
        }

        User officer = userRepository.findById(officerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Officer not found."));
        if (officer.getRole() != Role.OFFICER || !Boolean.TRUE.equals(officer.getActive())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Only active officer accounts can be assigned to a district.");
        }

        String level = requestedLevel == null ? officer.getOfficerLevel() : requestedLevel.trim().toUpperCase(Locale.ROOT);
        if (!"FIELD".equals(level) && !"DISTRICT".equals(level)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Only FIELD or DISTRICT officers can be assigned at district level.");
        }
        if (!level.equalsIgnoreCase(officer.getOfficerLevel())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Selected officer is registered at level " + officer.getOfficerLevel() + ", not " + level + ".");
        }

        User admin = adminEmail == null ? null : userRepository.findByEmail(adminEmail).orElse(null);

        DistrictOfficerAssignment assignment = assignmentRepository
                .findByDistrict_IdAndOfficer_IdAndOfficerLevel(district.getId(), officer.getId(), level)
                .orElseGet(DistrictOfficerAssignment::new);
        assignment.setDistrict(district);
        assignment.setOfficer(officer);
        assignment.setOfficerLevel(level);
        assignment.setActive(true);
        assignment.setAssignedAt(LocalDateTime.now());
        assignment.setAssignedBy(admin);
        assignmentRepository.save(assignment);

        // Keep officer's primary jurisdiction fields populated if missing
        if (officer.getJurisdictionDistrictEntity() == null) {
            officer.setJurisdictionStateEntity(district.getState());
            officer.setJurisdictionDistrictEntity(district);
            officer.setJurisdictionState(district.getState().getName());
            officer.setJurisdictionDistrict(district.getName());
            userRepository.save(officer);
        }

        recordAudit(
                "DISTRICT_OFFICER_ASSIGNED",
                district.getId(),
                "Assigned " + level + " officer " + officer.getEmail() + " to " + district.getName() + " (" + district.getCode() + ")",
                adminEmail);

        return toDistrictResponse(district, assignmentRepository.findActiveByDistrictId(district.getId()));
    }

    public DistrictResponse removeOfficerFromDistrict(
            Long districtId,
            Long officerId,
            String officerLevel,
            String adminEmail) {

        District district = districtRepository.findByIdWithState(districtId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "District not found."));

        String level = officerLevel == null ? "" : officerLevel.trim().toUpperCase(Locale.ROOT);
        DistrictOfficerAssignment assignment = assignmentRepository
                .findByDistrict_IdAndOfficer_IdAndOfficerLevel(districtId, officerId, level)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "District officer assignment not found."));

        assignment.setActive(false);
        assignmentRepository.save(assignment);

        recordAudit(
                "DISTRICT_OFFICER_UNASSIGNED",
                district.getId(),
                "Removed " + level + " officer #" + officerId + " from " + district.getName() + " (" + district.getCode() + ")",
                adminEmail);

        return toDistrictResponse(district, assignmentRepository.findActiveByDistrictId(district.getId()));
    }

    public GeoImportSummaryResponse importFromResource(Resource resource) throws IOException {
        try (InputStream stream = resource.getInputStream()) {
            GeoImportPayload payload = objectMapper.readValue(stream, GeoImportPayload.class);
            return importMasterData(payload, null, true);
        }
    }

    public GeoImportSummaryResponse importCsv(String csvContent, String adminEmail) {
        if (csvContent == null || csvContent.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CSV content is empty.");
        }

        Map<String, List<GeoImportPayload.DistrictImportEntry>> districtsByStateKey = new LinkedHashMap<>();
        Map<String, GeoImportPayload.StateImportEntry> stateHeaders = new LinkedHashMap<>();

        try (BufferedReader reader = new BufferedReader(new StringReader(csvContent))) {
            String line;
            boolean headerProcessed = false;
            int stateCodeIdx = 0;
            int stateNameIdx = 1;
            int stateTypeIdx = 2;
            int districtNameIdx = 3;
            int districtCodeIdx = 4;
            int lgdCodeIdx = 5;
            int activeIdx = 6;

            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> cols = parseCsvLine(line);
                if (!headerProcessed) {
                    headerProcessed = true;
                    String firstLower = cols.get(0).trim().toLowerCase(Locale.ROOT);
                    if (firstLower.contains("state") || firstLower.contains("district")) {
                        for (int i = 0; i < cols.size(); i++) {
                            String h = cols.get(i).trim().toLowerCase(Locale.ROOT);
                            switch (h) {
                                case "state_code", "statecode" -> stateCodeIdx = i;
                                case "state_name", "statename", "state" -> stateNameIdx = i;
                                case "state_type", "statetype", "type" -> stateTypeIdx = i;
                                case "district_name", "districtname", "district" -> districtNameIdx = i;
                                case "district_code", "districtcode", "code" -> districtCodeIdx = i;
                                case "lgd_code", "lgdcode" -> lgdCodeIdx = i;
                                case "active" -> activeIdx = i;
                                default -> {}
                            }
                        }
                        continue;
                    }
                }

                String stateName = colAt(cols, stateNameIdx);
                String districtName = colAt(cols, districtNameIdx);
                if (stateName == null || stateName.isBlank() || districtName == null || districtName.isBlank()) {
                    continue;
                }
                String stateCode = colAt(cols, stateCodeIdx);
                String stateType = colAt(cols, stateTypeIdx);
                String districtCode = colAt(cols, districtCodeIdx);
                String lgdCode = colAt(cols, lgdCodeIdx);
                String activeVal = colAt(cols, activeIdx);
                Boolean active = activeVal == null || activeVal.isBlank()
                        ? Boolean.TRUE
                        : !"false".equalsIgnoreCase(activeVal.trim()) && !"0".equals(activeVal.trim());

                String key = LocationNormalizer.normalizeStateKey(stateName);
                stateHeaders.putIfAbsent(key, new GeoImportPayload.StateImportEntry(
                        stateCode, stateName, stateType, null, List.of(), Boolean.TRUE, List.of()));
                districtsByStateKey
                        .computeIfAbsent(key, k -> new ArrayList<>())
                        .add(new GeoImportPayload.DistrictImportEntry(districtName, districtCode, lgdCode, List.of(), active));
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to parse CSV content.");
        }

        List<GeoImportPayload.StateImportEntry> stateEntries = new ArrayList<>();
        for (Map.Entry<String, GeoImportPayload.StateImportEntry> entry : stateHeaders.entrySet()) {
            GeoImportPayload.StateImportEntry base = entry.getValue();
            stateEntries.add(new GeoImportPayload.StateImportEntry(
                    base.code(),
                    base.name(),
                    base.type(),
                    base.lgdCode(),
                    base.aliases(),
                    base.active(),
                    districtsByStateKey.getOrDefault(entry.getKey(), List.of())));
        }

        if (stateEntries.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No valid state/district rows found in CSV.");
        }

        return importMasterData(new GeoImportPayload("Admin CSV Import", null, stateEntries), adminEmail, false);
    }

    public GeoImportSummaryResponse importMasterData(
            GeoImportPayload payload,
            String adminEmail,
            boolean linkExistingRecords) {

        if (payload == null || payload.states() == null || payload.states().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Import payload must include at least one state.");
        }

        int statesCreated = 0;
        int statesUpdated = 0;
        int districtsCreated = 0;
        int districtsUpdated = 0;
        int districtsSkippedExisting = 0;
        List<String> warnings = new ArrayList<>();
        List<String> ambiguousRecords = new ArrayList<>();

        Set<String> usedDistrictCodes = districtRepository.findAll().stream()
                .map(District::getCode)
                .filter(Objects::nonNull)
                .map(c -> c.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toCollection(HashSet::new));

        for (GeoImportPayload.StateImportEntry stateEntry : payload.states()) {
            if (stateEntry == null || stateEntry.name() == null || stateEntry.name().isBlank()) {
                warnings.add("Skipped state entry with blank name.");
                continue;
            }

            String cleanStateName = cleanDisplayName(stateEntry.name());
            String normStateName = LocationNormalizer.normalizeKey(cleanStateName);
            String stateCode = stateEntry.code() == null || stateEntry.code().isBlank()
                    ? deriveStateCode(cleanStateName)
                    : stateEntry.code().trim().toUpperCase(Locale.ROOT);

            State state = stateRepository.findByNormalizedName(normStateName)
                    .or(() -> stateRepository.findByCodeIgnoreCase(stateCode))
                    .orElse(null);

            if (state == null) {
                state = new State();
                state.setCode(stateCode);
                state.setName(cleanStateName);
                state.setNormalizedName(normStateName);
                state.setType(parseStateType(stateEntry.type()));
                state.setLgdCode(blankToNull(stateEntry.lgdCode()));
                state.setAliases(joinAliases(stateEntry.aliases()));
                state.setActive(stateEntry.active() == null || stateEntry.active());
                state = stateRepository.save(state);
                statesCreated++;
            } else {
                boolean changed = false;
                if (state.getLgdCode() == null && stateEntry.lgdCode() != null && !stateEntry.lgdCode().isBlank()) {
                    state.setLgdCode(stateEntry.lgdCode().trim());
                    changed = true;
                }
                String mergedAliases = mergeAliases(state.getAliases(), stateEntry.aliases());
                if (!Objects.equals(mergedAliases, state.getAliases())) {
                    state.setAliases(mergedAliases);
                    changed = true;
                }
                if (changed) {
                    state = stateRepository.save(state);
                    statesUpdated++;
                }
            }

            if (stateEntry.districts() == null) {
                continue;
            }

            for (GeoImportPayload.DistrictImportEntry distEntry : stateEntry.districts()) {
                if (distEntry == null || distEntry.name() == null || distEntry.name().isBlank()) {
                    continue;
                }
                String cleanDistName = cleanDisplayName(distEntry.name());
                String normDistName = LocationNormalizer.normalizeKey(cleanDistName);

                District existingDistrict = districtRepository
                        .findByState_IdAndNormalizedName(state.getId(), normDistName)
                        .orElse(null);

                if (existingDistrict != null) {
                    boolean changed = false;
                    // Never silently overwrite an existing district code!
                    if (distEntry.code() != null && !distEntry.code().isBlank()
                            && !distEntry.code().trim().equalsIgnoreCase(existingDistrict.getCode())) {
                        warnings.add("Preserved existing code " + existingDistrict.getCode()
                                + " for " + state.getName() + " / " + existingDistrict.getName()
                                + " (ignored incoming code " + distEntry.code().trim() + ").");
                    }
                    if (existingDistrict.getLgdCode() == null && distEntry.lgdCode() != null && !distEntry.lgdCode().isBlank()) {
                        existingDistrict.setLgdCode(distEntry.lgdCode().trim());
                        changed = true;
                    }
                    String mergedAliases = mergeAliases(existingDistrict.getAliases(), distEntry.aliases());
                    if (!Objects.equals(mergedAliases, existingDistrict.getAliases())) {
                        existingDistrict.setAliases(mergedAliases);
                        changed = true;
                    }
                    if (changed) {
                        districtRepository.save(existingDistrict);
                        districtsUpdated++;
                    } else {
                        districtsSkippedExisting++;
                    }
                    continue;
                }

                String code;
                if (distEntry.code() != null && !distEntry.code().isBlank()) {
                    String candidate = distEntry.code().trim().toUpperCase(Locale.ROOT);
                    if (usedDistrictCodes.contains(candidate) || districtRepository.existsByCodeIgnoreCase(candidate)) {
                        String generated = DistrictCodeGenerator.generateUniqueCode(
                                state.getCode(),
                                cleanDistName,
                                c -> usedDistrictCodes.contains(c) || districtRepository.existsByCodeIgnoreCase(c));
                        warnings.add("Incoming code '" + candidate + "' already in use; generated distinct code '"
                                + generated + "' for " + state.getName() + " / " + cleanDistName + ".");
                        code = generated;
                    } else {
                        code = candidate;
                    }
                } else {
                    code = DistrictCodeGenerator.generateUniqueCode(
                            state.getCode(),
                            cleanDistName,
                            c -> usedDistrictCodes.contains(c) || districtRepository.existsByCodeIgnoreCase(c));
                }

                usedDistrictCodes.add(code);

                District district = new District();
                district.setState(state);
                district.setName(cleanDistName);
                district.setNormalizedName(normDistName);
                district.setCode(code);
                district.setLgdCode(blankToNull(distEntry.lgdCode()));
                district.setAliases(joinAliases(distEntry.aliases()));
                district.setActive(distEntry.active() == null || distEntry.active());
                districtRepository.save(district);
                districtsCreated++;
            }
        }

        int beneficiariesLinked = 0;
        int officersLinked = 0;
        int applicationsLinked = 0;

        if (linkExistingRecords) {
            LinkResult linkResult = linkExistingDatabaseRecords();
            beneficiariesLinked = linkResult.beneficiariesLinked;
            officersLinked = linkResult.officersLinked;
            applicationsLinked = linkResult.applicationsLinked;
            ambiguousRecords.addAll(linkResult.ambiguousRecords);
        }

        if (adminEmail != null) {
            recordAudit(
                    "GEO_MASTER_IMPORTED",
                    null,
                    "Imported geo master data: states +" + statesCreated + ", districts +" + districtsCreated
                            + ", skipped existing " + districtsSkippedExisting,
                    adminEmail);
        }

        return new GeoImportSummaryResponse(
                stateRepository.count(),
                districtRepository.count(),
                statesCreated,
                statesUpdated,
                districtsCreated,
                districtsUpdated,
                districtsSkippedExisting,
                beneficiariesLinked,
                officersLinked,
                applicationsLinked,
                warnings,
                ambiguousRecords);
    }

    public LinkResult linkExistingDatabaseRecords() {
        List<State> allStates = stateRepository.findAll();
        List<District> allDistricts = districtRepository.findAllWithStateOrderByStateNameAscNameAsc();

        Map<String, State> stateIndex = buildStateLookupIndex(allStates);
        Map<Long, Map<String, District>> districtIndexByState = buildDistrictLookupIndex(allDistricts);

        int beneficiariesLinked = 0;
        int officersLinked = 0;
        int applicationsLinked = 0;
        List<String> ambiguousRecords = new ArrayList<>();

        for (Beneficiary b : beneficiaryRepository.findAll()) {
            boolean needsLink = b.getDistrictEntity() == null || b.getStateEntity() == null;
            if (!needsLink) {
                continue;
            }
            State matchedState = b.getStateEntity() != null ? b.getStateEntity() : lookupState(b.getState(), stateIndex);
            District matchedDistrict = b.getDistrictEntity();
            if (matchedDistrict == null && matchedState != null) {
                matchedDistrict = lookupDistrict(matchedState.getId(), b.getDistrict(), districtIndexByState);
            }
            if (matchedState != null && matchedDistrict != null) {
                b.setStateEntity(matchedState);
                b.setDistrictEntity(matchedDistrict);
                b.setState(matchedState.getName());
                b.setDistrict(matchedDistrict.getName());
                beneficiaryRepository.save(b);
                beneficiariesLinked++;
            } else if ((b.getState() != null && !b.getState().isBlank())
                    || (b.getDistrict() != null && !b.getDistrict().isBlank())) {
                ambiguousRecords.add("Beneficiary #" + b.getId()
                        + " (state='" + b.getState() + "', district='" + b.getDistrict() + "') could not be uniquely matched.");
            }
        }

        for (User u : userRepository.findAll()) {
            if (u.getRole() != Role.OFFICER) {
                continue;
            }
            String level = u.getOfficerLevel() == null ? "" : u.getOfficerLevel().trim().toUpperCase(Locale.ROOT);
            State matchedState = u.getJurisdictionStateEntity() != null
                    ? u.getJurisdictionStateEntity()
                    : lookupState(u.getJurisdictionState(), stateIndex);
            District matchedDistrict = u.getJurisdictionDistrictEntity();
            if (matchedDistrict == null && matchedState != null && !"FINANCE".equals(level)) {
                matchedDistrict = lookupDistrict(matchedState.getId(), u.getJurisdictionDistrict(), districtIndexByState);
            }

            boolean updated = false;
            if (matchedState != null && u.getJurisdictionStateEntity() == null) {
                u.setJurisdictionStateEntity(matchedState);
                u.setJurisdictionState(matchedState.getName());
                updated = true;
            }
            if (matchedDistrict != null && u.getJurisdictionDistrictEntity() == null) {
                u.setJurisdictionDistrictEntity(matchedDistrict);
                u.setJurisdictionDistrict(matchedDistrict.getName());
                updated = true;
            }
            if (updated) {
                userRepository.save(u);
                officersLinked++;
            }

            if (matchedDistrict != null && ("FIELD".equals(level) || "DISTRICT".equals(level))) {
                boolean hasAssignment = assignmentRepository
                        .findByDistrict_IdAndOfficer_IdAndOfficerLevel(matchedDistrict.getId(), u.getId(), level)
                        .isPresent();
                if (!hasAssignment) {
                    DistrictOfficerAssignment assignment = new DistrictOfficerAssignment();
                    assignment.setDistrict(matchedDistrict);
                    assignment.setOfficer(u);
                    assignment.setOfficerLevel(level);
                    assignment.setActive(Boolean.TRUE.equals(u.getActive()));
                    assignment.setAssignedAt(LocalDateTime.now());
                    assignmentRepository.save(assignment);
                }
            } else if (!"FINANCE".equals(level)
                    && (u.getJurisdictionState() != null || u.getJurisdictionDistrict() != null)
                    && matchedDistrict == null) {
                ambiguousRecords.add("Officer User #" + u.getId() + " (" + u.getEmail()
                        + ", level=" + level + ", state='" + u.getJurisdictionState()
                        + "', district='" + u.getJurisdictionDistrict() + "') could not be uniquely matched.");
            }
        }

        for (GrantApplication app : applicationRepository.findAll()) {
            if (app.getDistrict() != null && app.getState() != null) {
                continue;
            }
            Beneficiary b = app.getBeneficiary();
            if (b != null && b.getDistrictEntity() != null) {
                app.setState(b.getStateEntity() != null ? b.getStateEntity() : b.getDistrictEntity().getState());
                app.setDistrict(b.getDistrictEntity());
                applicationRepository.save(app);
                applicationsLinked++;
            }
        }

        return new LinkResult(beneficiariesLinked, officersLinked, applicationsLinked, ambiguousRecords);
    }

    @Transactional(readOnly = true)
    public Optional<State> findStateByNameOrCode(String rawState) {
        if (rawState == null || rawState.isBlank()) {
            return Optional.empty();
        }
        Map<String, State> index = buildStateLookupIndex(stateRepository.findAll());
        return Optional.ofNullable(lookupState(rawState, index));
    }

    @Transactional(readOnly = true)
    public Optional<District> findDistrictByStateAndName(State state, String rawDistrict) {
        if (state == null || rawDistrict == null || rawDistrict.isBlank()) {
            return Optional.empty();
        }
        List<District> stateDistricts = districtRepository.findByState_IdOrderByNameAsc(state.getId());
        Map<Long, Map<String, District>> index = buildDistrictLookupIndex(stateDistricts);
        return Optional.ofNullable(lookupDistrict(state.getId(), rawDistrict, index));
    }

    private Map<String, State> buildStateLookupIndex(List<State> states) {
        Map<String, State> index = new HashMap<>();
        for (State s : states) {
            if (s.getNormalizedName() != null) {
                index.putIfAbsent(s.getNormalizedName(), s);
                index.putIfAbsent(LocationNormalizer.compactKey(s.getName()), s);
            }
            if (s.getCode() != null) {
                index.putIfAbsent(s.getCode().toLowerCase(Locale.ROOT), s);
            }
            for (String alias : parseAliases(s.getAliases())) {
                index.putIfAbsent(LocationNormalizer.normalizeKey(alias), s);
                index.putIfAbsent(LocationNormalizer.compactKey(alias), s);
            }
        }
        return index;
    }

    private Map<Long, Map<String, District>> buildDistrictLookupIndex(List<District> districts) {
        Map<Long, Map<String, District>> byState = new HashMap<>();
        for (District d : districts) {
            Map<String, District> map = byState.computeIfAbsent(d.getState().getId(), k -> new HashMap<>());
            if (d.getNormalizedName() != null) {
                map.putIfAbsent(d.getNormalizedName(), d);
            }
            map.putIfAbsent(LocationNormalizer.compactKey(d.getName()), d);
            if (d.getCode() != null) {
                map.putIfAbsent(d.getCode().toLowerCase(Locale.ROOT), d);
            }
            for (String alias : parseAliases(d.getAliases())) {
                map.putIfAbsent(LocationNormalizer.normalizeKey(alias), d);
                map.putIfAbsent(LocationNormalizer.compactKey(alias), d);
            }
        }
        return byState;
    }

    private State lookupState(String raw, Map<String, State> index) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = LocationNormalizer.normalizeStateKey(raw);
        State found = index.get(norm);
        if (found != null) {
            return found;
        }
        return index.get(LocationNormalizer.compactKey(raw));
    }

    private District lookupDistrict(Long stateId, String raw, Map<Long, Map<String, District>> byState) {
        if (stateId == null || raw == null || raw.isBlank()) {
            return null;
        }
        Map<String, District> map = byState.get(stateId);
        if (map == null) {
            return null;
        }
        String norm = LocationNormalizer.normalizeDistrictKey(raw);
        District found = map.get(norm);
        if (found != null) {
            return found;
        }
        return map.get(LocationNormalizer.compactKey(raw));
    }

    private String resolveCodeForCreate(String stateCode, String districtName, String explicitCode) {
        if (explicitCode != null && !explicitCode.isBlank()) {
            String candidate = explicitCode.trim().toUpperCase(Locale.ROOT);
            if (districtRepository.existsByCodeIgnoreCase(candidate)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "District code '" + candidate + "' already exists.");
            }
            return candidate;
        }
        return DistrictCodeGenerator.generateUniqueCode(
                stateCode,
                districtName,
                districtRepository::existsByCodeIgnoreCase);
    }

    private StateResponse toStateResponse(State state, List<District> allDistricts) {
        long total = allDistricts.stream().filter(d -> Objects.equals(d.getState().getId(), state.getId())).count();
        long active = allDistricts.stream()
                .filter(d -> Objects.equals(d.getState().getId(), state.getId()) && Boolean.TRUE.equals(d.getActive()))
                .count();
        return new StateResponse(
                state.getId(),
                state.getCode(),
                state.getName(),
                state.getType().name(),
                state.getLgdCode(),
                Boolean.TRUE.equals(state.getActive()),
                total,
                active);
    }

    private DistrictResponse toDistrictResponse(District d, List<DistrictOfficerAssignment> assignments) {
        List<DistrictOfficerSummary> fieldOfficers = assignments.stream()
                .filter(a -> "FIELD".equalsIgnoreCase(a.getOfficerLevel()))
                .map(this::toOfficerSummary)
                .toList();
        List<DistrictOfficerSummary> districtOfficers = assignments.stream()
                .filter(a -> "DISTRICT".equalsIgnoreCase(a.getOfficerLevel()))
                .map(this::toOfficerSummary)
                .toList();

        return new DistrictResponse(
                d.getId(),
                d.getState().getId(),
                d.getState().getCode(),
                d.getState().getName(),
                d.getCode(),
                d.getName(),
                d.getLgdCode(),
                Boolean.TRUE.equals(d.getActive()),
                parseAliases(d.getAliases()),
                fieldOfficers,
                districtOfficers);
    }

    private DistrictOfficerSummary toOfficerSummary(DistrictOfficerAssignment a) {
        User o = a.getOfficer();
        return new DistrictOfficerSummary(
                a.getId(),
                o.getId(),
                o.getFullName(),
                o.getEmail(),
                a.getOfficerLevel(),
                Boolean.TRUE.equals(o.getActive()) && Boolean.TRUE.equals(a.getActive()));
    }

    private StateType parseStateType(String type) {
        if (type != null && type.trim().equalsIgnoreCase("UNION_TERRITORY")) {
            return StateType.UNION_TERRITORY;
        }
        return StateType.STATE;
    }

    private String deriveStateCode(String stateName) {
        String compact = LocationNormalizer.compactKey(stateName).toUpperCase(Locale.ROOT);
        String base = compact.length() >= 2 ? compact.substring(0, 2) : compact;
        String code = base;
        int n = 2;
        while (stateRepository.existsByCodeIgnoreCase(code)) {
            code = base.substring(0, 1) + n++;
        }
        return code;
    }

    private String cleanDisplayName(String value) {
        return value.trim().replaceAll("\\s+", " ");
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private List<String> parseAliases(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private String joinAliases(List<String> aliases) {
        if (aliases == null || aliases.isEmpty()) {
            return null;
        }
        String joined = aliases.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    private String mergeAliases(String existingRaw, List<String> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return existingRaw;
        }
        List<String> merged = new ArrayList<>(parseAliases(existingRaw));
        Set<String> seen = merged.stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        for (String item : incoming) {
            if (item != null && !item.isBlank() && seen.add(item.trim().toLowerCase(Locale.ROOT))) {
                merged.add(item.trim());
            }
        }
        return merged.isEmpty() ? null : String.join(",", merged);
    }

    private void recordAudit(String action, Long entityId, String details, String actorEmail) {
        if (auditService == null) {
            return;
        }
        try {
            auditService.recordAudit(action, "GEO_MASTER", "District", entityId,
                    details + (actorEmail != null ? " by " + actorEmail : ""));
        } catch (Exception ex) {
            logger.debug("Audit skipped for {}: {}", action, ex.getMessage());
        }
    }

    private static List<String> parseCsvLine(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                result.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        result.add(current.toString().trim());
        return result;
    }

    private static String colAt(List<String> cols, int idx) {
        if (idx < 0 || idx >= cols.size()) {
            return null;
        }
        String val = cols.get(idx);
        return val == null || val.isBlank() ? null : val.trim();
    }

    public record LinkResult(
            int beneficiariesLinked,
            int officersLinked,
            int applicationsLinked,
            List<String> ambiguousRecords
    ) {}
}
