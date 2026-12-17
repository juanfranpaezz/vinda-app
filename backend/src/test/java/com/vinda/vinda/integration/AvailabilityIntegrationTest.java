package com.vinda.vinda.integration;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.*;
import com.vinda.vinda.repository.*;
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
 * Tests de integración para scheduling/disponibilidad de profesionales.
 *
 * Dominio crítico con 0 cobertura previa (identificado en auto-auditoría 2026-02-24).
 * Cubre los casos fundamentales de aislamiento multi-tenant y lógica de horarios.
 *
 * CASOS CUBIERTOS:
 * 1. Horario activo existe y se puede consultar
 * 2. Horario inactivo no aparece en consultas de activos
 * 3. Multi-tenant: horarios de empresa A no visibles al filtrar por empresa B
 * 4. Multi-tenant: dos profesionales en empresas distintas permanecen aislados
 * 5. Ausencia activa del profesional registrada correctamente para el día
 * 6. Profesional sin horario → lista vacía (no crash)
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
@DisplayName("Availability Integration Tests — dominio scheduling crítico")
class AvailabilityIntegrationTest {

    @Autowired
    private ProfessionalScheduleRepository scheduleRepository;

    @Autowired
    private ProfessionalProfileRepository professionalProfileRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private ProfessionalAbsenceRepository absenceRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Company companyA;
    private Company companyB;
    private ProfessionalProfile profesionalA;
    private ProfessionalProfile profesionalB;

    @BeforeEach
    void setUp() {
        // --- Owners (requeridos: Company.owner es NOT NULL UNIQUE) ---
        UserAccount ownerA = userAccountRepository.save(UserAccount.builder()
                .email("owner.alpha@integration-test.com")
                .passwordHash(passwordEncoder.encode("TestPass123!"))
                .fullName("Owner Alpha")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());

        UserAccount ownerB = userAccountRepository.save(UserAccount.builder()
                .email("owner.beta@integration-test.com")
                .passwordHash(passwordEncoder.encode("TestPass123!"))
                .fullName("Owner Beta")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());

        // --- Empresa A ---
        companyA = companyRepository.save(Company.builder()
                .name("Empresa Alpha Test")
                .owner(ownerA)
                .contactEmail("alpha@integration-test.com")
                .isActive(true)
                .build());

        // --- Empresa B (tenant diferente) ---
        companyB = companyRepository.save(Company.builder()
                .name("Empresa Beta Test")
                .owner(ownerB)
                .contactEmail("beta@integration-test.com")
                .isActive(true)
                .build());

        // --- Usuario + perfil profesional A ---
        UserAccount userA = userAccountRepository.save(UserAccount.builder()
                .email("prof.alpha@integration-test.com")
                .passwordHash(passwordEncoder.encode("TestPass123!"))
                .fullName("Juan Pérez")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());

        profesionalA = professionalProfileRepository.save(ProfessionalProfile.builder()
                .userAccount(userA)
                .fullName("Juan Pérez")
                .isIndependent(false)
                .build());

        // --- Usuario + perfil profesional B ---
        UserAccount userB = userAccountRepository.save(UserAccount.builder()
                .email("prof.beta@integration-test.com")
                .passwordHash(passwordEncoder.encode("TestPass123!"))
                .fullName("Ana García")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build());

        profesionalB = professionalProfileRepository.save(ProfessionalProfile.builder()
                .userAccount(userB)
                .fullName("Ana García")
                .isIndependent(false)
                .build());
    }

    // =========================================================
    // CASO 1: Horario activo se puede consultar
    // =========================================================

    @Test
    @DisplayName("Horario activo del profesional es recuperable")
    void activeSchedule_isPersisted_andRetrievable() {
        ProfessionalSchedule schedule = scheduleRepository.save(ProfessionalSchedule.builder()
                .professional(profesionalA)
                .company(companyA)
                .weekday(Weekday.MONDAY)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(18, 0))
                .isActive(true)
                .source(ScheduleSource.MANUAL)
                .build());

        List<ProfessionalSchedule> found = scheduleRepository
                .findByProfessionalAndIsActive(profesionalA, true);

