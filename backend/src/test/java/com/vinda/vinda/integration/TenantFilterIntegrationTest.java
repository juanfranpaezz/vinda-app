package com.vinda.vinda.integration;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.multitenancy.TenantContext;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for Hibernate tenant filter (tenantFilter).
 * Verifies that when the filter is enabled for a company, queries only
 * return data belonging to that company — preventing cross-tenant leaks.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Tenant Filter — Multi-tenant isolation via Hibernate Filter")
class TenantFilterIntegrationTest {

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired private CompanyRepository companyRepository;
    @Autowired private BranchRepository branchRepository;
    @Autowired private RoomRepository roomRepository;
    @Autowired private ServiceRepository serviceRepository;
    @Autowired private AppointmentRepository appointmentRepository;
    @Autowired private UserAccountRepository userAccountRepository;
    @Autowired private ProfessionalProfileRepository professionalProfileRepository;
    @Autowired private ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private StrikePolicyRepository strikePolicyRepository;
    @Autowired private TenantFilterManager tenantFilterManager;
    @Autowired private AppointmentRatingRepository appointmentRatingRepository;
    @Autowired private ProfessionalScheduleRepository professionalScheduleRepository;

    private Company companyA;
    private Company companyB;
    private Branch branchA;
    private Branch branchB;

    @BeforeEach
    void setUp() {
        UserAccount ownerA = userAccountRepository.save(UserAccount.builder()
                .email("tenant-test-owner-a@test.com")
                .passwordHash(passwordEncoder.encode("Test1234!"))
                .fullName("Owner A")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());

        UserAccount ownerB = userAccountRepository.save(UserAccount.builder()
                .email("tenant-test-owner-b@test.com")
                .passwordHash(passwordEncoder.encode("Test1234!"))
                .fullName("Owner B")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());

        companyA = companyRepository.save(Company.builder()
                .name("Tenant Test Company A")
                .owner(ownerA)
                .contactEmail("a@tenant-test.com")
                .isActive(true)
                .build());

        companyB = companyRepository.save(Company.builder()
                .name("Tenant Test Company B")
                .owner(ownerB)
                .contactEmail("b@tenant-test.com")
                .isActive(true)
                .build());

        branchA = branchRepository.save(Branch.builder()
                .company(companyA)
                .name("Branch A")
                .isActive(true)
                .build());

        branchB = branchRepository.save(Branch.builder()
                .company(companyB)
                .name("Branch B")
                .isActive(true)
                .build());
    }

    @AfterEach
    void tearDown() {
        disableTenantFilter();
    }

    // =========================================================
    // CASE 1: Branch isolation
    // =========================================================

    @Test
    @DisplayName("With tenant filter ON for Company A, only Company A branches are returned")
    void branchFilter_onlyReturnsTenantBranches() {
        enableTenantFilter(companyA.getId());

        List<Branch> branches = branchRepository.findAll();

        assertThat(branches).allMatch(b -> b.getCompany().getId().equals(companyA.getId()));
        assertThat(branches).noneMatch(b -> b.getCompany().getId().equals(companyB.getId()));
    }

    @Test
    @DisplayName("With tenant filter ON for Company B, Company A branches are invisible")
    void branchFilter_hidesOtherTenantData() {
        enableTenantFilter(companyB.getId());

        List<Branch> branches = branchRepository.findAll();

        assertThat(branches).allMatch(b -> b.getCompany().getId().equals(companyB.getId()));
        assertThat(branches).hasSize(1);
        assertThat(branches.get(0).getName()).isEqualTo("Branch B");
    }

    // =========================================================
    // CASE 2: Service isolation
    // =========================================================

