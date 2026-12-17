package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.client.ClientAgendaEventDTO;
import com.vinda.vinda.model.dto.coordination.FriendCalSlotDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Friendship;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.FriendshipPrivacyLevel;
import com.vinda.vinda.model.enums.FriendshipStatus;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.FriendshipRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.FriendCalendarService;
import com.vinda.vinda.service.PersonalEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class FriendCalendarServiceImpl implements FriendCalendarService {

    private final FriendshipRepository friendshipRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final AppointmentService appointmentService;
    private final PersonalEventService personalEventService;

    @Override
    @Transactional(readOnly = true)
    public List<FriendCalSlotDTO> getFriendCalendar(UserAccount viewer, Long friendshipId, LocalDate start, LocalDate end) {
        if (start == null || end == null || end.isBefore(start)) {
            throw new BadRequestException("Rango de fechas inválido.");
        }
        Friendship f = friendshipRepository.findById(friendshipId)
                .orElseThrow(() -> new EntityNotFoundException("Friendship", friendshipId));
        if (f.getStatus() != FriendshipStatus.ACCEPTED) {
            throw new BadRequestException("La amistad no está activa.");
        }
        if (!f.getUserA().getId().equals(viewer.getId()) && !f.getUserB().getId().equals(viewer.getId())) {
            throw new BadRequestException("No tenés acceso a esta amistad.");
        }
        UserAccount friend = f.getUserA().getId().equals(viewer.getId()) ? f.getUserB() : f.getUserA();
        // Lo que el amigo muestra hacia el viewer: si el amigo es A -> privacyLevelA; si es B -> privacyLevelB
        FriendshipPrivacyLevel privacy = friend.getId().equals(f.getUserA().getId())
                ? f.getPrivacyLevelA()
                : f.getPrivacyLevelB();

        ClientProfile friendProfile = clientProfileRepository.findByUserAccountId(friend.getId()).orElse(null);
        List<FriendCalSlotDTO> out = new ArrayList<>();

        if (friendProfile != null) {
            List<Appointment> apts = appointmentService.getClientAppointmentsByDateRange(
                    friendProfile, start, end, AppointmentStatus.CONFIRMED);
            for (Appointment apt : apts) {
                out.add(mapAppointment(apt.getDate(), apt.getStartTime(), apt.getEndTime(), privacy));
            }
        }

        List<AppointmentResponseDTO> linked = appointmentService.getAppointmentsForLinkedUser(friend, start, end);
        for (AppointmentResponseDTO apt : linked) {
            out.add(mapAppointment(apt.getDate(), apt.getStartTime(), apt.getEndTime(), privacy));
        }

        List<ClientAgendaEventDTO> personal = personalEventService.buildAgendaEvents(friend.getId(), start, end);
        for (ClientAgendaEventDTO e : personal) {
            if (!"CUSTOM_EVENT".equals(e.getType())) {
                continue;
            }
            out.add(mapPersonal(e, privacy));
        }

        return out;
    }

    private FriendCalSlotDTO mapAppointment(LocalDate date, java.time.LocalTime st, java.time.LocalTime et,
                                            FriendshipPrivacyLevel privacy) {
        FriendCalSlotDTO.FriendCalSlotDTOBuilder b = FriendCalSlotDTO.builder()
                .date(date)
                .startTime(st)
                .endTime(et)
                .busy(true);
        if (privacy == FriendshipPrivacyLevel.PRIORITY_ONLY || privacy == FriendshipPrivacyLevel.FULL) {
            b.priority("FIXED");
        }
        return b.build();
    }

    private FriendCalSlotDTO mapPersonal(ClientAgendaEventDTO e, FriendshipPrivacyLevel privacy) {
        FriendCalSlotDTO.FriendCalSlotDTOBuilder b = FriendCalSlotDTO.builder()
                .date(e.getDate())
                .startTime(e.getStartTime())
                .endTime(e.getEndTime())
                .busy(true);
        if (privacy == FriendshipPrivacyLevel.PRIORITY_ONLY || privacy == FriendshipPrivacyLevel.FULL) {
            b.priority(e.getPriority() != null ? e.getPriority() : "FIXED");
        }
        if (privacy == FriendshipPrivacyLevel.FULL) {
            b.title(e.getTitle());
            b.location(e.getLocation());
        }
        return b.build();
    }
}
