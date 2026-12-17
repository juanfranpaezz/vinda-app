package com.vinda.vinda.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.company.CompanyConfigurationDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ClientsPerAppointment;
import com.vinda.vinda.model.enums.OwnerType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.impl.CompanyConfigurationServiceImpl;
import com.vinda.vinda.service.validator.CompanyConfigurationValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios para CompanyConfigurationServiceImpl.
 *
 * Verifica:
 * - Generación correcta del preset JSON
 * - Flujo de creación con todas las combinaciones
 * - Derivación correcta de minProfessionalsRequired
 * - Creación de branches y rooms según configuración
 * - Actualización de StrikePolicy con valores del wizard
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CompanyConfigurationService")
class CompanyConfigurationServiceTest {

    @Mock private CompanyService companyService;
    @Mock private BranchService branchService;
    @Mock private BranchRepository branchRepository;
    @Mock private RoomService roomService;
    @Mock private CompanyRepository companyRepository;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Spy  private ObjectMapper objectMapper = new ObjectMapper();
    @Spy  private CompanyConfigurationValidator configurationValidator = new CompanyConfigurationValidator();

    @InjectMocks
    private CompanyConfigurationServiceImpl service;

    private UserAccount owner;

    @BeforeEach
    void setUp() {
        owner = UserAccount.builder()
                .id(1L)
                .email("test@example.com")
                .build();
    }

    private CompanyConfigurationDTO.CompanyConfigurationDTOBuilder validConfig() {
        return CompanyConfigurationDTO.builder()
                .ownerType(OwnerType.COMPANY_OWNER)
                .ownerIsProfessional(false)
                .hasEmployees(true)
                .branchType(BranchType.SINGLE)
                .hasMultipleRooms(false)
                .professionalsPerAppointment(ProfessionalsPerAppointment.ONE)
                .clientsPerAppointment(ClientsPerAppointment.ONE)
                .defaultSlotMinutes(45)
                .minHoursBeforeBooking(24)
                .maxDaysBeforeBooking(30)
                .minHoursBeforeCancel(24)
                .maxStrikes(3)
                .allowEmergencyBooking(false)
                .autoApproveBookings(true)
                .category("SALUD_GENERAL")
                .description("Clínica de prueba")
                .branchAddress("Av. Test 123");
    }

    private Company buildCompany(Long id) {
        return Company.builder()
                .id(id)
                .name("Test Company")
                .owner(owner)
                .isActive(true)
                .minHoursBeforeBooking(24)
                .build();
    }

    // ═══════════════════════════════════════════════════════════════════
    //  generateConfigurationPreset
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("generateConfigurationPreset()")
    class GeneratePreset {

        @Test
        @DisplayName("Preset contiene todos los campos legacy obligatorios")
        void presetContainsLegacyFields() throws Exception {
            CompanyConfigurationDTO dto = validConfig().build();

            String json = service.generateConfigurationPreset(dto);
            Map<String, Object> preset = objectMapper.readValue(json, new TypeReference<>() {});

            assertEquals("COMPANY_OWNER", preset.get("ownerType"));
            assertEquals(false, preset.get("ownerIsProfessional"));
            assertEquals(true, preset.get("hasEmployees"));
            assertEquals("SINGLE", preset.get("branchType"));
            assertEquals(false, preset.get("hasMultipleRooms"));
            assertEquals("ONE", preset.get("professionalsPerAppointment"));
            assertEquals("ONE", preset.get("clientsPerAppointment"));
        }