        assertThat(found).isNotEmpty();
        assertThat(found).anyMatch(s -> s.getId().equals(schedule.getId()));
        assertThat(found.get(0).getWeekday()).isEqualTo(Weekday.MONDAY);
        assertThat(found.get(0).getStartTime()).isEqualTo(LocalTime.of(9, 0));
    }

    // =========================================================
    // CASO 2: Horario inactivo NO aparece en consultas de activos
    // =========================================================

    @Test
    @DisplayName("Horario inactivo no aparece en consultas filtradas por isActive=true")
    void inactiveSchedule_notReturnedInActiveOnlyQuery() {
        scheduleRepository.save(ProfessionalSchedule.builder()
                .professional(profesionalA)
                .company(companyA)
                .weekday(Weekday.TUESDAY)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(16, 0))
                .isActive(false)
                .source(ScheduleSource.MANUAL)
                .build());

        List<ProfessionalSchedule> activos = scheduleRepository
                .findByProfessionalAndIsActive(profesionalA, true);

        assertThat(activos).isEmpty();
    }

    // =========================================================
    // CASO 3: Multi-tenant — horarios de empresa A no visibles para empresa B
    // =========================================================

    @Test
    @DisplayName("Multi-tenant: horario creado para empresa A no aparece al filtrar por empresa B")
    void multiTenant_scheduleOfCompanyA_notVisibleWhenFilteringByCompanyB() {
        scheduleRepository.save(ProfessionalSchedule.builder()
                .professional(profesionalA)
                .company(companyA)
                .weekday(Weekday.WEDNESDAY)
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(17, 0))
                .isActive(true)
                .source(ScheduleSource.MANUAL)
                .build());

        // Filtrar el mismo profesional pero por empresa B → debe devolver vacío
        List<ProfessionalSchedule> schedulesConFiltroEmpresaB = scheduleRepository
                .findByProfessionalAndCompanyAndIsActive(profesionalA, companyB, true);

        assertThat(schedulesConFiltroEmpresaB).isEmpty();
    }

    // =========================================================
    // CASO 4: Multi-tenant — dos profesionales en empresas distintas aislados
    // =========================================================

    @Test
    @DisplayName("Multi-tenant: profesionales de diferentes empresas tienen schedules aislados")
    void multiTenant_twoProfessionals_schedulesPerfectlyIsolated() {
        scheduleRepository.save(ProfessionalSchedule.builder()
                .professional(profesionalA)
                .company(companyA)
                .weekday(Weekday.THURSDAY)
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(18, 0))
                .isActive(true)
                .source(ScheduleSource.MANUAL)
                .build());

        scheduleRepository.save(ProfessionalSchedule.builder()
                .professional(profesionalB)
                .company(companyB)
                .weekday(Weekday.THURSDAY)
                .startTime(LocalTime.of(8, 0))
                .endTime(LocalTime.of(14, 0))
                .isActive(true)
                .source(ScheduleSource.MANUAL)
                .build());

        List<ProfessionalSchedule> schedEmpresaA = scheduleRepository
                .findByProfessionalAndCompanyAndIsActive(profesionalA, companyA, true);
        List<ProfessionalSchedule> schedEmpresaB = scheduleRepository
                .findByProfessionalAndCompanyAndIsActive(profesionalB, companyB, true);

        // Empresa A tiene exactamente 1 schedule, de empresa A
        assertThat(schedEmpresaA).hasSize(1);
        assertThat(schedEmpresaA.get(0).getCompany().getId()).isEqualTo(companyA.getId());

        // Empresa B tiene exactamente 1 schedule, de empresa B
        assertThat(schedEmpresaB).hasSize(1);
        assertThat(schedEmpresaB.get(0).getCompany().getId()).isEqualTo(companyB.getId());

        // Los IDs de empresa son distintos — confirma aislamiento
        assertThat(schedEmpresaA.get(0).getCompany().getId())
                .isNotEqualTo(schedEmpresaB.get(0).getCompany().getId());
    }

    // =========================================================
    // CASO 5: Ausencia activa del profesional registrada para el día
    // =========================================================

    @Test
    @DisplayName("Ausencia APPROVED del profesional: hasApprovedAbsenceOn devuelve true para el día de ausencia")
    void professionalAbsence_hasApprovedAbsenceOn_returnsTrueForAbsenceDay() {
        LocalDate diaAusencia = LocalDate.now().plusDays(5);

        absenceRepository.save(ProfessionalAbsence.builder()
                .professional(profesionalA)
                .startDate(diaAusencia)
                .endDate(diaAusencia)
                .reason("Enfermedad")
                .status(com.vinda.vinda.model.enums.AbsenceStatus.APPROVED)
                .build());

        boolean estaAusente = absenceRepository.hasApprovedAbsenceOn(profesionalA, diaAusencia);
        boolean noEstaAusenteOtroDia = absenceRepository.hasApprovedAbsenceOn(
                profesionalA, diaAusencia.plusDays(1));

        assertThat(estaAusente).isTrue();
        assertThat(noEstaAusenteOtroDia).isFalse();
    }

    // =========================================================
    // CASO 6: Ausencia cancelada NO bloquea el día
    // =========================================================

    @Test
    @DisplayName("Ausencia CANCELLED no bloquea el día del profesional")
    void cancelledAbsence_doesNotBlock_theDay() {
        LocalDate dia = LocalDate.now().plusDays(3);

        absenceRepository.save(ProfessionalAbsence.builder()
                .professional(profesionalA)
                .startDate(dia)
                .endDate(dia)
                .reason("Ya no aplica")
                .status(com.vinda.vinda.model.enums.AbsenceStatus.CANCELLED)
                .build());

        boolean estaAusente = absenceRepository.hasApprovedAbsenceOn(profesionalA, dia);

        assertThat(estaAusente).isFalse();
    }

    // =========================================================
    // CASO 7: Profesional sin horario → lista vacía, sin crash
    // =========================================================

    @Test
    @DisplayName("Profesional recién creado sin horarios devuelve lista vacía")
    void professionalWithNoSchedules_returnsEmptyList_noException() {
        List<ProfessionalSchedule> schedules = scheduleRepository
                .findByProfessionalAndIsActive(profesionalA, true);

        assertThat(schedules).isNotNull();
        assertThat(schedules).isEmpty();
    }
}
