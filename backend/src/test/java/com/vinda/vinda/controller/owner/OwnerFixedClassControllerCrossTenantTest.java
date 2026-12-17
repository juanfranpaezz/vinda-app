package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.mapper.FixedClassMapper;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ScheduleSet;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.service.FixedClassEnrollmentService;
import com.vinda.vinda.service.FixedClassWaitlistService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MT-03 cross-tenant regression test.
 * Verifies that getEnrollments returns 403 when owner of company A attempts to
 * list enrollments of a ScheduleSet belonging to company B.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerFixedClassController — MT-03 cross-tenant getEnrollments")
class OwnerFixedClassControllerCrossTenantTest {

    private MockMvc mockMvc;

    @Mock private FixedClassEnrollmentService enrollmentService;
    @Mock private FixedClassWaitlistService waitlistService;
    @Mock private FixedClassMapper fixedClassMapper;
    @Mock private SecurityUtils securityUtils;
    @Mock private ScheduleSetRepository scheduleSetRepository;
    @Mock private AppointmentRepository appointmentRepository;

    @InjectMocks private OwnerFixedClassController controller;

    private Company companyA;
    private Company companyB;
    private UserAccount ownerA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerA = new UserAccount();
        ownerA.setId(1L);
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        companyA = Company.builder().id(10L).owner(ownerA).build();
        companyB = Company.builder().id(20L).build();
    }

    @Test
    @DisplayName("MT-03: owner empresa A solicita inscriptos de clase de empresa B → 403")
    void getEnrollments_crossTenant_returns403() throws Exception {
        // Owner A authenticated → companyA (id=10)
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);

        // scheduleSetId=42 belongs to companyB (id=20) — different from caller's companyA
        ScheduleSet scheduleSetB = ScheduleSet.builder()
                .id(42L)
                .company(companyB)
                .name("Clase empresa B")
                .build();
        when(scheduleSetRepository.findById(eq(42L))).thenReturn(Optional.of(scheduleSetB));

        // R-MT-03: controller must reject before calling enrollmentService
        mockMvc.perform(get("/api/owner/fixed-classes/enrollments/42"))
                .andExpect(status().isForbidden());

        // Verify enrollmentService was never reached — company check happened before
        verify(enrollmentService, never()).getScheduleSetEnrollments(any());
    }

    @Test
    @DisplayName("MT-03: owner empresa A solicita inscriptos de su propia clase → 200")
    void getEnrollments_sameCompany_returns200() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);

        // scheduleSetId=7 belongs to companyA — same as caller
        ScheduleSet scheduleSetA = ScheduleSet.builder()
                .id(7L)
                .company(companyA)
                .name("Clase empresa A")
                .build();
        when(scheduleSetRepository.findById(eq(7L))).thenReturn(Optional.of(scheduleSetA));
        when(enrollmentService.getScheduleSetEnrollments(7L)).thenReturn(java.util.List.of());

        mockMvc.perform(get("/api/owner/fixed-classes/enrollments/7"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("MT-03: scheduleSetId no existe → 404")
    void getEnrollments_scheduleSetNotFound_returns404() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        when(scheduleSetRepository.findById(eq(99L))).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/owner/fixed-classes/enrollments/99"))
                .andExpect(status().isNotFound());

        verify(enrollmentService, never()).getScheduleSetEnrollments(any());
    }
}
