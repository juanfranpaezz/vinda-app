package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.professional.BriefingAppointmentDTO;
import com.vinda.vinda.model.dto.professional.TodayBriefingDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientNoteRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.BriefingService;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class BriefingServiceImpl implements BriefingService {

    private final AppointmentRepository appointmentRepository;
    private final ClientNoteRepository clientNoteRepository;
    private final CompanyRepository companyRepository;

    @Override
    @Transactional(readOnly = true)
    public TodayBriefingDTO getTodayBriefing(ProfessionalProfile professional, Long companyId) {
        LocalDate today = TimezoneUtils.nowDateFallback();
        return getBriefingForDate(professional, companyId, today);
    }

    @Override
    @Transactional(readOnly = true)
    public TodayBriefingDTO getBriefingForDate(ProfessionalProfile professional, Long companyId, LocalDate date) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Company", companyId));

        List<Appointment> todayAppointments = appointmentRepository
                .findTodayBookedByProfessionalAndCompanyWithGraph(professional, company, date);

        // N-23: Collect client IDs for batch queries (avoids N+1 in loop)
        Set<Long> clientIds = todayAppointments.stream()
                .filter(a -> a.getClient() != null)
                .map(a -> a.getClient().getId())
                .collect(Collectors.toSet());
        Set<Long> appointmentIds = todayAppointments.stream()
                .map(Appointment::getId)
                .collect(Collectors.toSet());

        Map<Long, Long> visitCountByClient = new HashMap<>();
        Map<Long, LocalDate> lastVisitByClient = new HashMap<>();
        Map<Long, com.vinda.vinda.model.entity.ClientNote> latestNoteByClient = new HashMap<>();

        if (!clientIds.isEmpty()) {
            appointmentRepository.countCompletedPerClientByProfessional(professional, clientIds)
                    .forEach(row -> visitCountByClient.put((Long) row[0], (Long) row[1]));

            appointmentRepository.findLastCompletedDatePerClientByProfessional(professional, clientIds, appointmentIds)
                    .forEach(row -> lastVisitByClient.put((Long) row[0], (LocalDate) row[1]));

            clientNoteRepository.findLatestPerClientByProfessionalAndClientIds(professional, clientIds)
                    .forEach(note -> latestNoteByClient.put(note.getClient().getId(), note));
        }

        LocalTime now = TimezoneUtils.nowTimeFallback();
        List<BriefingAppointmentDTO> upcoming = new ArrayList<>();
        List<BriefingAppointmentDTO> completed = new ArrayList<>();
        BriefingAppointmentDTO next = null;

        for (Appointment apt : todayAppointments) {
            BriefingAppointmentDTO dto = mapToBriefingDTO(apt, professional, date,
                    visitCountByClient, lastVisitByClient, latestNoteByClient);

            if (apt.getStatus() == AppointmentStatus.COMPLETED) {
                completed.add(dto);
            } else {
                if (next == null && date.equals(TimezoneUtils.nowDateFallback())
                        && apt.getStartTime() != null && apt.getStartTime().isAfter(now.minusMinutes(15))) {
                    next = dto;
                } else {
                    upcoming.add(dto);
                }
            }
        }

        return TodayBriefingDTO.builder()
                .date(date)
                .totalAppointments(todayAppointments.size())
                .completedCount(completed.size())
                .nextAppointment(next)
                .upcomingAppointments(upcoming)
                .completedAppointments(completed)
                .build();
    }

    /**
     * N-23: Maps appointment to DTO using pre-fetched batch maps instead of per-appointment queries.
     */
    private BriefingAppointmentDTO mapToBriefingDTO(
            Appointment apt,
            ProfessionalProfile professional,
            LocalDate today,
            Map<Long, Long> visitCountByClient,
            Map<Long, LocalDate> lastVisitByClient,
            Map<Long, com.vinda.vinda.model.entity.ClientNote> latestNoteByClient) {

        BriefingAppointmentDTO.BriefingAppointmentDTOBuilder builder = BriefingAppointmentDTO.builder()
                .appointmentId(apt.getId())
                .date(apt.getDate())
                .startTime(apt.getStartTime())
                .endTime(apt.getEndTime())
                .status(apt.getStatus())
                .serviceId(apt.getService() != null ? apt.getService().getId() : null)
                .serviceName(apt.getService() != null ? apt.getService().getName() : null)
                .roomName(apt.getRoom() != null ? apt.getRoom().getName() : null)
                .branchName(apt.getRoom() != null && apt.getRoom().getBranch() != null
                        ? apt.getRoom().getBranch().getName() : null);

        if (apt.getClient() != null) {
            Long clientId = apt.getClient().getId();
            builder.clientId(clientId)
                   .clientName(apt.getClient().getFullName())
                   .clientPhone(apt.getClient().getPhone())
                   .clientEmail(apt.getClient().getUserAccount() != null
                           ? apt.getClient().getUserAccount().getEmail() : null);

            // N-23: use pre-fetched batch data
            Long visitCount = visitCountByClient.getOrDefault(clientId, 0L);
            builder.visitCount(visitCount.intValue());

            LocalDate lastVisitDate = lastVisitByClient.get(clientId);
            if (lastVisitDate != null) {
                builder.daysSinceLastVisit((int) ChronoUnit.DAYS.between(lastVisitDate, today));
            }

            com.vinda.vinda.model.entity.ClientNote note = latestNoteByClient.get(clientId);
            if (note != null) {
                builder.lastNote(truncateNote(note.getContent(), 120));
                builder.lastNoteId(note.getId());
            }
        }

        return builder.build();
    }

    private String truncateNote(String content, int maxLen) {
        if (content == null || content.length() <= maxLen) return content;
        return content.substring(0, maxLen) + "...";
    }
}