        @Test
        @DisplayName("Preset incluye campos nuevos del wizard cuando están presentes")
        void presetContainsNewFields() throws Exception {
            CompanyConfigurationDTO dto = validConfig()
                    .category("ODONTOLOGIA")
                    .autoApproveBookings(false)
                    .hasMultipleBranches(true)
                    .maxDaysBeforeBooking(60)
                    .allowEmergencyBooking(true)
                    .minHoursBeforeCancel(12)
                    .maxStrikes(5)
                    .build();

            String json = service.generateConfigurationPreset(dto);
            Map<String, Object> preset = objectMapper.readValue(json, new TypeReference<>() {});

            assertEquals("ODONTOLOGIA", preset.get("category"));
            assertEquals(false, preset.get("autoApproveBookings"));
            assertEquals(true, preset.get("hasMultipleBranches"));
            assertEquals(60, preset.get("maxDaysBeforeBooking"));
            assertEquals(true, preset.get("allowEmergencyBooking"));
            assertEquals(12, preset.get("minHoursBeforeCancel"));
            assertEquals(5, preset.get("maxStrikes"));
        }

        @Test
        @DisplayName("Preset omite campos nuevos cuando son null")
        void presetOmitsNullNewFields() throws Exception {
            CompanyConfigurationDTO dto = validConfig()
                    .category(null)
                    .autoApproveBookings(null)
                    .hasMultipleBranches(null)
                    .maxDaysBeforeBooking(null)
                    .allowEmergencyBooking(null)
                    .minHoursBeforeCancel(null)
                    .maxStrikes(null)
                    .build();

            String json = service.generateConfigurationPreset(dto);
            Map<String, Object> preset = objectMapper.readValue(json, new TypeReference<>() {});

            assertFalse(preset.containsKey("category"));
            assertFalse(preset.containsKey("autoApproveBookings"));
            assertFalse(preset.containsKey("hasMultipleBranches"));
            assertFalse(preset.containsKey("maxDaysBeforeBooking"));
            assertFalse(preset.containsKey("allowEmergencyBooking"));
            assertFalse(preset.containsKey("minHoursBeforeCancel"));
            assertFalse(preset.containsKey("maxStrikes"));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  deriveMinProfessionalsRequired
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Derivación de minProfessionalsRequired")
    class DeriveMinProfessionals {

        @ParameterizedTest
        @MethodSource("profToMinRequired")
        @DisplayName("Cada ProfessionalsPerAppointment produce el minProfessionalsRequired correcto")
        void correctDerivation(ProfessionalsPerAppointment ppa, int expectedMin) {
            CompanyConfigurationDTO dto = validConfig()
                    .professionalsPerAppointment(ppa)
                    .build();

            Company company = buildCompany(1L);
            Branch branch = Branch.builder().id(1L).company(company).name("Test").build();
            StrikePolicy policy = StrikePolicy.builder().id(1L).company(company).build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any())).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(Collections.emptyList());
            when(branchService.create(any(), anyString(), any(), any(), anyBoolean(), anyString())).thenReturn(branch);

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
            verify(companyRepository, atLeastOnce()).save(captor.capture());

            Company saved = captor.getAllValues().get(0);
            assertEquals(expectedMin, saved.getMinProfessionalsRequired(),
                    "PPA=" + ppa + " should produce minProf=" + expectedMin);
        }

