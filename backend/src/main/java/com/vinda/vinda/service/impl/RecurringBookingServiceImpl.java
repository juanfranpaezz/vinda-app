package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.AppointmentOverlapException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingCreateRequestDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingPreviewDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.RecurringBooking;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.RecurringBookingFrequency;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.RecurringBookingRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.service.RecurringBookingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Implementación V1.0 (GAP #9 — Laura terapia recurrente).
 *
 * <p>Reusa {@link AppointmentService#findAvailableAppointmentBySlot} y
 * {@link AppointmentService#createDynamicAppointment} para crear cada ocurrencia,
 * delegando toda la lógica de capacity/strikes/billing al flujo existente. El servicio
 * solo orquesta N invocaciones dentro de la misma transacción.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecurringBookingServiceImpl implements RecurringBookingService {

    private final RecurringBookingRepository recurringBookingRepository;
    private final AppointmentService appointmentService;
    private final AppointmentRepository appointmentRepository;
    private final ServiceRepository serviceRepository;
    private final BranchRepository branchRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final RoomRepository roomRepository;
    private final DynamicSlotsService dynamicSlotsService;

    @Override
    @Transactional(readOnly = true)
    public RecurringBookingPreviewDTO preview(RecurringBookingCreateRequestDTO request,
                                              ClientProfile client) {
        // Caps duros validados ya por @Min/@Max — re-validamos defense in depth por si el
        // endpoint se invoca desde un caller que evade Bean Validation.
        validateRequest(request);

        Service service = loadService(request.getServiceId());
        Branch branch = loadBranch(request.getBranchId());
        ProfessionalProfile professional = loadProfessional(request.getProfessionalId());

        List<LocalDate> dates = computeOccurrenceDates(
                request.getFirstDate(), request.getFrequency(), request.getOccurrences());

        List<RecurringBookingPreviewDTO.OccurrencePreview> previews = new ArrayList<>(dates.size());
        int availableCount = 0;
        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            String unavailableReason = checkSlotAvailability(
                    service, branch, professional, date, request.getStartTime());
            boolean available = unavailableReason == null;
            if (available) {
                availableCount++;
            }
            previews.add(RecurringBookingPreviewDTO.OccurrencePreview.builder()
                    .occurrenceNumber(i + 1)
                    .date(date)
                    .time(request.getStartTime())
                    .available(available)
                    .unavailableReason(unavailableReason)
                    .build());
        }

        return RecurringBookingPreviewDTO.builder()
                .occurrences(previews)
                .allAvailable(availableCount == previews.size())
                .availableCount(availableCount)
                .totalCount(previews.size())
                .build();
    }

    @Override
    @Transactional
    public RecurringBookingResponseDTO create(RecurringBookingCreateRequestDTO request,
                                              ClientProfile client) {
        validateRequest(request);

        Service service = loadService(request.getServiceId());
        Branch branch = loadBranch(request.getBranchId());
        ProfessionalProfile professional = loadProfessional(request.getProfessionalId());

        // R-04 multi-tenant: la serie pertenece a la company del service. El client
        // puede no tener company (consumidor universal); la company se infiere del
        // service y se valida que el branch pertenezca a la misma para evitar
        // cross-tenant pollution.
        com.vinda.vinda.model.entity.Company company = service.getCompany();
        if (company == null) {
            throw new IllegalStateException("El servicio no tiene empresa asociada");
        }
        if (branch.getCompany() == null || !branch.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("El servicio y la sucursal no pertenecen a la misma empresa");
        }

        List<LocalDate> dates = computeOccurrenceDates(
                request.getFirstDate(), request.getFrequency(), request.getOccurrences());

        // Persistir la serie primero para tener ID y referenciar desde cada appointment.
        // Si alguna ocurrencia falla más adelante, Spring hace rollback de la TX completa
        // y borra esta inserción — no quedan series huérfanas.
        RecurringBooking series = RecurringBooking.builder()
                .company(company)
                .client(client)
                .professional(professional)
                .branch(branch)
                .service(service)
                .firstAppointmentDate(request.getFirstDate())
                .startTime(request.getStartTime())
                .frequency(request.getFrequency())
                .occurrences(request.getOccurrences())
                .isActive(true)
                .build();
        series = recurringBookingRepository.save(series);
        log.info("[RECURRING] Created series id={} for client {} ({} occurrences, {} frequency)",
                series.getId(), client.getId(), request.getOccurrences(), request.getFrequency());

        // Determinar modo dinámico o clásico — la decisión se toma 1 sola vez para toda la serie.
        // Si la primera ocurrencia es dinámica, todas lo son (mismo profesional + service).
        boolean useDynamic = dynamicSlotsService.isDynamicSlotsEnabled(
                professional.getId(), company.getId());
        int bufferMinutes = useDynamic
                ? dynamicSlotsService.getBufferMinutes(professional.getId(), company.getId())
                : 0;

        List<Long> appointmentIds = new ArrayList<>(dates.size());
        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            Long appointmentId;
            try {
                if (useDynamic) {
                    appointmentId = createDynamicOccurrence(
                            professional, client, service, branch, date,
                            request.getStartTime(), bufferMinutes, series);
                } else {
                    appointmentId = createClassicOccurrence(
                            professional, client, service, branch, date,
                            request.getStartTime(), series);
                }
            } catch (RuntimeException ex) {
                // Cualquier fallo durante la iteración: dejamos que la TX haga rollback.
                // Re-lanzamos con mensaje contextual sobre qué ocurrencia falló.
                log.warn("[RECURRING] Failed to create occurrence {} of {} (date {}): {}",
                        i + 1, dates.size(), date, ex.getMessage());
                throw new IllegalStateException(
                        "No se pudo crear la sesión " + (i + 1) + " de " + dates.size()
                        + " (" + date + " " + request.getStartTime() + "): " + ex.getMessage(), ex);
            }
            appointmentIds.add(appointmentId);
        }

        log.info("[RECURRING] All {} occurrences created for series {}",
                appointmentIds.size(), series.getId());

        return buildResponse(series, appointmentIds);
    }

    @Override
    @Transactional
    public void cancelSeries(Long recurringBookingId, ClientProfile client, String reason) {
        RecurringBooking series = recurringBookingRepository.findById(recurringBookingId)
                .orElseThrow(() -> new EntityNotFoundException("RecurringBooking", recurringBookingId));

        if (!series.getClient().getId().equals(client.getId())) {
            // Multi-tenant + ownership: solo el dueño de la serie puede cancelarla via este endpoint.
            // Owner/admin tendrá endpoint separado en V1.1 si se requiere.
            throw new IllegalStateException("No tenés permiso para cancelar esta serie");
        }

        // Cancelar solo appointments FUTUROS (status no final + fecha >= hoy).
        // Los pasados (COMPLETED, NO_SHOW, CANCELLED previo) quedan intactos.
        // Cargamos explícito via query para evitar depender del lazy-loading del @OneToMany
        // (que también funcionaría dentro de @Transactional pero menos eficiente).
        LocalDateTime now = LocalDateTime.now();
        List<Appointment> appointments = appointmentRepository.findByRecurringBookingId(series.getId());
        int cancelledCount = 0;
        for (Appointment apt : appointments) {
            LocalDateTime aptStart = apt.getStartAt();
            if (aptStart == null || aptStart.isBefore(now)) {
                // Pasado o sin fecha — no tocar (audit trail).
                continue;
            }
            if (apt.getStatus() != null && apt.getStatus().isFinalState()) {
                // Ya está CANCELLED / COMPLETED / NO_SHOW — no re-cancelar.
                continue;
            }
            try {
                // Reusamos cancelAppointment del service principal para que se disparen
                // los eventos AFTER_COMMIT (email cancelación, reverse strike, etc.).
                appointmentService.cancelAppointment(
                        apt.getId(),
                        "Serie cancelada: " + (reason != null ? reason : "sin motivo"),
                        AppointmentActor.CLIENT);
                cancelledCount++;
            } catch (RuntimeException ex) {
                log.warn("[RECURRING] Failed to cancel appointment {} in series {}: {}",
                        apt.getId(), series.getId(), ex.getMessage());
                // No bloquear la cancelación de la serie por una falla en un appointment;
                // log + continuar. El cliente verá la serie cancelada y los individuales
                // que no se pudieron cancelar quedan visibles en su agenda.
            }
        }

        series.markCancelled(reason);
        recurringBookingRepository.save(series);
        log.info("[RECURRING] Series {} cancelled, {} future appointments cancelled",
                series.getId(), cancelledCount);
    }

    // ==================== HELPERS ====================

    /**
     * Defense in depth — re-valida lo que @Min/@Max ya valida en el DTO. Si el caller
     * evade Bean Validation, atrapamos acá.
     */
    private void validateRequest(RecurringBookingCreateRequestDTO request) {
        if (request.getOccurrences() == null
                || request.getOccurrences() < 2
                || request.getOccurrences() > 12) {
            throw new IllegalArgumentException("Las ocurrencias deben estar entre 2 y 12");
        }
        if (request.getFrequency() == null) {
            throw new IllegalArgumentException("Frecuencia requerida");
        }
        if (request.getFirstDate() == null
                || request.getFirstDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La primera fecha debe ser hoy o futura");
        }
    }

    /**
     * Calcula las N fechas de la serie iterando desde firstDate + i × daysBetween.
     * NO ajusta por feriados ni saltos — si una fecha cae feriado, la lógica de
     * checkSlotAvailability lo reportará y el cliente decide qué hacer.
     */
    private List<LocalDate> computeOccurrenceDates(LocalDate firstDate,
                                                   RecurringBookingFrequency frequency,
                                                   int occurrences) {
        List<LocalDate> dates = new ArrayList<>(occurrences);
        int daysBetween = frequency.getDaysBetweenOccurrences();
        for (int i = 0; i < occurrences; i++) {
            dates.add(firstDate.plusDays((long) i * daysBetween));
        }
        return dates;
    }

    /**
     * Verifica disponibilidad de un slot SIN crearlo.
     * Retorna null si está disponible, o un mensaje castellano si no.
     */
    private String checkSlotAvailability(Service service, Branch branch,
                                         ProfessionalProfile professional,
                                         LocalDate date, LocalTime time) {
        // Fecha en el pasado
        if (LocalDateTime.of(date, time).isBefore(LocalDateTime.now())) {
            return "Fecha en el pasado";
        }

        // Para modo dinámico: NO existe appointment pre-generado, hay que validar contra
        // calendario del profesional + overlap. Para no duplicar lógica del validator,
        // usamos findAvailableAppointmentBySlot que ya hace esa lógica para modo clásico;
        // para dinámico chequeamos overlap manualmente con appointments existentes.
        boolean useDynamic = service.getCompany() != null && dynamicSlotsService
                .isDynamicSlotsEnabled(professional.getId(), service.getCompany().getId());

        if (useDynamic) {
            // Check rápido: hay algún appointment del profesional que se superponga?
            // findByProfessionalAndDate (no-lock) porque preview corre en @Transactional(readOnly=true)
            // y PESSIMISTIC_WRITE no aplica en readOnly. El create() valida de vuelta con lock al
            // momento real del booking (vía createDynamicAppointment).
            LocalDateTime startAt = LocalDateTime.of(date, time);
            LocalDateTime endAt = startAt.plusMinutes(service.getDurationMinutes());
            List<Appointment> existing = appointmentRepository
                    .findByProfessionalAndDate(professional, date);
            for (Appointment apt : existing) {
                if (apt.getStatus() != null && apt.getStatus().isFinalState()) {
                    continue;
                }
                LocalDateTime existingStart = apt.getStartAt();
                LocalDateTime existingEnd = apt.getEndAt();
                if (existingStart == null || existingEnd == null) continue;
                // Overlap clásico: A.start < B.end && B.start < A.end
                if (startAt.isBefore(existingEnd) && existingStart.isBefore(endAt)) {
                    return "Slot ocupado por otro turno";
                }
            }
            return null;
        }

        // Modo clásico: buscar appointment pre-generado disponible
        Appointment existing = appointmentService.findAvailableAppointmentBySlot(
                service.getId(), branch.getId(), professional.getId(), date, time);
        if (existing == null) {
            return "No hay slot disponible en ese horario";
        }
        return null;
    }

    /**
     * Crea una ocurrencia en modo dinámico. Reusa AppointmentService.createDynamicAppointment
     * y luego setea la FK a la serie + persiste.
     */
    private Long createDynamicOccurrence(ProfessionalProfile professional,
                                          ClientProfile client,
                                          Service service,
                                          Branch branch,
                                          LocalDate date,
                                          LocalTime time,
                                          int bufferMinutes,
                                          RecurringBooking series) {
        // Sala: buscar una sala activa de la sucursal (la primera disponible — V1.0 no
        // resuelve doble booking room-level, ver análisis edge #5 deferido a V1.1).
        Room room = roomRepository.findByBranch(branch).stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsActive()))
                .findFirst()
                .orElse(null);

        AppointmentResponseDTO response;
        try {
            response = appointmentService.createDynamicAppointment(
                    professional, client, service, branch, room,
                    date, time, bufferMinutes, AppointmentActor.CLIENT);
        } catch (AppointmentOverlapException ex) {
            // Mensaje en castellano apto para mostrar al cliente
            throw new IllegalStateException("Horario ocupado: " + ex.getMessage(), ex);
        }

        // Setear FK a la serie en el appointment recién creado y guardar.
        Appointment apt = appointmentRepository.findById(response.getId())
                .orElseThrow(() -> new EntityNotFoundException("Appointment", response.getId()));
        apt.setRecurringBooking(series);
        appointmentRepository.save(apt);
        return apt.getId();
    }

    /**
     * Crea una ocurrencia en modo clásico (slot pre-generado).
     * Llama joinAppointment del service principal sobre el appointment encontrado.
     */
    private Long createClassicOccurrence(ProfessionalProfile professional,
                                          ClientProfile client,
                                          Service service,
                                          Branch branch,
                                          LocalDate date,
                                          LocalTime time,
                                          RecurringBooking series) {
        Appointment existing = appointmentService.findAvailableAppointmentBySlot(
                service.getId(), branch.getId(), professional.getId(), date, time);
        if (existing == null) {
            throw new IllegalStateException("No hay turno disponible para " + date + " " + time);
        }
        AppointmentResponseDTO response = appointmentService.joinAppointment(existing.getId(), client);

        // Set FK a la serie. existing.getId() == response.getId() pero re-fetch por seguridad.
        Appointment apt = appointmentRepository.findById(response.getId())
                .orElseThrow(() -> new EntityNotFoundException("Appointment", response.getId()));
        apt.setRecurringBooking(series);
        appointmentRepository.save(apt);
        return apt.getId();
    }

    private Service loadService(Long id) {
        return serviceRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Service", id));
    }

    private Branch loadBranch(Long id) {
        return branchRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Branch", id));
    }

    private ProfessionalProfile loadProfessional(Long id) {
        return professionalProfileRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", id));
    }

    private RecurringBookingResponseDTO buildResponse(RecurringBooking series,
                                                       List<Long> appointmentIds) {
        return RecurringBookingResponseDTO.builder()
                .id(series.getId())
                .companyId(series.getCompany().getId())
                .clientId(series.getClient().getId())
                .professionalId(series.getProfessional().getId())
                .professionalName(series.getProfessional().getFullName())
                .branchId(series.getBranch().getId())
                .branchName(series.getBranch().getName())
                .serviceId(series.getService().getId())
                .serviceName(series.getService().getName())
                .firstAppointmentDate(series.getFirstAppointmentDate())
                .startTime(series.getStartTime())
                .frequency(series.getFrequency())
                .occurrences(series.getOccurrences())
                .appointmentIds(appointmentIds)
                .build();
    }
}
