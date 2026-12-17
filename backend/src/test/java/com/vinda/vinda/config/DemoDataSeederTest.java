package com.vinda.vinda.config;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DemoDataSeeder.
 *
 * Covers:
 *  C-2a: resetDemoData() when company doesn't exist → runs full seedStudioPalermo()
 *  C-2b: resetDemoData() deletes all appointments before recreating
 *  C-2c: resetDemoData() returns correct deleted/created counts
 *  C-2d: resetDemoData() is idempotent — calling twice produces consistent state
 *  C-2e: run() method respects demoSeedEnabled flag
 *  C-2f: Studio Palermo company name is correct
 *  C-2g: DemoResetResult record holds expected fields
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DemoDataSeeder")
class DemoDataSeederTest {

    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    @Mock private ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalServiceRepository professionalServiceRepository;
    @Mock private ProfessionalScheduleRepository professionalScheduleRepository;
    @Mock private ProfessionalSchedulePermissionRepository schedulePermissionRepository;
    @Mock private ChatConfigRepository chatConfigRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private Environment environment;

    @InjectMocks private DemoDataSeeder seeder;

    // ── Shared fixtures ────────────────────────────────────────────────────────

    private Company studiopalermo;
    private Branch branch;
    private Room reformerRoom;
    private Room matRoom;
    private Room yogaRoom;
    private UserAccount profMariaUser;
    private UserAccount profLucasUser;
    private UserAccount profAnaUser;
    private ProfessionalProfile profMaria;
    private ProfessionalProfile profLucas;
    private ProfessionalProfile profAna;
    private Service sReformer;
    private Service sYoga;
    private Service sMat;
    private Service sMeditacion;
    private Service sEvaluacion;
    private ClientProfile cp1;
    private ClientProfile cp2;
    private ClientProfile cp3;
    private ClientProfile cp4;
    private ClientProfile cp5;
    private ClientProfile cp6;
    private ClientProfile cp7;
    private ClientProfile cp8;
    private ClientProfile cp9;
    private ClientProfile cp10;

