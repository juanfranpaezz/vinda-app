package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.owner.AgendaAppointmentItemDTO;
import com.vinda.vinda.model.dto.owner.OwnerDayAgendaDTO;
import com.vinda.vinda.model.dto.owner.ProfessionalDayGroupDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.OwnerDayAgendaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OwnerDayAgendaServiceImpl implements OwnerDayAgendaService {

    private final AppointmentRepository appointmentRepository;
    private final CompanyRepository companyRepository;

    @Override
    @Transactional(readOnly = true)
    public OwnerDayAgendaDTO getAgenda(Long companyId, LocalDate date) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        List<Appointment> appointments = appointmentRepository.findBookedByCompanyAndDate(company, date);

        // Group by professional; null key = orphaned (no professional assigned)
        // Use LinkedHashMap to preserve insertion order (already sorted by startTime from query)
        Map<Long, ProfessionalDayGroupDTO> grouped = new LinkedHashMap<>();

        for (Appointment apt : appointments) {
            ProfessionalProfile prof = apt.getProfessional();
            Long profId = prof != null ? prof.getId() : null;

            grouped.computeIfAbsent(profId, id -> {
                String name = resolvedProfessionalName(prof);
                return ProfessionalDayGroupDTO.builder()
                        .professionalId(id)
                        .professionalName(name)
                        .appointmentsCount(0)
                        .appointments(new ArrayList<>())
                        .build();
            });

            ProfessionalDayGroupDTO group = grouped.get(profId);
            group.getAppointments().add(mapToItem(apt));
            group.setAppointmentsCount(group.getAppointmentsCount() + 1);
        }

        return OwnerDayAgendaDTO.builder()
                .date(date)
                .totalAppointments(appointments.size())
                .groups(new ArrayList<>(grouped.values()))
                .build();
    }

    // ==================== private helpers ====================

    private String resolvedProfessionalName(ProfessionalProfile prof) {
        if (prof == null) return null;
        if (prof.getUserAccount() != null && prof.getUserAccount().getFullName() != null) {
            return prof.getUserAccount().getFullName();
        }
        return "Profesional #" + prof.getId();
    }

    private AgendaAppointmentItemDTO mapToItem(Appointment apt) {
        String tipo = (apt.getFixedClassEnrollmentId() != null) ? "CLASE_FIJA" : "TURNO";

        return AgendaAppointmentItemDTO.builder()
                .appointmentId(apt.getId())
                .startTime(apt.getStartTime())
                .endTime(apt.getEndTime())
                .clientName(resolveClientName(apt))
                .serviceName(apt.getService() != null ? apt.getService().getName() : null)
                .roomName(apt.getRoom() != null ? apt.getRoom().getName() : null)
                .branchName(apt.getRoom() != null && apt.getRoom().getBranch() != null
                        ? apt.getRoom().getBranch().getName() : null)
                .status(apt.getStatus())
                .tipo(tipo)
                .needsReassignment(apt.getNeedsReassignment())
                .clientPhone(resolveClientPhone(apt))
                .isPaid(apt.getIsPaid())
                .build();
    }

    private String resolveClientPhone(Appointment apt) {
        if (apt.getClient() != null && apt.getClient().getPhone() != null
                && !apt.getClient().getPhone().isBlank()) {
            return apt.getClient().getPhone();
        }
        if (apt.getBookedForFamilyMember() != null
                && apt.getBookedForFamilyMember().getPhone() != null
                && !apt.getBookedForFamilyMember().getPhone().isBlank()) {
            return apt.getBookedForFamilyMember().getPhone();
        }
        // N-39: WalkInClient fallback via AppointmentClient participants
        if (apt.getAppointmentClients() != null) {
            for (com.vinda.vinda.model.entity.AppointmentClient ac : apt.getAppointmentClients()) {
                String phone = ac.getParticipantPhone();
                if (phone != null && !phone.isBlank()) {
                    return phone;
                }
            }
        }
        return null;
    }

    private String resolveClientName(Appointment apt) {
        // Prefer denormalized field for performance
        if (apt.getClientName() != null) return apt.getClientName();
        if (apt.getClient() != null) return apt.getClient().getFullName();
        return null;
    }
}