        static Stream<Arguments> profToMinRequired() {
            return Stream.of(
                    Arguments.of(ProfessionalsPerAppointment.ONE, 1),
                    Arguments.of(ProfessionalsPerAppointment.NONE, 0),
                    Arguments.of(ProfessionalsPerAppointment.MULTIPLE, 2),
                    Arguments.of(ProfessionalsPerAppointment.ONE_OR_MORE, 1),
                    Arguments.of(ProfessionalsPerAppointment.ANY, 0),
                    Arguments.of(ProfessionalsPerAppointment.ZERO_OR_ONE, 0)
            );
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  createInitialBranchAndRooms
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Creación de branches y rooms")
    class BranchAndRoomCreation {

        @Test
        @DisplayName("VIRTUAL_ONLY: no crea branch ni rooms")
        void virtualOnly_noBranchNoRooms() {
            CompanyConfigurationDTO dto = validConfig()
                    .branchType(BranchType.VIRTUAL_ONLY)
                    .hasMultipleRooms(null)
                    .build();

            Company company = buildCompany(1L);
            StrikePolicy policy = StrikePolicy.builder().id(1L).company(company).build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any())).thenAnswer(i -> i.getArgument(0));

            service.createCompanyWithConfiguration(owner, "Virtual Co", dto);

            verify(branchService, never()).create(any(), anyString(), any(), any(), anyBoolean(), anyString());
            verify(roomService, never()).create(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("SINGLE + hasMultipleRooms=false: crea 1 branch, 0 rooms extra")
        void single_singleRoom() {
            CompanyConfigurationDTO dto = validConfig()
                    .branchType(BranchType.SINGLE)
                    .hasMultipleRooms(false)
                    .branchAddress("Av. Siempre Viva 742")
                    .build();

            Company company = buildCompany(1L);
            Branch branch = Branch.builder().id(10L).company(company).name("Test Branch").build();
            StrikePolicy policy = StrikePolicy.builder().id(1L).company(company).build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any())).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(Collections.emptyList());
            when(branchService.create(any(), anyString(), eq("Av. Siempre Viva 742"), any(), anyBoolean(), anyString()))
                    .thenReturn(branch);

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            verify(branchService, times(1)).create(any(), anyString(), eq("Av. Siempre Viva 742"), any(), anyBoolean(), anyString());
            verify(roomService, never()).create(any(), anyString(), any(), anyInt(), any());

            ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
            verify(companyRepository, atLeastOnce()).save(captor.capture());
            List<Company> savedCompanies = captor.getAllValues();
            Company lastSaved = savedCompanies.get(savedCompanies.size() - 1);
            assertEquals(branch, lastSaved.getDefaultBranch());
        }