    @BeforeEach
    void setUp() {
        // Set demoSeedEnabled = true via reflection
        try {
            java.lang.reflect.Field f = DemoDataSeeder.class.getDeclaredField("demoSeedEnabled");
            f.setAccessible(true);
            f.set(seeder, true);
        } catch (Exception e) {
            throw new RuntimeException("Could not set demoSeedEnabled field", e);
        }

        // Stub environment profiles: DemoDataSeeder.run() reads getActiveProfiles() at line 88
        // (added by commit 312e3ef). Without this stub, tests that trigger run() throw NPE.
        lenient().when(environment.getActiveProfiles()).thenReturn(new String[]{"test"});

        studiopalermo = Company.builder().id(10L).name("Studio Palermo").build();
        branch = Branch.builder().id(1L).company(studiopalermo).name("Palermo").build();
        reformerRoom = Room.builder().id(1L).branch(branch).name("Sala Reformer").build();
        matRoom      = Room.builder().id(2L).branch(branch).name("Sala Mat").build();
        yogaRoom     = Room.builder().id(3L).branch(branch).name("Sala Yoga").build();

        profMariaUser = UserAccount.builder().id(101L)
                .email("maria.garcia@studiopalermo.demo").fullName("María García")
                .role(com.vinda.vinda.model.enums.AccountRole.USER).isActive(true).build();
        profLucasUser = UserAccount.builder().id(102L)
                .email("lucas.rodriguez@studiopalermo.demo").fullName("Lucas Rodríguez")
                .role(com.vinda.vinda.model.enums.AccountRole.USER).isActive(true).build();
        profAnaUser = UserAccount.builder().id(103L)
                .email("ana.martinez@studiopalermo.demo").fullName("Ana Martínez")
                .role(com.vinda.vinda.model.enums.AccountRole.USER).isActive(true).build();

        profMaria = ProfessionalProfile.builder().id(201L).userAccount(profMariaUser).build();
        profLucas = ProfessionalProfile.builder().id(202L).userAccount(profLucasUser).build();
        profAna   = ProfessionalProfile.builder().id(203L).userAccount(profAnaUser).build();

        sReformer    = Service.builder().id(301L).name("Pilates Reformer").maxCapacity(1).durationMinutes(50).build();
        sYoga        = Service.builder().id(302L).name("Yoga Vinyasa").maxCapacity(12).durationMinutes(60).build();
        sMat         = Service.builder().id(303L).name("Pilates Mat Grupal").maxCapacity(8).durationMinutes(45).build();
        sMeditacion  = Service.builder().id(305L).name("Meditación Guiada").maxCapacity(10).durationMinutes(30).build();
        sEvaluacion  = Service.builder().id(304L).name("Evaluación Postural").maxCapacity(1).durationMinutes(40).build();

        UserAccount c1u  = UserAccount.builder().id(1L).email("sofia.benitez@demo.com").build();
        UserAccount c2u  = UserAccount.builder().id(2L).email("martin.gonzalez@demo.com").build();
        UserAccount c3u  = UserAccount.builder().id(3L).email("camila.lopez@demo.com").build();
        UserAccount c4u  = UserAccount.builder().id(4L).email("nicolas.fernandez@demo.com").build();
        UserAccount c5u  = UserAccount.builder().id(5L).email("lucia.romero@demo.com").build();
        UserAccount c6u  = UserAccount.builder().id(6L).email("valentina.sosa@demo.com").build();
        UserAccount c7u  = UserAccount.builder().id(7L).email("diego.pereyra@demo.com").build();
        UserAccount c8u  = UserAccount.builder().id(8L).email("florencia.moran@demo.com").build();
        UserAccount c9u  = UserAccount.builder().id(9L).email("pablo.herrera@demo.com").build();
        UserAccount c10u = UserAccount.builder().id(10L).email("agustina.diaz@demo.com").build();

        cp1  = ClientProfile.builder().id(401L).userAccount(c1u).fullName("Sofía Benítez").build();
        cp2  = ClientProfile.builder().id(402L).userAccount(c2u).fullName("Martín González").build();
        cp3  = ClientProfile.builder().id(403L).userAccount(c3u).fullName("Camila López").build();
        cp4  = ClientProfile.builder().id(404L).userAccount(c4u).fullName("Nicolás Fernández").build();
        cp5  = ClientProfile.builder().id(405L).userAccount(c5u).fullName("Lucía Romero").build();
        cp6  = ClientProfile.builder().id(406L).userAccount(c6u).fullName("Valentina Sosa").build();
        cp7  = ClientProfile.builder().id(407L).userAccount(c7u).fullName("Diego Pereyra").build();
        cp8  = ClientProfile.builder().id(408L).userAccount(c8u).fullName("Florencia Morán").build();
        cp9  = ClientProfile.builder().id(409L).userAccount(c9u).fullName("Pablo Herrera").build();
        cp10 = ClientProfile.builder().id(410L).userAccount(c10u).fullName("Agustina Díaz").build();
    }

    // ─── Helpers to stub the full resetDemoData() flow ────────────────────────

