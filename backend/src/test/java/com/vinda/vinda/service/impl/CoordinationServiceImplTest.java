package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.coordination.NewCoordinationSessionDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.PersonalEventService;
import com.vinda.vinda.service.RealTimeNotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class CoordinationServiceImplTest {

    @Mock
    CoordinationSessionRepository sessionRepository;
    @Mock
    CoordinationParticipantRepository participantRepository;
    @Mock
    CoordinationGhostBlockRepository ghostBlockRepository;
    @Mock
    GroupProposalRepository groupProposalRepository;
    @Mock
    CoordinationProposalVoteRepository voteRepository;
    @Mock
    GroupEventRepository groupEventRepository;
    @Mock
    FriendshipRepository friendshipRepository;
    @Mock
    UserAccountRepository userAccountRepository;
    @Mock
    ClientProfileRepository clientProfileRepository;
    @Mock
    PersonalEventRepository personalEventRepository;
    @Mock
    PersonalEventService personalEventService;
    @Mock
    AppointmentService appointmentService;
    @Mock
    RealTimeNotificationService realTimeNotificationService;

    @InjectMocks
    CoordinationServiceImpl service;

    @Test
    void createSession_rejectsEmptyFriends() {
        NewCoordinationSessionDTO dto = new NewCoordinationSessionDTO();
        dto.setFriendUserIds(List.of());
        dto.setDateRangeStart(LocalDate.now());
        dto.setDateRangeEnd(LocalDate.now().plusDays(1));
        UserAccount u = UserAccount.builder()
                .id(1L)
                .email("a@test.com")
                .passwordHash("x")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .build();

        assertThrows(BadRequestException.class, () -> service.createSession(u, dto));
    }
}