    @Test
    @DisplayName("Services are isolated by tenant filter")
    void serviceFilter_isolatesByCompany() {
        serviceRepository.save(Service.builder()
                .company(companyA)
                .name("Service A")
                .durationMinutes(30)
                .maxCapacity(1)
                .build());

        serviceRepository.save(Service.builder()
                .company(companyB)
                .name("Service B")
                .durationMinutes(60)
                .maxCapacity(1)
                .build());

        enableTenantFilter(companyA.getId());
        List<Service> services = serviceRepository.findAll();

        assertThat(services).hasSize(1);
        assertThat(services.get(0).getName()).isEqualTo("Service A");
    }

    // =========================================================
    // CASE 3: Appointment isolation (most critical — 34 audit gaps)
    // =========================================================

    @Test
    @DisplayName("Appointments are isolated by tenant filter — Owner A cannot see Company B appointments")
    void appointmentFilter_crossTenantInvisible() {
        UserAccount profUserA = userAccountRepository.save(UserAccount.builder()
                .email("tenant-prof-a@test.com")
                .passwordHash(passwordEncoder.encode("Test1234!"))
                .fullName("Prof A")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());

        ProfessionalProfile profA = professionalProfileRepository.save(ProfessionalProfile.builder()
                .userAccount(profUserA)
                .fullName("Prof A")
                .isIndependent(false)
                .build());

        appointmentRepository.save(Appointment.builder()
                .company(companyA)
                .branch(branchA)
                .professional(profA)
                .date(LocalDate.of(2026, 3, 15))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(9, 45))
                .status(AppointmentStatus.AVAILABLE)
                .build());

