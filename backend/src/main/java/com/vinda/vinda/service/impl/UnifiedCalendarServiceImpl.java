package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.calendar.CompanyCalendarViewDTO;
import com.vinda.vinda.model.dto.calendar.UnifiedCalendarEventDTO;
import com.vinda.vinda.model.entity.Appointment;
// ❌ ELIMINADO: AppointmentParticipant (deprecado)
// ❌ ELIMINADO: AppointmentParticipantRole (deprecado)
// ❌ ELIMINADO: AppointmentParticipantRepository (deprecado)
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.UnifiedCalendarService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Implementación del servicio para gestionar calendarios unificados.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de calendarios.
 * Aplica Strategy Pattern - diferentes estrategias para diferentes tipos de calendario.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnifiedCalendarServiceImpl implements UnifiedCalendarService {

    // ❌ ELIMINADO: appointmentParticipantRepository (deprecado)
    private final AppointmentRepository appointmentRepository;
    private final ClientProfileService clientProfileService;

    @Override
    @Transactional(readOnly = true)
    public List<UnifiedCalendarEventDTO> getProfessionalUnifiedCalendar(
            ProfessionalProfile professional,
            LocalDate startDate,
            LocalDate endDate) {
        log.debug("Getting unified calendar for professional id: {} from {} to {}",
                professional.getId(), startDate, endDate);

        LocalDateTime startDateTime = startDate.atStartOfDay();
        LocalDateTime endDateTime = endDate.atTime(LocalTime.MAX);

        List<UnifiedCalendarEventDTO> events = new ArrayList<>();

        // 1. Obtener turnos donde el profesional actúa como PROFESSIONAL
        // ✅ V12+: Query directa usando professional_id FK
        List<Appointment> appointments = appointmentRepository
                .findByProfessionalAndDateBetween(
                        professional, 
                        startDate, 
                        endDate);

        for (Appointment appointment : appointments) {
            // ✅ V12+: Obtener cliente directo desde FK
            List<String> clientNames = new ArrayList<>();
            if (appointment.getClient() != null) {
                clientNames.add(appointment.getClient().getFullName());
            } else if (appointment.getClientName() != null) {
                clientNames.add(appointment.getClientName());
            }

            UnifiedCalendarEventDTO event = UnifiedCalendarEventDTO.builder()
                    .appointmentId(appointment.getId())
                    .startAt(appointment.getStartAt())
                    .endAt(appointment.getEndAt())
                    .title("Consulta con " + String.join(", ", clientNames))
                    .eventType("PROFESSIONAL")
                    .companyId(appointment.getCompany() != null ? appointment.getCompany().getId() : null)
                    .companyName(appointment.getCompany() != null ? appointment.getCompany().getName() : null)
                    .branchId(appointment.getBranch() != null ? appointment.getBranch().getId() : null)
                    .branchName(appointment.getBranch() != null ? appointment.getBranch().getName() : null)
                    .roomId(appointment.getRoom() != null ? appointment.getRoom().getId() : null)
                    .roomName(appointment.getRoom() != null ? appointment.getRoom().getName() : null)
                    .participantNames(clientNames)
                    .status(appointment.getStatus())
                    .modality(appointment.getModality().name())
                    .build();

            events.add(event);
        }

        // 2. Obtener turnos donde el profesional actúa como CLIENT
        // ✅ V12+: Todos los usuarios tienen ClientProfile, buscar por client_id FK
        try {
            // Obtener ClientProfile del profesional para buscar turnos como cliente
            ClientProfile clientProfile = clientProfileService.findByUserAccount(professional.getUserAccount());
            
            // ✅ V12+: Buscar appointments directo con client_id FK
            List<Appointment> clientAppointments = appointmentRepository
                    .findByClientAndDateBetween(clientProfile, startDate, endDate);
            
            // ✅ FILTRO ADICIONAL EN MEMORIA: Asegurar que solo consideramos appointments de salas activas
            clientAppointments = clientAppointments.stream()
                .filter(apt -> apt.getRoom() != null && Boolean.TRUE.equals(apt.getRoom().getIsActive()))
                .collect(Collectors.toList());
            
            // Convertir a eventos de calendario
            for (Appointment appointment : clientAppointments) {
                // ✅ V12+: Obtener profesional directo desde FK
                String professionalName = appointment.getProfessional() != null 
                        ? appointment.getProfessional().getFullName()
                        : "Profesional";
                
                events.add(UnifiedCalendarEventDTO.builder()
                    .appointmentId(appointment.getId())
                    .title("Turno con " + professionalName)
                    .startAt(appointment.getStartAt())
                    .endAt(appointment.getEndAt())
                    .eventType("CLIENT")
                    .status(appointment.getStatus())
                    .modality(appointment.getModality() != null ? appointment.getModality().name() : "IN_PERSON")
                    .participantNames(List.of(professionalName))
                    .companyId(appointment.getCompany() != null ? appointment.getCompany().getId() : null)
                    .companyName(appointment.getCompany() != null ? appointment.getCompany().getName() : null)
                    .branchId(appointment.getBranch() != null ? appointment.getBranch().getId() : null)
                    .branchName(appointment.getBranch() != null ? appointment.getBranch().getName() : null)
                    .build());
            }
            
            log.debug("Found {} appointments as client for professional id: {}", 
                clientAppointments.size(), professional.getId());
        } catch (com.vinda.vinda.exception.EntityNotFoundException e) {
            // El profesional no tiene ClientProfile (caso raro), no hay turnos como cliente
            log.debug("Professional id: {} does not have a ClientProfile", professional.getId());
        }

        log.info("Found {} events in unified calendar for professional id: {}",
                events.size(), professional.getId());

        return events;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyCalendarViewDTO> getOwnerCompanyCalendar(
            Company company,
            LocalDate startDate,
            LocalDate endDate) {
        log.debug("Getting company calendar for company id: {} from {} to {}",
                company.getId(), startDate, endDate);

        // Obtener todos los turnos de la empresa en el rango de fechas
        List<Appointment> appointments = appointmentRepository.findByCompanyAndStartAtBetween(
                company, startDate, endDate);

        List<CompanyCalendarViewDTO> events = new ArrayList<>();

        for (Appointment appointment : appointments) {
            // ✅ V12+: Obtener participantes directo desde FKs
            List<String> professionalNames = new ArrayList<>();
            if (appointment.getProfessional() != null) {
                professionalNames.add(appointment.getProfessional().getFullName());
            }

            List<String> clientNames = new ArrayList<>();
            if (appointment.getClient() != null) {
                clientNames.add(appointment.getClient().getFullName());
            } else if (appointment.getClientName() != null) {
                clientNames.add(appointment.getClientName());
            }

            CompanyCalendarViewDTO event = CompanyCalendarViewDTO.builder()
                    .appointmentId(appointment.getId())
                    .startAt(appointment.getStartAt())
                    .endAt(appointment.getEndAt())
                    .professionalNames(professionalNames)
                    .clientNames(clientNames)
                    .branchId(appointment.getBranch() != null ? appointment.getBranch().getId() : null)
                    .branchName(appointment.getBranch() != null ? appointment.getBranch().getName() : null)
                    .roomId(appointment.getRoom() != null ? appointment.getRoom().getId() : null)
                    .roomName(appointment.getRoom() != null ? appointment.getRoom().getName() : null)
                    .status(appointment.getStatus())
                    .modality(appointment.getModality().name())
                    .build();

            events.add(event);
        }

        log.info("Found {} events in company calendar for company id: {}",
                events.size(), company.getId());

        return events;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyCalendarViewDTO> getSupervisorCompanyCalendar(
            Company company,
            LocalDate startDate,
            LocalDate endDate) {
        log.debug("Getting supervisor company calendar for company id: {} from {} to {}",
                company.getId(), startDate, endDate);

        // Por ahora, la vista de supervisor es igual a la de dueño
        // En el futuro, se pueden agregar filtros o restricciones adicionales
        return getOwnerCompanyCalendar(company, startDate, endDate);
    }
}