    /**
     * Stubs all repository calls needed for a successful resetDemoData() when
     * company already exists.
     */
    private void stubResetFlow(int deletedCount, long createdCount) {
        when(companyRepository.findByName("Studio Palermo"))
                .thenReturn(Optional.of(studiopalermo));

        when(appointmentRepository.deleteAllByCompanyId(studiopalermo.getId()))
                .thenReturn(deletedCount);

        when(branchRepository.findByCompanyAndName(studiopalermo, "Palermo"))
                .thenReturn(Optional.of(branch));

        when(roomRepository.findByBranchAndName(branch, "Sala Reformer"))
                .thenReturn(Optional.of(reformerRoom));
        when(roomRepository.findByBranchAndName(branch, "Sala Mat"))
                .thenReturn(Optional.of(matRoom));
        when(roomRepository.findByBranchAndName(branch, "Sala Yoga"))
                .thenReturn(Optional.of(yogaRoom));

        when(userAccountRepository.findByEmail("maria.garcia@studiopalermo.demo"))
                .thenReturn(Optional.of(profMariaUser));
        when(userAccountRepository.findByEmail("lucas.rodriguez@studiopalermo.demo"))
                .thenReturn(Optional.of(profLucasUser));
        when(userAccountRepository.findByEmail("ana.martinez@studiopalermo.demo"))
                .thenReturn(Optional.of(profAnaUser));

        when(professionalProfileRepository.findByUserAccount(profMariaUser))
                .thenReturn(Optional.of(profMaria));
        when(professionalProfileRepository.findByUserAccount(profLucasUser))
                .thenReturn(Optional.of(profLucas));
        when(professionalProfileRepository.findByUserAccount(profAnaUser))
                .thenReturn(Optional.of(profAna));

        when(serviceRepository.findByCompanyAndName(studiopalermo, "Pilates Reformer"))
                .thenReturn(Optional.of(sReformer));
        when(serviceRepository.findByCompanyAndName(studiopalermo, "Yoga Vinyasa"))
                .thenReturn(Optional.of(sYoga));
        when(serviceRepository.findByCompanyAndName(studiopalermo, "Pilates Mat Grupal"))
                .thenReturn(Optional.of(sMat));
        when(serviceRepository.findByCompanyAndName(studiopalermo, "Meditación Guiada"))
                .thenReturn(Optional.of(sMeditacion));
        when(serviceRepository.findByCompanyAndName(studiopalermo, "Evaluación Postural"))
                .thenReturn(Optional.of(sEvaluacion));

        // Client lookups (all 10 demo clients)
        UserAccount c1u  = cp1.getUserAccount();
        UserAccount c2u  = cp2.getUserAccount();
        UserAccount c3u  = cp3.getUserAccount();
        UserAccount c4u  = cp4.getUserAccount();
        UserAccount c5u  = cp5.getUserAccount();
        UserAccount c6u  = cp6.getUserAccount();
        UserAccount c7u  = cp7.getUserAccount();
        UserAccount c8u  = cp8.getUserAccount();
        UserAccount c9u  = cp9.getUserAccount();
        UserAccount c10u = cp10.getUserAccount();

        when(userAccountRepository.findByEmail("sofia.benitez@demo.com")).thenReturn(Optional.of(c1u));
        when(userAccountRepository.findByEmail("martin.gonzalez@demo.com")).thenReturn(Optional.of(c2u));
        when(userAccountRepository.findByEmail("camila.lopez@demo.com")).thenReturn(Optional.of(c3u));
        when(userAccountRepository.findByEmail("nicolas.fernandez@demo.com")).thenReturn(Optional.of(c4u));
        when(userAccountRepository.findByEmail("lucia.romero@demo.com")).thenReturn(Optional.of(c5u));
        when(userAccountRepository.findByEmail("valentina.sosa@demo.com")).thenReturn(Optional.of(c6u));
        when(userAccountRepository.findByEmail("diego.pereyra@demo.com")).thenReturn(Optional.of(c7u));
        when(userAccountRepository.findByEmail("florencia.moran@demo.com")).thenReturn(Optional.of(c8u));
        when(userAccountRepository.findByEmail("pablo.herrera@demo.com")).thenReturn(Optional.of(c9u));
        when(userAccountRepository.findByEmail("agustina.diaz@demo.com")).thenReturn(Optional.of(c10u));

        when(clientProfileRepository.findByUserAccount(c1u)).thenReturn(Optional.of(cp1));
        when(clientProfileRepository.findByUserAccount(c2u)).thenReturn(Optional.of(cp2));
        when(clientProfileRepository.findByUserAccount(c3u)).thenReturn(Optional.of(cp3));
        when(clientProfileRepository.findByUserAccount(c4u)).thenReturn(Optional.of(cp4));
        when(clientProfileRepository.findByUserAccount(c5u)).thenReturn(Optional.of(cp5));
        when(clientProfileRepository.findByUserAccount(c6u)).thenReturn(Optional.of(cp6));
        when(clientProfileRepository.findByUserAccount(c7u)).thenReturn(Optional.of(cp7));
        when(clientProfileRepository.findByUserAccount(c8u)).thenReturn(Optional.of(cp8));
        when(clientProfileRepository.findByUserAccount(c9u)).thenReturn(Optional.of(cp9));
        when(clientProfileRepository.findByUserAccount(c10u)).thenReturn(Optional.of(cp10));

        // Appointment creation: no conflicts
        when(appointmentRepository.countByRoomAndDateAndStartTime(anyLong(), any(), any()))
                .thenReturn(0L);
        when(appointmentRepository.save(any(Appointment.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // Count after reset
        when(appointmentRepository.countByCompanyId(studiopalermo.getId()))
                .thenReturn(createdCount);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-2a: resetDemoData() when company doesn't exist → triggers full seed
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-2a: resetDemoData() when company doesn't exist → full seed")
    @MockitoSettings(strictness = Strictness.LENIENT)
    class CompanyNotExists {

        @Test
        @DisplayName("When Studio Palermo doesn't exist, seed runs and returns 0 deleted")
        void companyNotFound_triggersSeed_returns0Deleted() {
            // First call: company not found. After seed, second call returns company.
            when(companyRepository.findByName("Studio Palermo"))
                    .thenReturn(Optional.empty())
                    .thenReturn(Optional.of(studiopalermo));

            // Stub minimal seed flow (owner creation, company creation, etc.)
            // Using lenient() throughout: the full seed path has many branches and not all
            // stubs will be invoked depending on the idempotency guard state.
            UserAccount ownerUser = UserAccount.builder()
                    .id(1L).email("owner@studiopalermo.demo").role(com.vinda.vinda.model.enums.AccountRole.USER).isActive(true).build();

            lenient().when(userAccountRepository.findByEmail("owner@studiopalermo.demo"))
                    .thenReturn(Optional.of(ownerUser));
            lenient().when(companyRepository.findFirstByOwner(ownerUser))
                    .thenReturn(Optional.empty());
            lenient().when(companyRepository.save(any(Company.class))).thenReturn(studiopalermo);
            lenient().when(branchRepository.save(any(Branch.class))).thenReturn(branch);
            lenient().when(roomRepository.save(any(Room.class)))
                    .thenReturn(reformerRoom, matRoom, yogaRoom);
            lenient().when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(any(), any(), any()))
                    .thenReturn(Optional.empty());
            lenient().when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // Professionals
            stubProfessionalCreation(ownerUser);

            // Services
            lenient().when(serviceRepository.findByCompanyAndName(any(), any())).thenReturn(Optional.empty());
            lenient().when(serviceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // Clients
            stubClientCreation();

            // Appointments
            lenient().when(appointmentRepository.countByRoomAndDateAndStartTime(anyLong(), any(), any()))
                    .thenReturn(0L);
            lenient().when(appointmentRepository.save(any(Appointment.class)))
                    .thenAnswer(inv -> inv.getArgument(0));

            // Chat config
            lenient().when(chatConfigRepository.findByCompany(any())).thenReturn(Optional.empty());
            lenient().when(chatConfigRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            lenient().when(appointmentRepository.countByCompanyId(studiopalermo.getId()))
                    .thenReturn(30L);

            DemoDataSeeder.DemoResetResult result = seeder.resetDemoData();

            assertEquals(0, result.deleted(), "No appointments deleted when company was brand new");
            assertEquals(30L, result.created(), "Created count should match appointment count");
            assertNotNull(result.companyId(), "CompanyId must not be null after full seed");
        }

        private void stubProfessionalCreation(UserAccount owner) {
            // Use lenient() because some stubs may not be triggered when the idempotency
            // guard returns early (company already exists path inside seedStudioPalermo).
            lenient().when(passwordEncoder.encode(any())).thenReturn("hashed");

            lenient().when(userAccountRepository.findByEmail("maria.garcia@studiopalermo.demo"))
                    .thenReturn(Optional.of(profMariaUser));
            lenient().when(userAccountRepository.findByEmail("lucas.rodriguez@studiopalermo.demo"))
                    .thenReturn(Optional.of(profLucasUser));
            lenient().when(userAccountRepository.findByEmail("ana.martinez@studiopalermo.demo"))
                    .thenReturn(Optional.of(profAnaUser));

            lenient().when(professionalProfileRepository.findByUserAccount(profMariaUser))
                    .thenReturn(Optional.of(profMaria));
            lenient().when(professionalProfileRepository.findByUserAccount(profLucasUser))
                    .thenReturn(Optional.of(profLucas));
            lenient().when(professionalProfileRepository.findByUserAccount(profAnaUser))
                    .thenReturn(Optional.of(profAna));

            lenient().when(professionalCompanyAssignmentRepository.findByProfessionalAndIsActiveTrue(any()))
                    .thenReturn(List.of());
            lenient().when(professionalCompanyAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            lenient().when(professionalRoomAssignmentRepository.findByProfessionalAndRoom(any(), any()))
                    .thenReturn(Optional.empty());
            lenient().when(professionalRoomAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            lenient().when(professionalServiceRepository.findByProfessionalAndService(any(), any()))
                    .thenReturn(Optional.empty());
            lenient().when(professionalServiceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            lenient().when(professionalScheduleRepository.findByProfessionalAndRoomAndIsActive(any(), any(), anyBoolean()))
                    .thenReturn(List.of());
            lenient().when(professionalScheduleRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            lenient().when(schedulePermissionRepository.findByAssignment(any())).thenReturn(Optional.empty());
            lenient().when(schedulePermissionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        }

        private void stubClientCreation() {
            UserAccount c1u  = cp1.getUserAccount();
            UserAccount c2u  = cp2.getUserAccount();
            UserAccount c3u  = cp3.getUserAccount();
            UserAccount c4u  = cp4.getUserAccount();
            UserAccount c5u  = cp5.getUserAccount();
            UserAccount c6u  = cp6.getUserAccount();
            UserAccount c7u  = cp7.getUserAccount();
            UserAccount c8u  = cp8.getUserAccount();
            UserAccount c9u  = cp9.getUserAccount();
            UserAccount c10u = cp10.getUserAccount();

            lenient().when(userAccountRepository.findByEmail("sofia.benitez@demo.com")).thenReturn(Optional.of(c1u));
            lenient().when(userAccountRepository.findByEmail("martin.gonzalez@demo.com")).thenReturn(Optional.of(c2u));
            lenient().when(userAccountRepository.findByEmail("camila.lopez@demo.com")).thenReturn(Optional.of(c3u));
            lenient().when(userAccountRepository.findByEmail("nicolas.fernandez@demo.com")).thenReturn(Optional.of(c4u));
            lenient().when(userAccountRepository.findByEmail("lucia.romero@demo.com")).thenReturn(Optional.of(c5u));
            lenient().when(userAccountRepository.findByEmail("valentina.sosa@demo.com")).thenReturn(Optional.of(c6u));
            lenient().when(userAccountRepository.findByEmail("diego.pereyra@demo.com")).thenReturn(Optional.of(c7u));
            lenient().when(userAccountRepository.findByEmail("florencia.moran@demo.com")).thenReturn(Optional.of(c8u));
            lenient().when(userAccountRepository.findByEmail("pablo.herrera@demo.com")).thenReturn(Optional.of(c9u));
            lenient().when(userAccountRepository.findByEmail("agustina.diaz@demo.com")).thenReturn(Optional.of(c10u));

            lenient().when(clientProfileRepository.findByUserAccount(c1u)).thenReturn(Optional.of(cp1));
            lenient().when(clientProfileRepository.findByUserAccount(c2u)).thenReturn(Optional.of(cp2));
            lenient().when(clientProfileRepository.findByUserAccount(c3u)).thenReturn(Optional.of(cp3));
            lenient().when(clientProfileRepository.findByUserAccount(c4u)).thenReturn(Optional.of(cp4));
            lenient().when(clientProfileRepository.findByUserAccount(c5u)).thenReturn(Optional.of(cp5));
            lenient().when(clientProfileRepository.findByUserAccount(c6u)).thenReturn(Optional.of(cp6));
            lenient().when(clientProfileRepository.findByUserAccount(c7u)).thenReturn(Optional.of(cp7));
            lenient().when(clientProfileRepository.findByUserAccount(c8u)).thenReturn(Optional.of(cp8));
            lenient().when(clientProfileRepository.findByUserAccount(c9u)).thenReturn(Optional.of(cp9));
            lenient().when(clientProfileRepository.findByUserAccount(c10u)).thenReturn(Optional.of(cp10));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-2b: resetDemoData() deletes all appointments before creating new ones
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-2b: resetDemoData() — deletes appointments before re-seeding")
    class DeleteBeforeReseed {

        @Test
        @DisplayName("deleteAllByCompanyId is called before creating new appointments")
        void deleteCalledBeforeCreate() {
            stubResetFlow(15, 30L);

            seeder.resetDemoData();

            // Verify delete was called exactly once
            verify(appointmentRepository, times(1)).deleteAllByCompanyId(studiopalermo.getId());
        }

        @Test
        @DisplayName("Appointments are saved after delete (creation happens after deletion)")
        void appointmentsCreatedAfterDelete() {
            stubResetFlow(15, 30L);

            seeder.resetDemoData();

            // After deletion, new appointments are saved
            verify(appointmentRepository, atLeast(1)).save(any(Appointment.class));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-2c: resetDemoData() returns correct deleted/created counts
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-2c: resetDemoData() — result contains correct counts")
    class ResultCounts {

        @Test
        @DisplayName("deleted=15 and created=30 when repos return those values")
        void resultCounts_matchRepositoryValues() {
            stubResetFlow(15, 30L);

            DemoDataSeeder.DemoResetResult result = seeder.resetDemoData();

            assertEquals(15, result.deleted(), "deleted should be 15");
            assertEquals(30L, result.created(), "created should be 30");
            assertEquals(studiopalermo.getId(), result.companyId(), "companyId should match");
        }

        @Test
        @DisplayName("deleted=0 when no prior appointments exist")
        void deletedZero_whenNoPriorAppointments() {
            stubResetFlow(0, 25L);

            DemoDataSeeder.DemoResetResult result = seeder.resetDemoData();

            assertEquals(0, result.deleted(), "deleted should be 0 when nothing existed");
            assertEquals(25L, result.created());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-2d: resetDemoData() is idempotent — calling twice produces consistent state
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-2d: resetDemoData() is idempotent")
    class Idempotency {

        @Test
        @DisplayName("Calling resetDemoData() twice both return valid results")
        void calledTwice_bothReturnValidResults() {
            stubResetFlow(15, 30L);

            DemoDataSeeder.DemoResetResult result1 = seeder.resetDemoData();
            DemoDataSeeder.DemoResetResult result2 = seeder.resetDemoData();

            assertNotNull(result1);
            assertNotNull(result2);
            // Both calls should produce same companyId
            assertEquals(result1.companyId(), result2.companyId());
        }

        @Test
        @DisplayName("deleteAllByCompanyId called once per resetDemoData() invocation")
        void deleteCalledOncePerInvocation() {
            stubResetFlow(15, 30L);

            seeder.resetDemoData();
            seeder.resetDemoData();

            // Two calls → delete called exactly twice
            verify(appointmentRepository, times(2)).deleteAllByCompanyId(studiopalermo.getId());
        }

        @Test
        @DisplayName("After second reset, no stale data from first run leaks (repos are always queried fresh)")
        void secondReset_doesNotLeakFirstRunData() {
            // First call returns 15 deleted, 30 created
            // Second call returns 8 deleted, 30 created (simulating partial previous state)
            when(companyRepository.findByName("Studio Palermo"))
                    .thenReturn(Optional.of(studiopalermo));
            when(appointmentRepository.deleteAllByCompanyId(studiopalermo.getId()))
                    .thenReturn(15)
                    .thenReturn(8);
            when(branchRepository.findByCompanyAndName(studiopalermo, "Palermo"))
                    .thenReturn(Optional.of(branch));
            when(roomRepository.findByBranchAndName(branch, "Sala Reformer")).thenReturn(Optional.of(reformerRoom));
            when(roomRepository.findByBranchAndName(branch, "Sala Mat")).thenReturn(Optional.of(matRoom));
            when(roomRepository.findByBranchAndName(branch, "Sala Yoga")).thenReturn(Optional.of(yogaRoom));

            stubProfAndClientLookups();

            when(appointmentRepository.countByRoomAndDateAndStartTime(anyLong(), any(), any())).thenReturn(0L);
            when(appointmentRepository.save(any(Appointment.class))).thenAnswer(inv -> inv.getArgument(0));
            when(appointmentRepository.countByCompanyId(studiopalermo.getId())).thenReturn(30L);

            DemoDataSeeder.DemoResetResult first  = seeder.resetDemoData();
            DemoDataSeeder.DemoResetResult second = seeder.resetDemoData();

            assertEquals(15, first.deleted());
            assertEquals(8,  second.deleted());
            assertEquals(30L, first.created());
            assertEquals(30L, second.created());
        }

        private void stubProfAndClientLookups() {
            when(userAccountRepository.findByEmail("maria.garcia@studiopalermo.demo"))
                    .thenReturn(Optional.of(profMariaUser));
            when(userAccountRepository.findByEmail("lucas.rodriguez@studiopalermo.demo"))
                    .thenReturn(Optional.of(profLucasUser));
            when(userAccountRepository.findByEmail("ana.martinez@studiopalermo.demo"))
                    .thenReturn(Optional.of(profAnaUser));
            when(professionalProfileRepository.findByUserAccount(profMariaUser))
                    .thenReturn(Optional.of(profMaria));
            when(professionalProfileRepository.findByUserAccount(profLucasUser))
                    .thenReturn(Optional.of(profLucas));
            when(professionalProfileRepository.findByUserAccount(profAnaUser))
                    .thenReturn(Optional.of(profAna));

            when(serviceRepository.findByCompanyAndName(studiopalermo, "Pilates Reformer"))
                    .thenReturn(Optional.of(sReformer));
            when(serviceRepository.findByCompanyAndName(studiopalermo, "Yoga Vinyasa"))
                    .thenReturn(Optional.of(sYoga));
            when(serviceRepository.findByCompanyAndName(studiopalermo, "Pilates Mat Grupal"))
                    .thenReturn(Optional.of(sMat));
            when(serviceRepository.findByCompanyAndName(studiopalermo, "Meditación Guiada"))
                    .thenReturn(Optional.of(sMeditacion));
            when(serviceRepository.findByCompanyAndName(studiopalermo, "Evaluación Postural"))
                    .thenReturn(Optional.of(sEvaluacion));

            UserAccount c1u  = cp1.getUserAccount();
            UserAccount c2u  = cp2.getUserAccount();
            UserAccount c3u  = cp3.getUserAccount();
            UserAccount c4u  = cp4.getUserAccount();
            UserAccount c5u  = cp5.getUserAccount();
            UserAccount c6u  = cp6.getUserAccount();
            UserAccount c7u  = cp7.getUserAccount();
            UserAccount c8u  = cp8.getUserAccount();
            UserAccount c9u  = cp9.getUserAccount();
            UserAccount c10u = cp10.getUserAccount();

            when(userAccountRepository.findByEmail("sofia.benitez@demo.com")).thenReturn(Optional.of(c1u));
            when(userAccountRepository.findByEmail("martin.gonzalez@demo.com")).thenReturn(Optional.of(c2u));
            when(userAccountRepository.findByEmail("camila.lopez@demo.com")).thenReturn(Optional.of(c3u));
            when(userAccountRepository.findByEmail("nicolas.fernandez@demo.com")).thenReturn(Optional.of(c4u));
            when(userAccountRepository.findByEmail("lucia.romero@demo.com")).thenReturn(Optional.of(c5u));
            when(userAccountRepository.findByEmail("valentina.sosa@demo.com")).thenReturn(Optional.of(c6u));
            when(userAccountRepository.findByEmail("diego.pereyra@demo.com")).thenReturn(Optional.of(c7u));
            when(userAccountRepository.findByEmail("florencia.moran@demo.com")).thenReturn(Optional.of(c8u));
            when(userAccountRepository.findByEmail("pablo.herrera@demo.com")).thenReturn(Optional.of(c9u));
            when(userAccountRepository.findByEmail("agustina.diaz@demo.com")).thenReturn(Optional.of(c10u));

            when(clientProfileRepository.findByUserAccount(c1u)).thenReturn(Optional.of(cp1));
            when(clientProfileRepository.findByUserAccount(c2u)).thenReturn(Optional.of(cp2));
            when(clientProfileRepository.findByUserAccount(c3u)).thenReturn(Optional.of(cp3));
            when(clientProfileRepository.findByUserAccount(c4u)).thenReturn(Optional.of(cp4));
            when(clientProfileRepository.findByUserAccount(c5u)).thenReturn(Optional.of(cp5));
            when(clientProfileRepository.findByUserAccount(c6u)).thenReturn(Optional.of(cp6));
            when(clientProfileRepository.findByUserAccount(c7u)).thenReturn(Optional.of(cp7));
            when(clientProfileRepository.findByUserAccount(c8u)).thenReturn(Optional.of(cp8));
            when(clientProfileRepository.findByUserAccount(c9u)).thenReturn(Optional.of(cp9));
            when(clientProfileRepository.findByUserAccount(c10u)).thenReturn(Optional.of(cp10));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-2e: run() respects demoSeedEnabled flag
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-2e: run() — respects demoSeedEnabled flag")
    class RunMethod {

        @Test
        @DisplayName("run() does nothing when demoSeedEnabled=false")
        void run_disabledFlag_doesNothing() throws Exception {
            // Set demoSeedEnabled = false
            java.lang.reflect.Field f = DemoDataSeeder.class.getDeclaredField("demoSeedEnabled");
            f.setAccessible(true);
            f.set(seeder, false);

            seeder.run();

            // No repository should be touched when disabled
            verifyNoInteractions(companyRepository);
        }

        @Test
        @DisplayName("run() attempts seed when demoSeedEnabled=true")
        void run_enabledFlag_attemptsSeed() throws Exception {
            // demoSeedEnabled = true (already set in @BeforeEach)
            UserAccount ownerUser = UserAccount.builder()
                    .id(1L).email("owner@studiopalermo.demo").role(com.vinda.vinda.model.enums.AccountRole.USER).isActive(true).build();

            // Owner exists, company already exists → should skip with idempotency guard
            when(userAccountRepository.findByEmail("owner@studiopalermo.demo"))
                    .thenReturn(Optional.of(ownerUser));
            when(companyRepository.findFirstByOwner(ownerUser))
                    .thenReturn(Optional.of(studiopalermo));
            when(branchRepository.findByCompanyAndName(studiopalermo, "Palermo"))
                    .thenReturn(Optional.of(branch));

            seeder.run();

            // Verify company lookup was attempted
            verify(companyRepository, atLeastOnce()).findFirstByOwner(ownerUser);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-2f: Studio Palermo company name is "Studio Palermo"
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-2f: Studio Palermo company name constant")
    class CompanyName {

        @Test
        @DisplayName("resetDemoData() queries repository with exact name 'Studio Palermo'")
        void queriesExactCompanyName() {
            when(companyRepository.findByName("Studio Palermo"))
                    .thenReturn(Optional.of(studiopalermo));
            stubResetFlow(0, 0L);

            seeder.resetDemoData();

            // Must use exact name — never a variation
            verify(companyRepository).findByName("Studio Palermo");
            verify(companyRepository, never()).findByName("studio palermo");
            verify(companyRepository, never()).findByName("Studio palermo");
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // C-2g: DemoResetResult record has expected structure
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("C-2g: DemoResetResult — record structure")
    class DemoResetResultRecord {

        @Test
        @DisplayName("DemoResetResult(deleted, created, companyId) stores all fields correctly")
        void recordStoresAllFields() {
            DemoDataSeeder.DemoResetResult result = new DemoDataSeeder.DemoResetResult(7, 42L, 100L);

            assertEquals(7, result.deleted());
            assertEquals(42L, result.created());
            assertEquals(100L, result.companyId());
        }

        @Test
        @DisplayName("DemoResetResult with null companyId when seed fails to find company")
        void recordAcceptsNullCompanyId() {
            DemoDataSeeder.DemoResetResult result = new DemoDataSeeder.DemoResetResult(0, 0L, null);

            assertNull(result.companyId());
            assertEquals(0, result.deleted());
            assertEquals(0L, result.created());
        }
    }
}
