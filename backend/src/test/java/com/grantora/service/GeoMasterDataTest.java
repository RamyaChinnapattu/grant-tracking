package com.grantora.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.grantora.dto.DistrictRequest;
import com.grantora.dto.DistrictResponse;
import com.grantora.dto.GeoImportPayload;
import com.grantora.dto.GeoImportSummaryResponse;
import com.grantora.entity.District;
import com.grantora.entity.State;
import com.grantora.entity.StateType;
import com.grantora.repository.BeneficiaryRepository;
import com.grantora.repository.DistrictOfficerAssignmentRepository;
import com.grantora.repository.DistrictRepository;
import com.grantora.repository.GrantApplicationRepository;
import com.grantora.repository.StateRepository;
import com.grantora.repository.UserRepository;
import com.grantora.util.DistrictCodeGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Field;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GeoMasterDataTest {

    private StateRepository stateRepository;
    private DistrictRepository districtRepository;
    private DistrictOfficerAssignmentRepository assignmentRepository;
    private UserRepository userRepository;
    private BeneficiaryRepository beneficiaryRepository;
    private GrantApplicationRepository applicationRepository;
    private GeoMasterService geoMasterService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        stateRepository = mock(StateRepository.class);
        districtRepository = mock(DistrictRepository.class);
        assignmentRepository = mock(DistrictOfficerAssignmentRepository.class);
        userRepository = mock(UserRepository.class);
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        applicationRepository = mock(GrantApplicationRepository.class);
        objectMapper = new ObjectMapper();

        geoMasterService = new GeoMasterService(
                stateRepository,
                districtRepository,
                assignmentRepository,
                userRepository,
                beneficiaryRepository,
                applicationRepository,
                objectMapper);
    }

    @Test
    void lgdSeedDatasetContainsAll28States8UTs31KarnatakaDistrictsAndUniqueCodes() throws Exception {
        ClassPathResource resource = new ClassPathResource("geo/india-lgd-states-districts.json");
        assertTrue(resource.exists(), "LGD geo JSON seed file must exist");

        GeoImportPayload payload = objectMapper.readValue(resource.getInputStream(), GeoImportPayload.class);
        assertNotNull(payload.states());

        long stateCount = payload.states().stream().filter(s -> "STATE".equals(s.type())).count();
        long utCount = payload.states().stream().filter(s -> "UNION_TERRITORY".equals(s.type())).count();
        assertEquals(28, stateCount, "Expected all 28 Indian states");
        assertEquals(8, utCount, "Expected all 8 Union Territories");
        assertEquals(36, payload.states().size());

        GeoImportPayload.StateImportEntry karnataka = payload.states().stream()
                .filter(s -> "Karnataka".equals(s.name()))
                .findFirst()
                .orElseThrow();
        assertEquals("KA", karnataka.code());
        assertEquals(31, karnataka.districts().size(), "Karnataka must have all 31 official districts");

        List<String> expectedKarnatakaDistricts = List.of(
                "Bagalkote", "Ballari", "Belagavi", "Bengaluru Rural", "Bengaluru Urban",
                "Bidar", "Chamarajanagar", "Chikkaballapura", "Chikkamagaluru", "Chitradurga",
                "Dakshina Kannada", "Davanagere", "Dharwad", "Gadag", "Hassan", "Haveri",
                "Kalaburagi", "Kodagu", "Kolar", "Koppal", "Mandya", "Mysuru", "Raichur",
                "Ramanagara", "Shivamogga", "Tumakuru", "Udupi", "Uttara Kannada",
                "Vijayanagara", "Vijayapura", "Yadgir"
        );
        Set<String> actualKaNames = new HashSet<>();
        karnataka.districts().forEach(d -> actualKaNames.add(d.name()));
        for (String expected : expectedKarnatakaDistricts) {
            assertTrue(actualKaNames.contains(expected), "Missing Karnataka district: " + expected);
        }

        // Verify unique generated codes across all districts and exact required example codes
        Set<String> usedCodes = new HashSet<>();
        Map<String, String> generatedMap = new HashMap<>();
        for (GeoImportPayload.StateImportEntry st : payload.states()) {
            for (GeoImportPayload.DistrictImportEntry dist : st.districts()) {
                String code = DistrictCodeGenerator.generateUniqueCode(
                        st.code(),
                        dist.name(),
                        usedCodes::contains);
                assertTrue(code.matches("^[A-Z0-9]+-[A-Z0-9]+$"), "Invalid code format: " + code);
                assertTrue(usedCodes.add(code), "Duplicate generated district code: " + code);
                generatedMap.put(st.code() + ":" + dist.name(), code);
            }
        }

        assertEquals("KA-DAKS", generatedMap.get("KA:Dakshina Kannada"));
        assertEquals("KA-UDUP", generatedMap.get("KA:Udupi"));
        assertEquals("KA-MYSU", generatedMap.get("KA:Mysuru"));
        assertEquals("KL-ERNA", generatedMap.get("KL:Ernakulam"));
        assertEquals("MH-PUNE", generatedMap.get("MH:Pune"));
    }

    @Test
    void districtCodeGeneratorHandlesCollisionsWithoutOverwriting() {
        Set<String> existing = new HashSet<>(Set.of("KA-BENG"));
        String secondCode = DistrictCodeGenerator.generateUniqueCode(
                "KA",
                "Bengaluru Urban",
                existing::contains);

        assertNotEquals("KA-BENG", secondCode);
        assertTrue(secondCode.startsWith("KA-"));
        assertTrue(existing.add(secondCode));

        String thirdCode = DistrictCodeGenerator.generateUniqueCode(
                "KA",
                "Bengaluru Rural",
                existing::contains);
        assertNotEquals("KA-BENG", thirdCode);
        assertNotEquals(secondCode, thirdCode);
    }

    @Test
    void updateDistrictPreservesExistingCodeAndRejectsDuplicateCode() throws Exception {
        State ka = new State();
        setId(ka, 1L);
        ka.setCode("KA");
        ka.setName("Karnataka");
        ka.setType(StateType.STATE);

        District dakshina = new District();
        setId(dakshina, 10L);
        dakshina.setState(ka);
        dakshina.setName("Dakshina Kannada");
        dakshina.setCode("KA-DAKS");
        dakshina.setActive(true);

        District udupi = new District();
        setId(udupi, 11L);
        udupi.setState(ka);
        udupi.setName("Udupi");
        udupi.setCode("KA-UDUP");
        udupi.setActive(true);

        when(districtRepository.findByIdWithState(10L)).thenReturn(Optional.of(dakshina));
        when(districtRepository.findByState_IdAndNormalizedName(1L, "dakshina kannada"))
                .thenReturn(Optional.of(dakshina));
        when(districtRepository.findByCodeIgnoreCase("KA-UDUP")).thenReturn(Optional.of(udupi));
        when(districtRepository.save(any(District.class))).thenAnswer(inv -> inv.getArgument(0));
        when(assignmentRepository.findActiveByDistrictId(10L)).thenReturn(List.of());

        // Blank code preserves KA-DAKS without silently overwriting
        DistrictResponse updated = geoMasterService.updateDistrict(
                10L,
                new DistrictRequest(1L, "Dakshina Kannada", null, "520", true, List.of("Mangalore")),
                "admin@test.local");
        assertEquals("KA-DAKS", updated.code());

        // Attempting to change code to another district's code throws 409 CONFLICT
        ResponseStatusException conflict = assertThrows(
                ResponseStatusException.class,
                () -> geoMasterService.updateDistrict(
                        10L,
                        new DistrictRequest(1L, "Dakshina Kannada", "KA-UDUP", null, true, null),
                        "admin@test.local"));
        assertEquals(409, conflict.getStatusCode().value());
    }

    @Test
    void idempotentImportSkipsExistingDistrictsAndNeverOverwritesExistingCodes() throws Exception {
        State ka = new State();
        setId(ka, 1L);
        ka.setCode("KA");
        ka.setName("Karnataka");
        ka.setNormalizedName("karnataka");

        District udupi = new District();
        setId(udupi, 11L);
        udupi.setState(ka);
        udupi.setName("Udupi");
        udupi.setNormalizedName("udupi");
        udupi.setCode("KA-UDUP");

        when(stateRepository.findByNormalizedName("karnataka")).thenReturn(Optional.of(ka));
        when(districtRepository.findAll()).thenReturn(List.of(udupi));
        when(districtRepository.findByState_IdAndNormalizedName(1L, "udupi"))
                .thenReturn(Optional.of(udupi));
        when(stateRepository.count()).thenReturn(1L);
        when(districtRepository.count()).thenReturn(1L);

        GeoImportPayload payload = new GeoImportPayload(
                "Test",
                "1.0",
                List.of(new GeoImportPayload.StateImportEntry(
                        "KA",
                        "Karnataka",
                        "STATE",
                        null,
                        List.of(),
                        true,
                        List.of(new GeoImportPayload.DistrictImportEntry(
                                "Udupi", "KA-DIFF", null, List.of(), true)))));

        GeoImportSummaryResponse summary = geoMasterService.importMasterData(payload, "admin@test.local", false);
        assertEquals(0, summary.districtsCreated());
        assertEquals(1, summary.districtsSkippedExisting());
        assertEquals("KA-UDUP", udupi.getCode());
        assertFalse(summary.warnings().isEmpty());
    }

    private void setId(Object entity, Long id) throws Exception {
        Field f = entity.getClass().getDeclaredField("id");
        f.setAccessible(true);
        f.set(entity, id);
    }
}