        @Test
        @DisplayName("SINGLE + hasMultipleRooms=true: crea 1 branch + 2 rooms extra")
        void single_multipleRooms() {
            CompanyConfigurationDTO dto = validConfig()
                    .branchType(BranchType.SINGLE)
                    .hasMultipleRooms(true)
                    .build();

            Company company = buildCompany(1L);
            Branch branch = Branch.builder().id(10L).company(company).name("Test Branch").build();
            Room room2 = Room.builder().id(20L).branch(branch).name("Sala 2").build();
            Room room3 = Room.builder().id(21L).branch(branch).name("Sala 3").build();
            StrikePolicy policy = StrikePolicy.builder().id(1L).company(company).build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any())).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(Collections.emptyList());
            when(branchService.create(any(), anyString(), any(), any(), anyBoolean(), anyString())).thenReturn(branch);
            when(roomService.create(eq(branch), eq("Sala 2"), any(), anyInt(), any())).thenReturn(room2);
            when(roomService.create(eq(branch), eq("Sala 3"), any(), anyInt(), any())).thenReturn(room3);

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            verify(branchService, times(1)).create(any(), anyString(), any(), any(), anyBoolean(), anyString());
            verify(roomService, times(2)).create(any(), anyString(), any(), anyInt(), any());
        }

        @Test
        @DisplayName("Branches existentes: no crea duplicados (idempotencia)")
        void existingBranches_skipsCreation() {
            CompanyConfigurationDTO dto = validConfig()
                    .branchType(BranchType.SINGLE)
                    .hasMultipleRooms(false)
                    .build();

            Company company = buildCompany(1L);
            Branch existingBranch = Branch.builder().id(5L).company(company).name("Existing").build();
            StrikePolicy policy = StrikePolicy.builder().id(1L).company(company).build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any())).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(List.of(existingBranch));

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            verify(branchService, never()).create(any(), anyString(), any(), any(), anyBoolean(), anyString());
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  StrikePolicy updates
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Actualización de StrikePolicy")
    class StrikePolicyUpdates {

        @Test
        @DisplayName("StrikePolicy se actualiza con valores del wizard")
        void strikePolicyUpdatedFromWizard() {
            CompanyConfigurationDTO dto = validConfig()
                    .minHoursBeforeCancel(12)
                    .maxStrikes(5)
                    .build();

            Company company = buildCompany(1L);
            StrikePolicy policy = StrikePolicy.builder()
                    .id(1L).company(company).maxStrikes(3).minHoursBeforeCancel(24).build();
            Branch branch = Branch.builder().id(10L).company(company).name("Test").build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(company)).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any(StrikePolicy.class))).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(Collections.emptyList());
            when(branchService.create(any(), anyString(), any(), any(), anyBoolean(), anyString())).thenReturn(branch);

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            ArgumentCaptor<StrikePolicy> captor = ArgumentCaptor.forClass(StrikePolicy.class);
            verify(strikePolicyRepository).save(captor.capture());
            StrikePolicy saved = captor.getValue();

            assertEquals(12, saved.getMinHoursBeforeCancel());
            assertEquals(5, saved.getMaxStrikes());
        }

        @Test
        @DisplayName("maxStrikes=null → StrikePolicy.maxStrikes=null (sin límite)")
        void nullMaxStrikes_strikePolicyUnlimited() {
            CompanyConfigurationDTO dto = validConfig()
                    .minHoursBeforeCancel(0)
                    .maxStrikes(null)
                    .build();

            Company company = buildCompany(1L);
            StrikePolicy policy = StrikePolicy.builder()
                    .id(1L).company(company).maxStrikes(3).minHoursBeforeCancel(24).build();
            Branch branch = Branch.builder().id(10L).company(company).name("Test").build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(company)).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any(StrikePolicy.class))).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(Collections.emptyList());
            when(branchService.create(any(), anyString(), any(), any(), anyBoolean(), anyString())).thenReturn(branch);

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            ArgumentCaptor<StrikePolicy> captor = ArgumentCaptor.forClass(StrikePolicy.class);
            verify(strikePolicyRepository).save(captor.capture());
            assertNull(captor.getValue().getMaxStrikes());
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Enriched fields applied to Company entity
    // ═══════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Campos enriquecidos aplicados a Company")
    class EnrichedFieldsApplied {

        @Test
        @DisplayName("description, minHoursBeforeBooking, maxDays, allowEmergency se aplican")
        void enrichedFieldsPersisted() {
            CompanyConfigurationDTO dto = validConfig()
                    .description("Mi clínica")
                    .minHoursBeforeBooking(3)
                    .maxDaysBeforeBooking(60)
                    .allowEmergencyBooking(true)
                    .build();

            Company company = buildCompany(1L);
            StrikePolicy policy = StrikePolicy.builder().id(1L).company(company).build();
            Branch branch = Branch.builder().id(10L).company(company).name("Test").build();

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.of(policy));
            when(strikePolicyRepository.save(any())).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(Collections.emptyList());
            when(branchService.create(any(), anyString(), any(), any(), anyBoolean(), anyString())).thenReturn(branch);

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            assertEquals("Mi clínica", company.getDescription());
            assertEquals(3, company.getMinHoursBeforeBooking());
            assertEquals(60, company.getMaxDaysBeforeBooking());
            assertTrue(company.getAllowEmergencyBooking());
        }

        @Test
        @DisplayName("Campos null no sobrescriben los defaults")
        void nullFieldsDontOverrideDefaults() {
            CompanyConfigurationDTO dto = validConfig()
                    .description(null)
                    .minHoursBeforeBooking(null)
                    .maxDaysBeforeBooking(null)
                    .allowEmergencyBooking(null)
                    .minHoursBeforeCancel(null)
                    .build();

            Company company = buildCompany(1L);
            company.setMinHoursBeforeBooking(24);

            when(companyService.create(any(), anyString(), any(), any(), anyString())).thenReturn(company);
            when(companyRepository.save(any(Company.class))).thenAnswer(i -> i.getArgument(0));
            when(branchRepository.findByCompany(any())).thenReturn(Collections.emptyList());
            Branch branch = Branch.builder().id(10L).company(company).name("Test").build();
            when(branchService.create(any(), anyString(), any(), any(), anyBoolean(), anyString())).thenReturn(branch);

            service.createCompanyWithConfiguration(owner, "Test Co", dto);

            assertEquals(24, company.getMinHoursBeforeBooking());
            assertNull(company.getDescription());
        }
    }
}