        appointmentRepository.save(Appointment.builder()
                .company(companyB)
                .branch(branchB)
                .professional(profA)
                .date(LocalDate.of(2026, 3, 15))
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(10, 45))
                .status(AppointmentStatus.AVAILABLE)
                .build());

        enableTenantFilter(companyA.getId());
        List<Appointment> appointments = appointmentRepository.findAll();

        assertThat(appointments).hasSize(1);
        assertThat(appointments.get(0).getCompany().getId()).isEqualTo(companyA.getId());
    }

    // =========================================================
    // CASE 4: Without filter, all data is visible (admin / public behavior)
    // =========================================================

    @Test
    @DisplayName("Without tenant filter, all branches from all companies are visible")
    void noFilter_allDataVisible() {
        List<Branch> branches = branchRepository.findAll();

        assertThat(branches).hasSizeGreaterThanOrEqualTo(2);
        assertThat(branches).anyMatch(b -> b.getCompany().getId().equals(companyA.getId()));
        assertThat(branches).anyMatch(b -> b.getCompany().getId().equals(companyB.getId()));
    }

    // =========================================================
    // CASE 5: TenantFilterManager integration (controller path)
    // =========================================================

    @Test
    @DisplayName("TenantFilterManager.enableFilter() activates Hibernate filter — same path used by controllers")
    void tenantFilterManager_enableFilter_scopesQueries() {
        serviceRepository.save(Service.builder()
                .company(companyA).name("Svc A").durationMinutes(30).maxCapacity(1).build());
        serviceRepository.save(Service.builder()
                .company(companyB).name("Svc B").durationMinutes(30).maxCapacity(1).build());

        tenantFilterManager.enableFilter(companyA.getId());

        List<Service> services = serviceRepository.findAll();
        assertThat(services).hasSize(1);
        assertThat(services.get(0).getName()).isEqualTo("Svc A");

        List<Branch> branches = branchRepository.findAll();
        assertThat(branches).allMatch(b -> b.getCompany().getId().equals(companyA.getId()));
    }

    // =========================================================
    // CASE 6: Filter switching between companies
    // =========================================================

    @Test
    @DisplayName("Switching tenant filter from Company A to Company B shows only Company B data")
    void filterSwitch_showsCorrectTenantData() {
        serviceRepository.save(Service.builder()
                .company(companyA).name("Switch Svc A").durationMinutes(30).maxCapacity(1).build());
        serviceRepository.save(Service.builder()
                .company(companyB).name("Switch Svc B").durationMinutes(60).maxCapacity(1).build());

        tenantFilterManager.enableFilter(companyA.getId());
        List<Service> svcsA = serviceRepository.findAll();
        assertThat(svcsA).hasSize(1);
        assertThat(svcsA.get(0).getName()).isEqualTo("Switch Svc A");

        tenantFilterManager.disableFilter();
        tenantFilterManager.enableFilter(companyB.getId());
        List<Service> svcsB = serviceRepository.findAll();
        assertThat(svcsB).hasSize(1);
        assertThat(svcsB.get(0).getName()).isEqualTo("Switch Svc B");
    }

    // =========================================================
    // CASE 7: StrikePolicy isolation (covers StrikeController path)
    // =========================================================

    @Test
    @DisplayName("StrikePolicy is isolated by tenant filter — Owner A cannot see Company B policies")
    void strikePolicyFilter_crossTenantInvisible() {
        strikePolicyRepository.save(StrikePolicy.builder()
                .company(companyA).maxStrikes(3).minHoursBeforeCancel(2).build());
        strikePolicyRepository.save(StrikePolicy.builder()
                .company(companyB).maxStrikes(5).minHoursBeforeCancel(4).build());

        tenantFilterManager.enableFilter(companyA.getId());
        List<StrikePolicy> policies = strikePolicyRepository.findAll();

        assertThat(policies).hasSize(1);
        assertThat(policies.get(0).getMaxStrikes()).isEqualTo(3);
        assertThat(policies.get(0).getCompany().getId()).isEqualTo(companyA.getId());
    }

    // =========================================================
    // CASE 8: runAsTenant() per-company iteration (scheduled job pattern)
    // =========================================================

    @Test
    @DisplayName("runAsTenant iterating companies scopes filter correctly per-company and cleans up after")
    void runAsTenant_perCompanyIteration_noLeaks() {
        serviceRepository.save(Service.builder()
                .company(companyA).name("Job Svc A").durationMinutes(30).maxCapacity(1).build());
        serviceRepository.save(Service.builder()
                .company(companyB).name("Job Svc B").durationMinutes(60).maxCapacity(1).build());

        List<Company> companies = List.of(companyA, companyB);
        for (Company c : companies) {
            TenantContext.runAsTenant(c.getId(), () -> {
                enableTenantFilter(c.getId());
                List<Service> svcs = serviceRepository.findAll();
                assertThat(svcs).allMatch(s -> s.getCompany().getId().equals(c.getId()));
            });
        }

        assertThat(TenantContext.isSet()).isFalse();

        disableTenantFilter();
        List<Service> all = serviceRepository.findAll();
        assertThat(all).hasSizeGreaterThanOrEqualTo(2);
    }

    // =========================================================
    // CASE 9: Defensive TenantContext.clear() prevents stale context
    // =========================================================

    @Test
    @DisplayName("TenantContext.clear() at job start prevents stale tenant from filtering queries")
    void defensiveClear_preventsStaleFilter() {
        serviceRepository.save(Service.builder()
                .company(companyA).name("Clear Svc A").durationMinutes(30).maxCapacity(1).build());
        serviceRepository.save(Service.builder()
                .company(companyB).name("Clear Svc B").durationMinutes(60).maxCapacity(1).build());

        TenantContext.setTenantId(companyA.getId());
        enableTenantFilter(companyA.getId());
        assertThat(serviceRepository.findAll()).hasSize(1);

        disableTenantFilter();
        TenantContext.clear();

        assertThat(TenantContext.isSet()).isFalse();
        List<Service> all = serviceRepository.findAll();
        assertThat(all).hasSizeGreaterThanOrEqualTo(2);
    }

    // =========================================================
    // CASE 10: Room isolation via subquery filter (indirect entity)
    // =========================================================

    @Test
    @DisplayName("Room subquery filter: rooms in Company A branches invisible when filter is set to Company B")
    void roomSubqueryFilter_isolatesByCompanyViaBranch() {
        roomRepository.save(Room.builder().branch(branchA).name("Room A1").isActive(true).build());
        roomRepository.save(Room.builder().branch(branchA).name("Room A2").isActive(true).build());
        roomRepository.save(Room.builder().branch(branchB).name("Room B1").isActive(true).build());

        enableTenantFilter(companyA.getId());
        List<Room> rooms = roomRepository.findAll();

        assertThat(rooms).hasSize(2);
        assertThat(rooms).allMatch(r -> r.getBranch().getCompany().getId().equals(companyA.getId()));
        assertThat(rooms).extracting(Room::getName).containsExactlyInAnyOrder("Room A1", "Room A2");
    }

    // =========================================================
    // CASE 11: ProfessionalRoomAssignment isolation via subquery filter
    // =========================================================

    @Test
    @DisplayName("ProfessionalRoomAssignment subquery filter: assignments in Company B rooms invisible to Company A")
    void professionalRoomAssignmentSubqueryFilter_crossTenantInvisible() {
        Room roomA = roomRepository.save(Room.builder().branch(branchA).name("PRA Room A").isActive(true).build());
        Room roomB = roomRepository.save(Room.builder().branch(branchB).name("PRA Room B").isActive(true).build());

        UserAccount profUser = userAccountRepository.save(UserAccount.builder()
                .email("tenant-pra-prof@test.com")
                .passwordHash(passwordEncoder.encode("Test1234!"))
                .fullName("PRA Prof")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());
        ProfessionalProfile prof = professionalProfileRepository.save(ProfessionalProfile.builder()
                .userAccount(profUser).fullName("PRA Prof").isIndependent(false).build());

        professionalRoomAssignmentRepository.save(ProfessionalRoomAssignment.builder()
                .professional(prof).room(roomA).status(AssignmentStatus.ACCEPTED).isActive(true).build());
        professionalRoomAssignmentRepository.save(ProfessionalRoomAssignment.builder()
                .professional(prof).room(roomB).status(AssignmentStatus.ACCEPTED).isActive(true).build());

        enableTenantFilter(companyA.getId());
        List<ProfessionalRoomAssignment> assignments = professionalRoomAssignmentRepository.findAll();

        assertThat(assignments).hasSize(1);
        assertThat(assignments.get(0).getRoom().getBranch().getCompany().getId()).isEqualTo(companyA.getId());
    }

    // =========================================================
    // CASE 12: Owner A no puede ver turnos de Owner B (cross-tenant directo)
    // =========================================================

    @Test
    @DisplayName("Owner A filtrando por su companyId no puede ver los appointments de Owner B")
    void ownerA_cannotAccessOwnerB_appointments() {
        UserAccount profUser = userAccountRepository.save(UserAccount.builder()
                .email("shared-prof-case12@test.com")
                .passwordHash(passwordEncoder.encode("Test1234!"))
                .fullName("Shared Prof")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());
        ProfessionalProfile prof = professionalProfileRepository.save(ProfessionalProfile.builder()
                .userAccount(profUser).fullName("Shared Prof").isIndependent(false).build());

        appointmentRepository.save(Appointment.builder()
                .company(companyA).branch(branchA).professional(prof)
                .date(LocalDate.of(2026, 4, 1))
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(9, 30))
                .status(AppointmentStatus.AVAILABLE).build());

        appointmentRepository.save(Appointment.builder()
                .company(companyB).branch(branchB).professional(prof)
                .date(LocalDate.of(2026, 4, 1))
                .startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(10, 30))
                .status(AppointmentStatus.AVAILABLE).build());

        enableTenantFilter(companyA.getId());
        List<Appointment> results = appointmentRepository.findAll();

        assertThat(results).allMatch(a -> a.getCompany().getId().equals(companyA.getId()));
        assertThat(results).noneMatch(a -> a.getCompany().getId().equals(companyB.getId()));
    }

    // =========================================================
    // CASE 13: Owner A no puede ver servicios de Owner B
    // =========================================================

    @Test
    @DisplayName("Owner A filtrando por su companyId no puede ver los servicios de Owner B")
    void ownerA_cannotAccessOwnerB_services() {
        serviceRepository.save(Service.builder()
                .company(companyA).name("Corte A").durationMinutes(30).maxCapacity(1).build());
        serviceRepository.save(Service.builder()
                .company(companyB).name("Masaje B").durationMinutes(60).maxCapacity(1).build());

        enableTenantFilter(companyA.getId());
        List<Service> services = serviceRepository.findAll();

        assertThat(services).hasSize(1);
        assertThat(services.get(0).getName()).isEqualTo("Corte A");
        assertThat(services).noneMatch(s -> s.getCompany().getId().equals(companyB.getId()));
    }

    // =========================================================
    // CASE 14: Owner A no puede ver las sucursales (y por ende salas) de Owner B
    // =========================================================

    @Test
    @DisplayName("Aislamiento de sucursales: Owner A solo ve sus propias branches al activar el filtro")
    void ownerA_cannotAccessOwnerB_branches_withFilter() {
        enableTenantFilter(companyA.getId());
        List<Branch> branches = branchRepository.findAll();

        assertThat(branches).allMatch(b -> b.getCompany().getId().equals(companyA.getId()));
        assertThat(branches).noneMatch(b -> b.getCompany().getId().equals(companyB.getId()));
        assertThat(branches).extracting(Branch::getName).contains("Branch A");
    }

    // =========================================================
    // CASE 15: Ratings — no cruce de datos entre empresas (via Appointment.company)
    // =========================================================

    @Test
    @DisplayName("AppointmentRating.findAllByCompany — Owner A solo ve sus propias calificaciones, no las de Owner B")
    void ratings_crossTenantIsolation_viaCompanyQuery() {
        UserAccount profUser = userAccountRepository.save(UserAccount.builder()
                .email("rating-prof-case15@test.com")
                .passwordHash(passwordEncoder.encode("Test1234!"))
                .fullName("Rating Prof")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());
        ProfessionalProfile prof = professionalProfileRepository.save(ProfessionalProfile.builder()
                .userAccount(profUser).fullName("Rating Prof").isIndependent(false).build());

        Appointment apptA = appointmentRepository.save(Appointment.builder()
                .company(companyA).branch(branchA).professional(prof)
                .date(LocalDate.of(2026, 4, 2))
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(9, 30))
                .status(AppointmentStatus.AVAILABLE).build());

        Appointment apptB = appointmentRepository.save(Appointment.builder()
                .company(companyB).branch(branchB).professional(prof)
                .date(LocalDate.of(2026, 4, 2))
                .startTime(LocalTime.of(10, 0)).endTime(LocalTime.of(10, 30))
                .status(AppointmentStatus.AVAILABLE).build());

        appointmentRatingRepository.save(AppointmentRating.builder()
                .appointment(apptA).professionalRating(5).build());
        appointmentRatingRepository.save(AppointmentRating.builder()
                .appointment(apptB).professionalRating(3).build());

        List<AppointmentRating> ratingsA = appointmentRatingRepository.findAllByCompany(companyA.getId());
        List<AppointmentRating> ratingsB = appointmentRatingRepository.findAllByCompany(companyB.getId());

        assertThat(ratingsA).hasSize(1);
        assertThat(ratingsA.get(0).getProfessionalRating()).isEqualTo(5);
        assertThat(ratingsB).hasSize(1);
        assertThat(ratingsB.get(0).getProfessionalRating()).isEqualTo(3);
    }

    // =========================================================
    // CASE 16: Profesional de empresa A no ve horarios de empresa B con filtro activo
    // =========================================================

    @Test
    @DisplayName("ProfessionalSchedule — profesional de companyA no puede ver horarios de companyB con filtro activo")
    void professionalSchedule_crossTenantInvisible() {
        UserAccount profUser = userAccountRepository.save(UserAccount.builder()
                .email("sched-prof-case16@test.com")
                .passwordHash(passwordEncoder.encode("Test1234!"))
                .fullName("Sched Prof")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());
        ProfessionalProfile prof = professionalProfileRepository.save(ProfessionalProfile.builder()
                .userAccount(profUser).fullName("Sched Prof").isIndependent(false).build());

        professionalScheduleRepository.save(ProfessionalSchedule.builder()
                .professional(prof).company(companyA).branch(branchA)
                .weekday(Weekday.MONDAY)
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(17, 0))
                .isActive(true).source(ScheduleSource.MANUAL).isEditable(true).build());

        professionalScheduleRepository.save(ProfessionalSchedule.builder()
                .professional(prof).company(companyB).branch(branchB)
                .weekday(Weekday.TUESDAY)
                .startTime(LocalTime.of(9, 0)).endTime(LocalTime.of(17, 0))
                .isActive(true).source(ScheduleSource.MANUAL).isEditable(true).build());

        enableTenantFilter(companyA.getId());
        List<ProfessionalSchedule> schedules = professionalScheduleRepository.findAll();

        assertThat(schedules).allMatch(s -> s.getCompany().getId().equals(companyA.getId()));
        assertThat(schedules).noneMatch(s -> s.getCompany().getId().equals(companyB.getId()));
    }

    // =========================================================
    // CASE 17: Salas (Room) — aislamiento entre empresas vía filtro de subquery
    // =========================================================

    @Test
    @DisplayName("Room — companyB no puede ver salas de companyA cuando el filtro está activo para B")
    void rooms_companyB_cannotSeeCompanyA_rooms() {
        roomRepository.save(Room.builder().branch(branchA).name("Sala CrossB-A1").isActive(true).build());
        roomRepository.save(Room.builder().branch(branchA).name("Sala CrossB-A2").isActive(true).build());
        roomRepository.save(Room.builder().branch(branchB).name("Sala CrossB-B1").isActive(true).build());

        enableTenantFilter(companyB.getId());
        List<Room> rooms = roomRepository.findAll();

        assertThat(rooms).hasSize(1);
        assertThat(rooms.get(0).getName()).isEqualTo("Sala CrossB-B1");
        assertThat(rooms).noneMatch(r -> r.getBranch().getCompany().getId().equals(companyA.getId()));
    }

    // =========================================================
    // CASE 18: StrikePolicy — ninguna empresa puede modificar políticas de la otra
    // =========================================================

    @Test
    @DisplayName("StrikePolicy — con filtro de companyB activo, las políticas de companyA son invisibles")
    void strikePolicy_companyB_cannotSeeCompanyA_policies() {
        strikePolicyRepository.save(StrikePolicy.builder()
                .company(companyA).maxStrikes(2).minHoursBeforeCancel(1).build());
        strikePolicyRepository.save(StrikePolicy.builder()
                .company(companyB).maxStrikes(10).minHoursBeforeCancel(6).build());

        enableTenantFilter(companyB.getId());
        List<StrikePolicy> policies = strikePolicyRepository.findAll();

        assertThat(policies).hasSize(1);
        assertThat(policies.get(0).getMaxStrikes()).isEqualTo(10);
        assertThat(policies.get(0).getCompany().getId()).isEqualTo(companyB.getId());
    }

    // =========================================================
    // Helpers
    // =========================================================

    private void enableTenantFilter(Long companyId) {
        TenantContext.setTenantId(companyId);
        Session session = entityManager.unwrap(Session.class);
        session.enableFilter("tenantFilter").setParameter("companyId", companyId);
    }

    private void disableTenantFilter() {
        TenantContext.clear();
        try {
            Session session = entityManager.unwrap(Session.class);
            session.disableFilter("tenantFilter");
        } catch (Exception ignored) {}
    }
}
