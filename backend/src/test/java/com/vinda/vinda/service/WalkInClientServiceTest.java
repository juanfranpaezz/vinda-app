package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.walkin.WalkInClientCreateDTO;
import com.vinda.vinda.model.dto.walkin.WalkInClientResponseDTO;
import com.vinda.vinda.model.dto.walkin.WalkInBookingRequestDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.WalkInMatchStatus;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.impl.WalkInClientServiceImpl;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("WalkInClientService")
class WalkInClientServiceTest {

    @Mock private WalkInClientRepository walkInClientRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private AppointmentClientRepository appointmentClientRepository;
    @Mock private AppointmentMapper appointmentMapper;
    @Mock private CompanyRepository companyRepository;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ClientProfileRepository clientProfileRepository;

    @InjectMocks
    private WalkInClientServiceImpl walkInClientService;

    private Company company;
    private UserAccount createdBy;
    private WalkInClient walkIn;

    @BeforeEach
    void setUp() {
        company = Company.builder().id(1L).name("Test Co").build();
        createdBy = new UserAccount();
        createdBy.setId(10L);
        createdBy.setFullName("Owner");
        createdBy.setEmail("owner@test.com");

        walkIn = WalkInClient.builder()
                .id(100L)
                .company(company)
                .fullName("Juan WalkIn")
                .phone("+5491112345678")
                .email("juan@test.com")
                .createdBy(createdBy)
                .matchStatus(WalkInMatchStatus.UNRESOLVED)
                .build();
    }

    @Nested
    @DisplayName("create")
    class Create {
        @Test
        void createsWalkInClient() {
            WalkInClientCreateDTO dto = WalkInClientCreateDTO.builder()
                    .fullName("Maria Presencial")
                    .phone("111")
                    .email("maria@test.com")
                    .build();

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(userAccountRepository.findById(10L)).thenReturn(Optional.of(createdBy));
            when(walkInClientRepository.save(any(WalkInClient.class))).thenAnswer(inv -> {
                WalkInClient w = inv.getArgument(0);
                w.setId(101L);
                return w;
            });

            WalkInClientResponseDTO result = walkInClientService.create(dto, 1L, 10L);

            assertNotNull(result);
            assertEquals(101L, result.getId());
            assertEquals("Maria Presencial", result.getFullName());
            assertEquals("maria@test.com", result.getEmail());
        }

        @Test
        void throwsWhenCompanyNotFound() {
            when(companyRepository.findById(999L)).thenReturn(Optional.empty());

            assertThrows(EntityNotFoundException.class, () ->
                    walkInClientService.create(
                            WalkInClientCreateDTO.builder().fullName("X").build(), 999L, 10L));
        }
    }

    @Nested
    @DisplayName("getById")
    class GetById {
        @Test
        void returnsWalkInWhenFound() {
            when(walkInClientRepository.findByIdAndCompanyId(100L, 1L)).thenReturn(Optional.of(walkIn));

            WalkInClientResponseDTO result = walkInClientService.getById(100L, 1L);

            assertNotNull(result);
            assertEquals(100L, result.getId());
            assertEquals("Juan WalkIn", result.getFullName());
        }

        @Test
        void throwsWhenNotFound() {
            when(walkInClientRepository.findByIdAndCompanyId(999L, 1L)).thenReturn(Optional.empty());

            assertThrows(EntityNotFoundException.class, () -> walkInClientService.getById(999L, 1L));
        }
    }

    @Nested
    @DisplayName("search and listAll")
    class SearchAndList {
        @Test
        void searchReturnsFilteredList() {
            when(walkInClientRepository.searchByCompany(1L, "juan")).thenReturn(List.of(walkIn));

            List<WalkInClientResponseDTO> result = walkInClientService.search(1L, "juan");

            assertNotNull(result);
            assertEquals(1, result.size());
            assertEquals("Juan WalkIn", result.get(0).getFullName());
        }

        @Test
        void listAllReturnsNonLinked() {
            when(walkInClientRepository.findByCompanyIdOrderByFullNameAsc(1L)).thenReturn(List.of(walkIn));

            List<WalkInClientResponseDTO> result = walkInClientService.listAll(1L);

            assertNotNull(result);
            assertEquals(1, result.size());
        }
    }

    @Nested
    @DisplayName("findMatchesForRegistration")
    class FindMatches {
        @Test
        void returnsUnresolvedByEmail() {
            when(walkInClientRepository.findUnresolvedByEmail("juan@test.com")).thenReturn(List.of(walkIn));

            List<WalkInClientResponseDTO> result = walkInClientService.findMatchesForRegistration("juan@test.com", null);

            assertNotNull(result);
            assertEquals(1, result.size());
            assertEquals("Juan WalkIn", result.get(0).getFullName());
        }

        @Test
        void returnsEmptyWhenNoMatch() {
            when(walkInClientRepository.findUnresolvedByEmail("other@test.com")).thenReturn(List.of());

            List<WalkInClientResponseDTO> result = walkInClientService.findMatchesForRegistration("other@test.com", null);

            assertNotNull(result);
            assertTrue(result.isEmpty());
        }
    }
}
