package com.vinda.vinda.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.company.PresetFAQDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyFAQRepository;
import com.vinda.vinda.repository.CompanyFAQPresetConfigRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.CreditPackageRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompanyFAQPresetServiceTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private CompanyFAQPresetConfigRepository presetConfigRepository;
    @Mock private CompanyFAQRepository companyFAQRepository;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Mock private CreditPackageRepository creditPackageRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private ScheduleSetRepository scheduleSetRepository;

    private CompanyFAQPresetService service;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new CompanyFAQPresetService(
                companyRepository,
                presetConfigRepository,
                companyFAQRepository,
                strikePolicyRepository,
                creditPackageRepository,
                branchRepository,
                scheduleSetRepository,
                objectMapper);
    }

    @Test
    @DisplayName("CANCELLATION_POLICY: sin strike y minHoursBeforeBooking null → mensaje flexible (PO Fase 1)")
    void cancellationPolicy_nullCompanyMinHours_noStrike_flexibleMessage() {
        Company c = Company.builder()
                .id(99L)
                .minHoursBeforeBooking(null)
                .allowEmergencyBooking(false)
                .allowDuplicateBooking(false)
                .isTemporarilyClosed(false)
                .build();

        when(companyRepository.findById(99L)).thenReturn(Optional.of(c));
        when(presetConfigRepository.findByCompanyId(99L)).thenReturn(Collections.emptyList());
        when(strikePolicyRepository.findByCompanyId(99L)).thenReturn(Optional.empty());
        when(creditPackageRepository.findByCompanyIdAndIsActive(99L, true)).thenReturn(Collections.emptyList());
        when(scheduleSetRepository.findByCompanyIdAndAllowFixedClassTrueAndIsActiveTrue(99L))
                .thenReturn(Collections.emptyList());
        when(branchRepository.countByCompany_IdAndIsActiveTrue(99L)).thenReturn(1L);

        List<PresetFAQDTO> list = service.listPresetsForOwner(99L);
        PresetFAQDTO cancel = list.stream()
                .filter(p -> "CANCELLATION_POLICY".equals(p.getPresetKey()))
                .findFirst()
                .orElseThrow();

        assertThat(cancel.getAnswer()).containsIgnoringCase("cualquier momento");
    }

    @Test
    @DisplayName("CANCELLATION_POLICY: minHoursBeforeBooking > 0 → mensaje con horas")
    void cancellationPolicy_positiveMinHours_showsHours() {
        Company c = Company.builder()
                .id(100L)
                .minHoursBeforeBooking(48)
                .allowEmergencyBooking(false)
                .allowDuplicateBooking(false)
                .isTemporarilyClosed(false)
                .build();

        when(companyRepository.findById(100L)).thenReturn(Optional.of(c));
        when(presetConfigRepository.findByCompanyId(100L)).thenReturn(Collections.emptyList());
        when(strikePolicyRepository.findByCompanyId(100L)).thenReturn(Optional.empty());
        when(creditPackageRepository.findByCompanyIdAndIsActive(anyLong(), eq(true)))
                .thenReturn(Collections.emptyList());
        when(scheduleSetRepository.findByCompanyIdAndAllowFixedClassTrueAndIsActiveTrue(anyLong()))
                .thenReturn(Collections.emptyList());
        when(branchRepository.countByCompany_IdAndIsActiveTrue(anyLong())).thenReturn(1L);

        List<PresetFAQDTO> list = service.listPresetsForOwner(100L);
        PresetFAQDTO cancel = list.stream()
                .filter(p -> "CANCELLATION_POLICY".equals(p.getPresetKey()))
                .findFirst()
                .orElseThrow();

        assertThat(cancel.getAnswer()).contains("48");
        assertThat(cancel.getAnswer()).containsIgnoringCase("anticipación");
    }
}
