package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.MarkAppointmentPaymentRequestDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditTransaction;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.event.AppointmentCancelledEvent;
import com.vinda.vinda.event.AppointmentCreatedEvent;
import com.vinda.vinda.event.AppointmentRescheduledEvent;
import com.vinda.vinda.repository.AppointmentClientRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.FamilyMemberRepository;
import com.vinda.vinda.service.ClientBlockService;
import com.vinda.vinda.service.EmergencyBookingService;
import com.vinda.vinda.service.EntitlementService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.model.enums.ManualPaymentMethod;
import com.vinda.vinda.model.enums.PaymentMethod;
import com.vinda.vinda.service.adapter.ProfileAdapter;
import com.vinda.vinda.service.command.AppointmentCommand;
import com.vinda.vinda.service.command.AppointmentCommandFactory;
// ❌ ELIMINADO: AppointmentParticipant (deprecado en V12)
// ❌ ELIMINADO: AppointmentParticipantRole (deprecado)
// ❌ ELIMINADO: AppointmentParticipantService (deprecado)
// ❌ ELIMINADO: ParticipantExtractor (deprecado)
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import com.vinda.vinda.service.validator.AppointmentValidator;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import com.vinda.vinda.utils.PageUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.UserAccount;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppointmentServiceImpl implements AppointmentService {

    private final AppointmentRepository appointmentRepository;
    private final AppointmentValidator appointmentValidator;
    private final AppointmentMapper appointmentMapper;
    private final ApplicationEventPublisher eventPublisher;
    // ❌ ELIMINADO: appointmentParticipantService (deprecado)
    // ❌ ELIMINADO: participantExtractor (deprecado)
    // ❌ ELIMINADO: profileAdapter (ya no se usa)
    private final AppointmentCommandFactory commandFactory;
    private final BusinessMetricsService businessMetricsService;
    
    // Nuevas dependencias V1.0
    private final AppointmentClientRepository appointmentClientRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final StrikeService strikeService;
    private final EmergencyBookingService emergencyBookingService;
    private final BranchRepository branchRepository;
    private final ProfessionalAbsenceService professionalAbsenceService;
    private final com.vinda.vinda.service.HolidayService holidayService;
    private final ClientBlockService clientBlockService;
    private final BookingModeValidationService bookingModeValidationService;
    private final CreditServiceImpl creditService;
    private final com.vinda.vinda.service.PlanLimitService planLimitService;
    // Pricing V4 D6.1 (2026-04-28) — gate de capacidad por plan: MAX_TURNOS_POR_MES
    // antes de crear appointment. Sin esto, owner ESENCIAL crea infinitos turnos (revenue leak).
    private final EntitlementService entitlementService;
    // Q5=A (2026-05-27): resuelve la duración efectiva per-rule (slotDurationOverrideMinutes) en el
    // path de slots dinámicos. Sin esto, createDynamicAppointment usaba la duración GLOBAL del servicio
    // ignorando el override que SÍ aplica el lado lectura → mismatch slot-mostrado ≠ turno-creado →
    // sobre-booking (TIEBREAK_OVERRIDE_DURATION_2026-05-27 §5, AUDIT_FLUJOS CRITICAL #1).
    // NO hay ciclo: DynamicSlotsService inyecta AppointmentRepository, no AppointmentService.
    private final com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;

    @Override
    @Transactional
    public AppointmentResponseDTO createAppointment(ProfessionalProfile professional,
                                                   ClientProfile client,
                                                   com.vinda.vinda.model.entity.Service service,
                                                   LocalDateTime startAt,
                                                   LocalDateTime endAt,
                                                   AppointmentStatus status,
                                                   AppointmentModality modality,
                                                   AppointmentActor createdByRole) {
        log.debug("Creating appointment (V1.0) for professional {} and client {} with service {}", 
                  professional != null ? professional.getId() : "null", 
                  client != null ? client.getId() : "null",
                  service != null ? service.getId() : "null");
        
        long startTime = System.currentTimeMillis();
        
        try {
            // Validar que no sea en el pasado (usa fallback timezone; createAppointment no tiene branch)
            if (startAt != null && startAt.isBefore(com.vinda.vinda.utils.TimezoneUtils.nowDateTimeFallback())) {
                throw new IllegalArgumentException("No se pueden crear turnos en el pasado");
            }

            // Validar empresa activa y no cerrada
            if (service != null && service.getCompany() != null) {
                com.vinda.vinda.model.entity.Company company = service.getCompany();
                if (!Boolean.TRUE.equals(company.getIsActive())) {
                    throw new IllegalStateException("La empresa no está activa");
                }
                if (Boolean.TRUE.equals(company.getIsTemporarilyClosed())) {
                    throw new IllegalStateException("La empresa está temporalmente cerrada");
                }
                // Pricing V4 D6.1 (2026-04-28) — Gate ANTES de tocar inputs/persistencia.
                // ESENCIAL = 50 turnos/mes, otros = ilimitado. Lanza BadRequestException
                // con mensaje en español listo-para-UI si excede.
                entitlementService.enforce(company, EntitlementType.CREATE_APPOINTMENT);
            }

            // Validar ausencia del profesional (soporta ausencias parciales con hora)
            if (professional != null && startAt != null
                    && professionalAbsenceService.isAbsentAt(professional, startAt.toLocalDate(), startAt.toLocalTime())) {
                throw new IllegalStateException(
                        "El profesional tiene una ausencia registrada para el " + startAt.toLocalDate()
                        + " a las " + startAt.toLocalTime());
            }

            // Validar que no sea feriado para la empresa
            if (service != null && service.getCompany() != null && startAt != null
                    && holidayService.isHolidayForCompany(startAt.toLocalDate(), service.getCompany())) {
                throw new IllegalStateException(
                        "El " + startAt.toLocalDate() + " es feriado para esta empresa");
            }

            // Validar negocio
            if (professional != null) {
                appointmentValidator.validateAppointmentCreation(professional, startAt, endAt, null);
                appointmentValidator.validateBlockedSlot(professional, startAt, endAt);
            }
            
            // Verificar strikes si el cliente tiene límite alcanzado
            if (client != null && service != null && service.getCompany() != null) {
                boolean hasReachedLimit = strikeService.hasReachedStrikeLimit(client, service.getCompany());
                if (hasReachedLimit && status == AppointmentStatus.CONFIRMED) {
                    log.warn("Client {} has reached strike limit. Changing status to PENDING_APPROVAL", client.getId());
                    status = AppointmentStatus.PENDING_APPROVAL;
                }
            }
            
            // streamingUrl: este path (createAppointment clásico) no tiene branch disponible.
            // La lógica de auto-copy branch.meetingUrl → appointment.streamingUrl vive en
            // createDynamicAppointment (que sí recibe branch). Para turnos legacy sin branch,
            // streamingUrl queda null — el owner puede setearlo manualmente si es necesario.
            AppointmentModality resolvedModality = modality != null ? modality : AppointmentModality.IN_PERSON;

            // Crear Appointment
            Appointment appointment = Appointment.builder()
                    .date(startAt.toLocalDate())
                    .startTime(startAt.toLocalTime())
                    .endTime(endAt.toLocalTime())
                    .status(status)
                    .modality(resolvedModality)
                    .createdByRole(createdByRole)
                    .service(service)
                    .maxCapacity(service != null ? service.getMaxCapacity() : 1)
                    .currentParticipants(0)
                    .streamingUrl(null)
                    .build();
            
            if (professional != null) {
                appointment.setProfessional(professional);
            }
            // Set company from service for tenant isolation (@Filter tenantFilter requires company_id != null)
            if (service != null && service.getCompany() != null) {
                appointment.setCompany(service.getCompany());
            }
            
            appointment = appointmentRepository.save(appointment);
            log.info("Appointment created with id: {}", appointment.getId());
            
            // Si hay cliente, agregar a appointment_clients
            if (client != null) {
                AppointmentClient appointmentClient = AppointmentClient.builder()
                        .appointment(appointment)
                        .client(client)
                        .build();
                appointmentClientRepository.save(appointmentClient);
                
                // Incrementar contador
                appointment.setCurrentParticipants(1);
                appointmentRepository.save(appointment);
            }
            
            // Publish event
            eventPublisher.publishEvent(new AppointmentCreatedEvent(this, appointment));
            
            // Métricas
            long duration = System.currentTimeMillis() - startTime;
            businessMetricsService.recordAppointmentCreated(createdByRole.name());
            businessMetricsService.recordAppointmentCreationTime(duration);
            log.info("Appointment creation metrics recorded: duration={}ms", duration);
            
            return appointmentMapper.toDTO(appointment);
        } catch (Exception e) {
            businessMetricsService.recordAppointmentFailed(e.getClass().getSimpleName());
            log.error("Failed to create appointment: {}", e.getMessage(), e);
            throw e;
        }
    }


    @Override
    @Transactional
    public AppointmentResponseDTO rescheduleAppointment(Long appointmentId,
                                                       LocalDateTime newStartAt,
                                                       LocalDateTime newEndAt,
                                                       AppointmentModality newModality,
                                                       AppointmentActor rescheduledBy) {
        log.debug("Rescheduling appointment id: {}", appointmentId);
        
        // Store old times for notification (antes de ejecutar el comando)
        Appointment appointment = findById(appointmentId);
        java.time.LocalDateTime oldStartAt = appointment.getStartAt();
        java.time.LocalDateTime oldEndAt = appointment.getEndAt();
        
        // Usar Command Pattern para encapsular la operación
        AppointmentCommand command = commandFactory.createRescheduleCommand(
                appointmentId, newStartAt, newEndAt, newModality, rescheduledBy);
        AppointmentResponseDTO result;
        try {
            result = command.execute();
        } catch (com.vinda.vinda.exception.AppointmentOperationException e) {
            // Re-throw specific exceptions
            throw e;
        } catch (Exception e) {
            log.error("Error executing reschedule command for appointment id: {}", appointmentId, e);
            throw new com.vinda.vinda.exception.AppointmentOperationException(
                    "RESCHEDULE", appointmentId, "Error al reagendar el turno", e);
        }
        
        // Publish event for async notification (Observer Pattern)
        // This doesn't block the transaction
        Appointment updatedAppointment = command.getAppointment();
        if (updatedAppointment == null) {
            updatedAppointment = findById(appointmentId); // Fallback si el comando no retorna el appointment
        }
        eventPublisher.publishEvent(new AppointmentRescheduledEvent(this, updatedAppointment, oldStartAt, oldEndAt));
        
        return result;
    }

    @Override
    @Transactional
    public AppointmentResponseDTO confirmAppointment(Long appointmentId) {
        log.debug("Confirming appointment id: {}", appointmentId);
        
        // Usar Command Pattern para encapsular la operación
        AppointmentCommand command = commandFactory.createConfirmCommand(appointmentId);
        try {
            return command.execute();
        } catch (com.vinda.vinda.exception.AppointmentOperationException e) {
            // Re-throw specific exceptions
            throw e;
        } catch (Exception e) {
            log.error("Error executing confirm command for appointment id: {}", appointmentId, e);
            throw new com.vinda.vinda.exception.AppointmentOperationException(
                    "CONFIRM", appointmentId, "Error al confirmar el turno", e);
        }
    }

    @Override
    @Transactional
    public AppointmentResponseDTO cancelAppointment(Long appointmentId, 
                                                   String cancellationReason,
                                                   AppointmentActor cancelledBy) {
        log.debug("Cancelling appointment id: {} by {}", appointmentId, cancelledBy);
        
        // Usar Command Pattern para encapsular la operación
        AppointmentCommand command = commandFactory.createCancelCommand(
                appointmentId, cancellationReason, cancelledBy);
        AppointmentResponseDTO result;
        try {
            result = command.execute();
        } catch (com.vinda.vinda.exception.AppointmentOperationException e) {
            // Re-throw specific exceptions
            throw e;
        } catch (Exception e) {
            log.error("Error executing cancel command for appointment id: {}", appointmentId, e);
            throw new com.vinda.vinda.exception.AppointmentOperationException(
                    "CANCEL", appointmentId, "Error al cancelar el turno", e);
        }
        
        // Publish event for async notification (Observer Pattern)
        // This doesn't block the transaction
        Appointment appointment = command.getAppointment();
        if (appointment == null) {
            appointment = findById(appointmentId); // Fallback si el comando no retorna el appointment
        }
        eventPublisher.publishEvent(new AppointmentCancelledEvent(this, appointment, cancelledBy));
        
        // ✅ Registrar métrica de negocio: turno cancelado
        businessMetricsService.recordAppointmentCancelled(cancellationReason != null ? "WITH_REASON" : "NO_REASON");
        
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Appointment findById(Long id) {
        return appointmentRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Appointment", id));
    }

    @Override
    @Transactional
    public AppointmentResponseDTO saveAndMap(Appointment appointment) {
        Appointment saved = appointmentRepository.save(appointment);
        return appointmentMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public AppointmentResponseDTO updatePayment(Long appointmentId, MarkAppointmentPaymentRequestDTO dto,
                                                    Company company) {
        Appointment appointment = appointmentRepository.findByIdAndCompany(appointmentId, company)
                .orElseThrow(() -> new EntityNotFoundException("Appointment", appointmentId));
        // Flujo Laura V1.0 (EJE E14 2026-05-22): soporte de paymentType DEPOSIT | REMAINING | null.
        // paymentType null → comportamiento legacy PAGO-01 (pago único completo en los campos base).
        // paymentType DEPOSIT → escribe en manualDepositAmount/PaidAt/MethodDeposit (seña).
        // paymentType REMAINING → escribe en manualRemainingAmount/PaidAt/MethodRemaining (saldo).
        // Los campos base (isPaid, manualPaymentMethod, paidAmount, paidAt) siguen siendo el "estado global"
        // del pago del turno — se actualizan solo en el caso null (legacy PAGO-01).
        String paymentType = dto.getPaymentType();

        if ("DEPOSIT".equalsIgnoreCase(paymentType)) {
            // Seña: registrar en campos específicos de seña (manual_ prefix)
            if (Boolean.TRUE.equals(dto.getPaid())) {
                ManualPaymentMethod method = resolvePaymentMethod(dto.getPaymentMethod());
                appointment.setManualDepositAmount(dto.getAmount());
                appointment.setManualDepositPaidAt(TimezoneUtils.nowDateTimeFallback());
                appointment.setManualPaymentMethodDeposit(method);
                // B-02 fix (2026-05-26): sincronizar isPaid=true al registrar seña.
                // isPaid es legacy field usado por dashboard/reports queries (AppointmentRepository.sumIncomeByCompanyAndDateBetween,
                // countPaidByCompanyAndDateBetween, etc.). Sin esta línea, turnos con seña
                // registrada quedaban fuera de los reportes financieros del owner. (R-53 gotcha component-memory appointments)
                appointment.setIsPaid(true);
            } else {
                // Desmarcar seña: también limpiar isPaid para mantener consistencia legacy
                appointment.setManualDepositAmount(null);
                appointment.setManualDepositPaidAt(null);
                appointment.setManualPaymentMethodDeposit(null);
                appointment.setIsPaid(false);
            }
        } else if ("REMAINING".equalsIgnoreCase(paymentType)) {
            // Saldo restante: registrar en campos específicos de saldo
            if (Boolean.TRUE.equals(dto.getPaid())) {
                ManualPaymentMethod method = resolvePaymentMethod(dto.getPaymentMethod());
                appointment.setManualRemainingAmount(dto.getAmount());
                appointment.setManualRemainingPaidAt(TimezoneUtils.nowDateTimeFallback());
                appointment.setManualPaymentMethodRemaining(method);
            } else {
                appointment.setManualRemainingAmount(null);
                appointment.setManualRemainingPaidAt(null);
                appointment.setManualPaymentMethodRemaining(null);
            }
        } else {
            // Legacy PAGO-01: pago único completo (paymentType null o vacío)
            if (Boolean.TRUE.equals(dto.getPaid())) {
                ManualPaymentMethod method = resolvePaymentMethod(dto.getPaymentMethod());
                appointment.setIsPaid(true);
                appointment.setManualPaymentMethod(method);
                appointment.setPaidAmount(dto.getAmount());
                // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
                appointment.setPaidAt(TimezoneUtils.nowDateTimeFallback());
            } else {
                appointment.setIsPaid(false);
                appointment.setManualPaymentMethod(null);
                appointment.setPaidAmount(null);
                appointment.setPaidAt(null);
            }
        }
        return saveAndMap(appointment);
    }

    /**
     * Resuelve y valida el paymentMethod string a enum ManualPaymentMethod.
     * Reutilizado por DEPOSIT, REMAINING y legacy PAGO-01 paths de updatePayment.
     * paymentMethod es obligatorio cuando el pago se marca como realizado.
     */
    private ManualPaymentMethod resolvePaymentMethod(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.isBlank()) {
            throw new BadRequestException("paymentMethod es obligatorio cuando paid es true");
        }
        try {
            return ManualPaymentMethod.valueOf(paymentMethod.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("paymentMethod inválido. Valores: CASH, CARD, TRANSFER, MERCADO_PAGO, OTHER");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppointmentResponseDTO> getAppointmentsByProfessionalAndDate(
            ProfessionalProfile professional, LocalDate date) {
        log.debug("Getting appointments for professional id: {} on date: {}", 
                professional.getId(), date);
        
        // ✅ ARQUITECTURA SIMPLIFICADA: Query directa sin JOIN
        List<Appointment> appointments = appointmentRepository
                .findByProfessionalAndDate(professional, date)
                .stream()
                // ✅ FILTRAR: No mostrar appointments PENDING_PROFESSIONAL_APPROVAL
                .filter(apt -> apt.getStatus() != AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL)
                .collect(Collectors.toList());
        
        log.info("Found {} appointments for professional id: {} on date: {} (filtered PENDING_PROFESSIONAL_APPROVAL)", 
                appointments.size(), professional.getId(), date);
        
        return appointments.stream()
                .map(appointmentMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AppointmentResponseDTO> getAppointmentsByProfessionalAndDate(
            ProfessionalProfile professional, LocalDate date, Pageable pageable) {
        log.debug("Getting paginated appointments for professional id: {} on date: {}", 
                professional.getId(), date);
        
        // ✅ ARQUITECTURA SIMPLIFICADA: Query directa optimizada
        List<AppointmentResponseDTO> allAppointments = getAppointmentsByProfessionalAndDate(professional, date);
        return PageUtils.paginate(allAppointments, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AppointmentResponseDTO> getAppointmentsByProfessional(
            ProfessionalProfile professional, Pageable pageable) {
        log.debug("Getting paginated appointments for professional id: {}", professional.getId());
        
        // Obtener appointments de los próximos 3 meses por defecto
        LocalDate now = com.vinda.vinda.utils.TimezoneUtils.nowDateFallback();
        LocalDate endDate = now.plusMonths(3);
        
        List<Appointment> appointments = appointmentRepository
                .findByProfessionalAndDateBetween(professional, now, endDate)
                .stream()
                // ✅ FILTRAR: No mostrar appointments PENDING_PROFESSIONAL_APPROVAL
                .filter(apt -> apt.getStatus() != AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL)
                .collect(Collectors.toList());

        log.info("Found {} appointments for professional id: {} (showing page {}/{})",
                appointments.size(), professional.getId(), pageable.getPageNumber() + 1,
                (appointments.size() + pageable.getPageSize() - 1) / pageable.getPageSize());

        return PageUtils.paginateAndMap(appointments, pageable, appointmentMapper::toDTO);
    }
    
    @Override
    @Transactional(readOnly = true)
    public Page<AppointmentResponseDTO> getAppointmentsByProfessionalAndDateRange(
            ProfessionalProfile professional, 
            LocalDate startDate, 
            LocalDate endDate,
            String status,
            Pageable pageable) {
        log.debug("Getting paginated appointments for professional id: {} from {} to {} with status: {}", 
                professional.getId(), startDate, endDate, status);
        
        // ✅ ARQUITECTURA SIMPLIFICADA: Query directa optimizada con filtro opcional de status
        List<Appointment> appointments;
        
        if (status != null && !status.isBlank()) {
            try {
                AppointmentStatus appointmentStatus = AppointmentStatus.valueOf(status.toUpperCase());
                appointments = appointmentRepository
                        .findByProfessionalAndDateBetweenAndStatus(
                                professional, startDate, endDate, appointmentStatus);
            } catch (IllegalArgumentException e) {
                log.warn("Invalid status value: {}, ignoring filter", status);
                appointments = appointmentRepository
                        .findByProfessionalAndDateBetween(professional, startDate, endDate);
            }
        } else {
            appointments = appointmentRepository
                    .findByProfessionalAndDateBetween(professional, startDate, endDate);
        }
        
        // ✅ FILTRAR: No mostrar appointments PENDING_PROFESSIONAL_APPROVAL
        appointments = appointments.stream()
                .filter(apt -> apt.getStatus() != AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL)
                .collect(Collectors.toList());

        log.info("Found {} appointments for professional id: {} from {} to {} (status: {}, showing page {}/{})",
                appointments.size(), professional.getId(), startDate, endDate, status,
                pageable.getPageNumber() + 1,
                (appointments.size() + pageable.getPageSize() - 1) / pageable.getPageSize());

        return PageUtils.paginateAndMap(appointments, pageable, appointmentMapper::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AppointmentResponseDTO> getAppointmentsByProfessionalAndCompanyAndDateRange(
            ProfessionalProfile professional,
            com.vinda.vinda.model.entity.Company company,
            LocalDate startDate,
            LocalDate endDate,
            String status,
            Pageable pageable) {
        log.debug("Getting paginated appointments for professional id: {} in company id: {} from {} to {} with status: {}", 
                professional.getId(), company.getId(), startDate, endDate, status);
        
        // ✅ ARQUITECTURA V1.0: Query filtrada por empresa para multi-tenant
        List<Appointment> appointments;
        
        if (status != null && !status.isBlank()) {
            try {
                AppointmentStatus appointmentStatus = AppointmentStatus.valueOf(status.toUpperCase());
                appointments = appointmentRepository
                        .findByProfessionalAndCompanyAndDateBetweenAndStatus(
                                professional, company, startDate, endDate, appointmentStatus);
            } catch (IllegalArgumentException e) {
                log.warn("Invalid status value: {}, ignoring filter", status);
                appointments = appointmentRepository
                        .findByProfessionalAndCompanyAndDateBetween(
                                professional, company, startDate, endDate);
            }
        } else {
            appointments = appointmentRepository
                    .findByProfessionalAndCompanyAndDateBetween(
                            professional, company, startDate, endDate);
        }
        
        // ✅ FILTRAR: No mostrar appointments PENDING_PROFESSIONAL_APPROVAL
        appointments = appointments.stream()
                .filter(apt -> apt.getStatus() != AppointmentStatus.PENDING_PROFESSIONAL_APPROVAL)
                .collect(Collectors.toList());

        log.info("Found {} appointments for professional id: {} in company id: {} from {} to {} (status: {}, showing page {}/{})",
                appointments.size(), professional.getId(), company.getId(), startDate, endDate, status,
                pageable.getPageNumber() + 1,
                (appointments.size() + pageable.getPageSize() - 1) / pageable.getPageSize());

        return PageUtils.paginateAndMap(appointments, pageable, appointmentMapper::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AppointmentResponseDTO> getAppointmentsByPatient(ClientProfile client,
                                                                 LocalDateTime from,
                                                                 LocalDateTime to) {
        log.info("🔍 [GET-APPOINTMENTS] Getting appointments for client id: {} from {} to {}", 
                client.getId(), from, to);
        
        // ✅ V12+: Buscar appointments directo con client_id FK
        LocalDate startDate = from.toLocalDate();
        LocalDate endDate = to.toLocalDate();
        
        log.info("🔍 [GET-APPOINTMENTS] Searching in DB: client_id={}, startDate={}, endDate={}", 
                 client.getId(), startDate, endDate);
        
        List<Appointment> appointments = appointmentRepository
                .findByClientAndDateBetween(client, startDate, endDate);
        
        log.info("🔍 [GET-APPOINTMENTS] Found {} raw appointments from DB", appointments.size());
        
        // Log details of found appointments
        appointments.forEach(apt -> 
            log.info("  📌 Appointment: id={}, client_id={}, professional_id={}, date={}, time={}, status={}", 
                     apt.getId(), 
                     apt.getClient() != null ? apt.getClient().getId() : "NULL",
                     apt.getProfessional() != null ? apt.getProfessional().getId() : "NULL",
                     apt.getDate(),
                     apt.getStartTime(),
                     apt.getStatus())
        );
        
        List<Appointment> filtered = appointments.stream()
                .filter(apt -> {
                    LocalDateTime startAt = apt.getStartAt();
                    return !startAt.isBefore(from) && !startAt.isAfter(to);
                })
                // ✅ Filtrar solo turnos confirmados/pendientes (NO AVAILABLE)
                .filter(apt -> apt.getStatus() != AppointmentStatus.AVAILABLE)
                // ✅ Excluir turnos reservados para un familiar: solo deben aparecer en el
                //    calendario del familiar (via getAppointmentsForFamilyMember), no en el del tutor.
                .filter(apt -> apt.getBookedForFamilyMember() == null)
                .sorted((a, b) -> a.getStartAt().compareTo(b.getStartAt()))
                .collect(Collectors.toList());
        
        log.info("[OK] [GET-APPOINTMENTS] After filtering by time: {} appointments", filtered.size());
        
        return filtered.stream()
                .map(appointmentMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AppointmentResponseDTO> getAppointmentsByPatient(
            ClientProfile client, LocalDateTime from, LocalDateTime to, Pageable pageable) {
        log.debug("Getting paginated appointments for client id: {} from {} to {}", 
                client.getId(), from, to);
        
        List<AppointmentResponseDTO> allAppointments = getAppointmentsByPatient(client, from, to);
        return PageUtils.paginate(allAppointments, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public AppointmentResponseDTO getAppointmentById(Long appointmentId,
                                                    ProfessionalProfile professional,
                                                    ClientProfile client) {
        Appointment appointment = findById(appointmentId);
        
        // ✅ V1.0: Verificar acceso — profesional por FK directo, cliente por appointment_clients
        boolean hasAccess = false;
        
        if (professional != null) {
            // Verificar si el profesional es el dueño del turno (FK directo)
            hasAccess = appointment.getProfessional() != null && 
                       appointment.getProfessional().getId().equals(professional.getId());
        }
        
        if (!hasAccess && client != null) {
            // V1.0: Los clientes están en appointment_clients, no en el FK legacy
            hasAccess = appointmentClientRepository.existsByAppointmentAndClient(appointment, client);
            // Fallback al FK legacy por compatibilidad con datos anteriores
            if (!hasAccess) {
            hasAccess = appointment.getClient() != null && 
                       appointment.getClient().getId().equals(client.getId());
            }
        }
        
        if (!hasAccess) {
            throw new EntityNotFoundException("Appointment", appointmentId);
        }

        AppointmentResponseDTO dto = appointmentMapper.toDTO(appointment);

        // FIX PENTEST-OFF-04 (Agent C2 2026-05-22): prefilledWhatsAppUrl es información sensible —
        // URL prefab "wa.me/<phone>?text=..." que expone el teléfono del cliente codificado. Solo
        // owner/supervisor (panel pending-manual) la necesita. CLIENT (este branch) NUNCA debe verla.
        // El campo coordinatorWhatsapp (texto plano del WA del coordinador VINDA) SÍ se expone al
        // CLIENT post-reserva por decisión PO Sub-D (BookingSuccessTentative) — son campos distintos.
        // Patrón: si el acceso es por relación directa cliente (no por companyAccess via owner/supervisor),
        // el viewer es CLIENT. AppointmentController.java:101 ya rutea owner/supervisor por path
        // diferente (companyAccessGranted=true → mapper.toDTO directo, sin pasar por acá).
        boolean viewerIsClient = (professional == null) && (client != null);
        if (viewerIsClient && dto != null) {
            dto.setPrefilledWhatsAppUrl(null);
        }
        return dto;
    }

    @Override
    @Transactional(readOnly = true)
    public String buildClientAppointmentIcs(Long appointmentId, ClientProfile client) {
        Appointment appointment = findById(appointmentId);

        boolean hasAccess = false;
        if (client != null) {
            hasAccess = appointmentClientRepository.existsByAppointmentAndClient(appointment, client);
            if (!hasAccess) {
                hasAccess = appointment.getClient() != null
                        && appointment.getClient().getId().equals(client.getId());
            }
        }
        if (!hasAccess) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", appointmentId);
        }

        java.time.LocalDate date = appointment.getDate();
        java.time.LocalTime startTime = appointment.getStartTime();
        java.time.LocalTime endTime = appointment.getEndTime();
        if (date == null && appointment.getStartAt() != null) {
            date = appointment.getStartAt().toLocalDate();
        }
        if (startTime == null && appointment.getStartAt() != null) {
            startTime = appointment.getStartAt().toLocalTime();
        }
        if (endTime == null && appointment.getEndAt() != null) {
            endTime = appointment.getEndAt().toLocalTime();
        }
        if (endTime == null && startTime != null && appointment.getService() != null
                && appointment.getService().getDurationMinutes() != null) {
            endTime = startTime.plusMinutes(appointment.getService().getDurationMinutes());
        }

        String summary = appointment.getService() != null && appointment.getService().getName() != null
                ? appointment.getService().getName()
                : "Turno VINDA";
        if (appointment.getCompany() != null && appointment.getCompany().getName() != null) {
            summary = summary + " — " + appointment.getCompany().getName();
        }

        StringBuilder desc = new StringBuilder();
        if (appointment.getProfessional() != null) {
            String pn = appointment.getProfessional().getFullName();
            if (pn != null && !pn.isBlank()) {
                desc.append("Profesional: ").append(pn);
            }
        }
        if (appointment.getBranch() != null && appointment.getBranch().getName() != null) {
            if (desc.length() > 0) {
                desc.append("\\n");
            }
            desc.append("Sucursal: ").append(appointment.getBranch().getName());
        }
        String description = desc.length() > 0 ? desc.toString() : null;

        String location = null;
        if (appointment.getBranch() != null) {
            String addr = appointment.getBranch().getAddress();
            if (addr != null && !addr.isBlank()) {
                location = addr.trim();
            } else if (appointment.getBranch().getName() != null) {
                location = appointment.getBranch().getName();
            }
        }

        return com.vinda.vinda.util.ical.IcsFormatter.buildVEvent(
                appointmentId,
                summary,
                description,
                location,
                date,
                startTime,
                endTime);
    }

    @Override
    @Transactional(readOnly = true)
    public void validateNoOverlap(ProfessionalProfile professional,
                                 LocalDateTime startAt,
                                 LocalDateTime endAt,
                                 Long excludeAppointmentId) {
        appointmentValidator.validateNoOverlap(professional, startAt, endAt, excludeAppointmentId);
    }

    @Override
    @Transactional(readOnly = true)
    public void validateTimeSlotInSchedule(ProfessionalProfile professional,
                                          LocalDateTime startAt,
                                          LocalDateTime endAt) {
        appointmentValidator.validateTimeSlotInSchedule(professional, startAt, endAt);
    }

    // ================== NUEVOS MÉTODOS V1.0 ==================

    @Override
    @Transactional
    public AppointmentResponseDTO joinAppointment(Long appointmentId, ClientProfile client,
                                                   com.vinda.vinda.model.entity.UserAccount bookedByUser,
                                                   com.vinda.vinda.model.entity.FamilyMember bookedForFamilyMember) {
        // Delegar al método principal
        AppointmentResponseDTO response = joinAppointment(appointmentId, client);

        // Enriquecer con datos del familiar si aplica
        if (bookedByUser != null || bookedForFamilyMember != null) {
            com.vinda.vinda.model.entity.Appointment appointment = findById(appointmentId);
            if (bookedByUser != null) {
                appointment.setBookedByUser(bookedByUser);
            }
            if (bookedForFamilyMember != null) {
                appointment.setBookedForFamilyMember(bookedForFamilyMember);
                // El turno se muestra a nombre del familiar (el asistente real), no del tutor
                appointment.setClientName(bookedForFamilyMember.getFullName());
            }
            com.vinda.vinda.model.entity.Appointment saved = appointmentRepository.save(appointment);
            appointmentRepository.flush();
            return appointmentMapper.toDTO(saved);
        }

        return response;
    }

    @Override
    @Transactional
    public AppointmentResponseDTO joinAppointment(Long appointmentId, ClientProfile client) {
        log.debug("Client {} joining appointment {}", client.getId(), appointmentId);

        // Usar PESSIMISTIC_WRITE para lockear la fila durante toda la transacción.
        // Esto garantiza que la verificación de capacidad y la inserción en appointment_clients
        // son atómicas, previniendo double-booking bajo carga concurrente.
        Appointment appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Appointment", appointmentId));

        // Verificar que la empresa esté activa
        com.vinda.vinda.model.entity.Company appointmentCompanyCheck = appointment.getCompany();
        if (appointmentCompanyCheck != null && !Boolean.TRUE.equals(appointmentCompanyCheck.getIsActive())) {
            throw new IllegalStateException("La empresa no está activa y no acepta nuevas reservas");
        }

        // Verificar cierre temporal de la empresa (Sprint 4 #26)
        if (appointmentCompanyCheck != null && Boolean.TRUE.equals(appointmentCompanyCheck.getIsTemporarilyClosed())) {
            String msg = "La empresa está temporalmente cerrada y no acepta nuevas reservas";
            if (appointmentCompanyCheck.getClosureMessage() != null && !appointmentCompanyCheck.getClosureMessage().isBlank()) {
                msg = appointmentCompanyCheck.getClosureMessage();
            }
            throw new IllegalStateException("COMPANY_TEMPORARILY_CLOSED:" + msg);
        }

        // Validar maxDaysBeforeBooking (usa fallback timezone; joinAppointment no tiene branch directo)
        if (appointmentCompanyCheck != null && appointmentCompanyCheck.getMaxDaysBeforeBooking() != null
                && appointment.getDate() != null) {
            long daysUntilAppointment = java.time.temporal.ChronoUnit.DAYS.between(
                    com.vinda.vinda.utils.TimezoneUtils.nowDateFallback(), appointment.getDate());
            if (daysUntilAppointment > appointmentCompanyCheck.getMaxDaysBeforeBooking()) {
                throw new IllegalStateException(
                        "No se puede reservar con más de " + appointmentCompanyCheck.getMaxDaysBeforeBooking()
                        + " días de anticipación");
            }
        }

        // Validar ausencia del profesional (puede haberse registrado después de generar el slot)
        if (appointment.getProfessional() != null && appointment.getDate() != null
                && professionalAbsenceService.isAbsentAt(
                        appointment.getProfessional(), appointment.getDate(), appointment.getStartTime())) {
            throw new IllegalStateException(
                    "El profesional tiene una ausencia registrada para esta fecha y horario. El turno ya no está disponible.");
        }

        // Verificar capacidad directamente sobre el objeto lockeado para garantizar atomicidad.
        // No usar hasAvailableCapacity(appointmentId) porque haría otra query sin lock.
        if (!appointment.hasAvailableCapacity()) {
            throw new IllegalStateException("Appointment is at full capacity");
        }

        // Verificar bloqueo de cliente en la empresa (S-03) — antes de strikes para que el cliente bloqueado
        // reciba el mensaje de bloqueo (más específico) y no el genérico de strikes
        if (appointmentCompanyCheck != null && clientBlockService.isClientBlocked(client.getId(), appointmentCompanyCheck.getId())) {
            throw new BadRequestException("No podés reservar en este establecimiento: tu cuenta está bloqueada. Podés solicitar desbloqueo desde tu panel.");
        }

        // Verificar strikes — en lugar de rechazar, marcar como PENDING_APPROVAL para revisión del dueño
        boolean strikeLimitReached = false;
        if (appointment.getService() != null && appointment.getService().getCompany() != null) {
            strikeLimitReached = strikeService.hasReachedStrikeLimit(client, appointment.getService().getCompany());
            if (strikeLimitReached) {
                log.warn("Client {} has reached strike limit. Booking set to PENDING_APPROVAL for manual review.", client.getId());
            }
        }

        // Verificar reserva duplicada (configurable por empresa)
        boolean alreadyJoined = appointmentClientRepository
                .existsByAppointmentAndClient(appointment, client);

        if (alreadyJoined) {
            com.vinda.vinda.model.entity.Company duplicateCheckCompany = appointment.getCompany();
            boolean allowDuplicate = duplicateCheckCompany != null
                    && Boolean.TRUE.equals(duplicateCheckCompany.getAllowDuplicateBooking());
            if (!allowDuplicate) {
                throw new IllegalStateException("Client already joined this appointment");
            }
        }

        // ✅ FIX ERROR #14 + Emergencia: Actualizar status al agregar el primer cliente
        if (appointment.getCurrentParticipants() == 0) {
            // Strike limit → PENDING_APPROVAL (tiene prioridad sobre emergencia)
            if (strikeLimitReached) {
                appointment.setStatus(AppointmentStatus.PENDING_APPROVAL);
                log.info("[OK] [APPOINTMENT] Status = PENDING_APPROVAL (client has reached strike limit)");
            } else {
                // Detectar y aplicar lógica de emergencia (solo aplica si la empresa está configurada)
                com.vinda.vinda.model.entity.Company appointmentCompany = appointment.getCompany();
                boolean isEmergency = false;
                if (appointmentCompany != null) {
                    isEmergency = emergencyBookingService.isEmergencyBooking(appointment, appointmentCompany);
                    if (isEmergency) {
                        // Lanza IllegalStateException si la empresa no permite emergencias
                        emergencyBookingService.applyEmergencyToAppointment(appointment, appointmentCompany);
                    }
                }

                // Determinar el status final del primer participante
                if (isEmergency && !Boolean.TRUE.equals(appointmentCompany.getEmergencyAutoApprove())) {
                    appointment.setStatus(AppointmentStatus.EMERGENCY_PENDING);
                    log.info("[OK] [APPOINTMENT] Status = EMERGENCY_PENDING (manual approval required)");
                } else if (appointmentCompany != null && appointmentCompany.isManualConfirmationRequired()) {
                    // Flujo Laura (V1.0 2026-05-21): empresa requiere confirmación manual del coordinador.
                    // El slot queda BLOQUEADO (PENDING.isActive()=true → no lo reasigna nadie)
                    // hasta que el owner llame a confirmManualAppointment().
                    // manualPendingConfirm=true distingue estos PENDING de los PENDING_APPROVAL de emergencia.
                    appointment.setStatus(AppointmentStatus.PENDING);
                    appointment.setManualPendingConfirm(true);
                    log.info("[OK] [APPOINTMENT] Status = PENDING (manual confirmation required) for company {}",
                            appointmentCompany.getId());
                } else {
                    appointment.setStatus(AppointmentStatus.CONFIRMED);
                    log.info("[OK] [APPOINTMENT] Status = CONFIRMED (first participant joining{})",
                            isEmergency ? " — emergency auto-approved" : "");
                }
            }
        }
        
        // Crear AppointmentClient
        AppointmentClient appointmentClient = AppointmentClient.builder()
                .appointment(appointment)
                .client(client)
                .build();

        appointmentClientRepository.save(appointmentClient);

        // Incrementar contador (el trigger de BD también lo hace, pero por seguridad)
        appointment.setCurrentParticipants(appointment.getCurrentParticipants() + 1);
        
        // Billing integrity: capturar precio ARS del servicio al momento de la reserva.
        // Si el owner cambia el precio después, MercadoPago seguirá usando el precio que el
        // cliente vio al confirmar. Multi-moneda: usamos ARS como referencia para MP Argentina.
        // Solo se captura si aún no está seteado (no sobreescribir en multi-join grupales).
        if (appointment.getPriceAtBooking() == null && appointment.getService() != null) {
            appointment.getService().getPriceFor("ARS").ifPresent(arsPrice -> {
                appointment.setPriceAtBooking(arsPrice);
                log.info("[BILLING] priceAtBooking={} (ARS) captured for appointment {} (service {})",
                        arsPrice, appointmentId, appointment.getService().getId());
            });
        }

        // LF-1 Snapshot: capturar monto de seña al momento de la reserva (2026-04-28).
        // Inmutable post-booking: evita race condition "owner cambió el % entre que el cliente
        // inició el pago y cuando MercadoPago procesa el cobro". MercadoPago recibe este monto exacto.
        // Solo se captura si aún no está seteado (primer join en turno grupal, o primer booking).
        if (appointment.getDepositAmountAtBooking() == null && appointment.getService() != null
                && Boolean.TRUE.equals(appointment.getService().getDepositRequired())) {
            java.math.BigDecimal depositSnapshot = computeDepositSnapshot(appointment);
            if (depositSnapshot != null) {
                appointment.setDepositAmountAtBooking(depositSnapshot);
                log.info("[BILLING-LF1] depositAmountAtBooking={} captured for appointment {} (mode={}, percent={}, price={})",
                        depositSnapshot, appointmentId,
                        appointment.getService().getDepositMode(),
                        appointment.getService().getDepositPercent(),
                        appointment.getPriceAtBooking());
            }
        }

        // ✅ FIX V12+: Si es el primer cliente, actualizar la FK client_id en appointments
        // Esto permite que el calendario del cliente lo muestre usando findByClientAndDateBetween
        if (appointment.getClient() == null) {
            log.info("[INFO] [APPOINTMENT] BEFORE: appointment.client_id = {}", appointment.getClient());
            appointment.setClient(client);
            log.info("[OK] [APPOINTMENT] AFTER SET: appointment.client_id = {} (ClientProfile ID: {})",
                     appointment.getClient() != null ? appointment.getClient().getId() : "NULL",
                     client.getId());
        } else {
            log.warn("[WARN] [APPOINTMENT] client_id already set to {}, not overwriting",
                     appointment.getClient().getId());
        }
        
        // ✅ Actualizar clientName SIEMPRE (para denormalización)
        if (client.getUserAccount() != null && client.getUserAccount().getFullName() != null) {
            String clientName = client.getUserAccount().getFullName();
            appointment.setClientName(clientName);
            log.info("[OK] [APPOINTMENT] Updated clientName to: {}", clientName);
        }
        
        Appointment saved = appointmentRepository.save(appointment);
        appointmentRepository.flush(); // ✅ FORZAR flush para asegurar que se persiste
        
        log.info("[INFO] [APPOINTMENT] SAVED: id={}, client_id={}, clientName={}, status={}, participants={}",
                 saved.getId(), 
                 saved.getClient() != null ? saved.getClient().getId() : "NULL",
                 saved.getClientName(),
                 saved.getStatus(),
                 saved.getCurrentParticipants());

        log.info("Client {} joined appointment {}. Current participants: {}", 
                 client.getId(), appointmentId, saved.getCurrentParticipants());

        return appointmentMapper.toDTO(saved);
    }

    @Override
    @Transactional
    public AppointmentResponseDTO joinAppointment(Long appointmentId, ClientProfile client,
                                                   PaymentMethod paymentMethod) {
        Appointment appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Appointment", appointmentId));

        PaymentMethod pm = (paymentMethod != null) ? paymentMethod : PaymentMethod.STANDARD;

        // Validar que el ScheduleSet permita este modo
        bookingModeValidationService.validateBookingMode(appointment, pm);

        // Ejecutar la reserva normal (capacidad, strikes, duplicados, etc.)
        AppointmentResponseDTO response = joinAppointment(appointmentId, client);

        // Si paga con créditos, consumir después de la reserva exitosa
        if (pm == PaymentMethod.CREDIT && appointment.getService() != null) {
            CreditTransaction tx = creditService.consumeCredits(
                    client.getUserAccount(),
                    appointment.getCompany(),
                    appointment.getService().getId(),
                    appointment);
            appointment.setPaymentMethod(PaymentMethod.CREDIT);
            appointment.setCreditTransactionId(tx.getId());
            appointmentRepository.save(appointment);
        } else if (pm == PaymentMethod.STANDARD) {
            appointment.setPaymentMethod(PaymentMethod.STANDARD);
            appointmentRepository.save(appointment);
        }

        return response;
    }

    @Override
    @Transactional
    public AppointmentResponseDTO leaveAppointment(Long appointmentId, ClientProfile client) {
        log.debug("Client {} leaving appointment {}", client.getId(), appointmentId);

        Appointment appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Appointment", appointmentId));

        // Buscar AppointmentClient
        AppointmentClient appointmentClient = appointmentClientRepository
                .findByAppointmentAndClient(appointment, client)
                .orElseThrow(() -> new EntityNotFoundException("Client not in this appointment"));

        // Eliminar relación
        appointmentClientRepository.delete(appointmentClient);

        // Decrementar contador
        int newCount = Math.max(0, appointment.getCurrentParticipants() - 1);
        appointment.setCurrentParticipants(newCount);

        // Actualizar status en Java: si no quedan participantes, volver a AVAILABLE.
        // El trigger V19 hace lo mismo en BD, pero esta lógica garantiza correctitud
        // también en entornos sin Flyway (dev) donde el trigger no existe.
        if (newCount == 0 && appointment.getStatus() == AppointmentStatus.CONFIRMED) {
            appointment.setStatus(AppointmentStatus.AVAILABLE);
            log.info("Appointment {} has no more participants, status reverted to AVAILABLE", appointmentId);
        }

        appointmentRepository.save(appointment);

        log.info("Client {} left appointment {}. Current participants: {}", 
                 client.getId(), appointmentId, newCount);

        return appointmentMapper.toDTO(appointment);
    }

    @Override
    @Transactional(readOnly = true)
    public int getCurrentParticipants(Long appointmentId) {
        Appointment appointment = findById(appointmentId);
        return appointment.getCurrentParticipants();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasAvailableCapacity(Long appointmentId) {
        Appointment appointment = findById(appointmentId);
        return appointment.getCurrentParticipants() < appointment.getMaxCapacity();
    }

    /**
     * Obtiene los turnos confirmados de un cliente en un rango de fechas.
     */
    @Override
    @Transactional(readOnly = true)
    public List<Appointment> getClientAppointmentsByDateRange(
            ClientProfile client,
            LocalDate startDate,
            LocalDate endDate,
            AppointmentStatus status
    ) {
        log.info("[INFO][APPOINTMENT] Getting appointments for client {} from {} to {}, status: {}", 
                 client.getId(), startDate, endDate, status);
        
        return appointmentRepository.findByClientAndDateBetween(client, startDate, endDate).stream()
                .filter(apt -> apt.getStatus() == status)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Appointment findAvailableAppointmentBySlot(
            Long serviceId,
            Long branchId,
            Long professionalId,
            LocalDate date,
            LocalTime time
    ) {
        // Resolver branch una sola vez para timezone y configuración
        com.vinda.vinda.model.entity.Branch branch = branchRepository.findById(branchId).orElse(null);
        java.time.ZoneId branchZone = com.vinda.vinda.utils.TimezoneUtils.zoneOf(branch);

        log.info("🔍 [APPOINTMENT] Searching available appointment: service={}, branch={}, professional={}, date={}, time={} (branch timezone: {})",
                 serviceId, branchId, professionalId, date, time, branchZone);

        // Validar que la fecha sea futura (usando timezone del branch, no del servidor)
        LocalDateTime slotDateTime = LocalDateTime.of(date, time);
        LocalDateTime now = LocalDateTime.now(branchZone);

        if (slotDateTime.isBefore(now)) {
            log.warn("[WARN] [APPOINTMENT] Cannot book appointment in the past: slot={}, now={} ({})", slotDateTime, now, branchZone);
            return null;
        }

        // Validar ventana máxima de reserva por configuración de la empresa
        Integer companyMaxDays = (branch != null && branch.getCompany() != null)
                ? branch.getCompany().getMaxDaysBeforeBooking() : null;
        LocalDate today = LocalDate.now(branchZone);
        long daysUntilSlot = java.time.temporal.ChronoUnit.DAYS.between(today, date);

        if (companyMaxDays != null && daysUntilSlot > companyMaxDays) {
            log.warn("[WARN] [APPOINTMENT] Cannot book appointment beyond company maxDaysBeforeBooking={}: date={}", companyMaxDays, date);
            return null;
        }

        // Fallback: máximo 6 meses si la empresa no tiene límite configurado
        if (companyMaxDays == null && slotDateTime.isAfter(now.plusMonths(6))) {
            log.warn("[WARN] [APPOINTMENT] Cannot book appointment too far in the future: {}", slotDateTime);
            return null;
        }

        // Determinar si la empresa requiere profesional (para empresas de alquiler de espacios)
        int minProfRequired = (branch != null && branch.getCompany() != null
                && branch.getCompany().getMinProfessionalsRequired() != null)
                ? branch.getCompany().getMinProfessionalsRequired() : 1;

        List<Appointment> appointments;
        if (minProfRequired == 0) {
            log.info("[INFO] [APPOINTMENT] Company uses space-rental mode (minProfRequired=0) — searching slots with professional=null");
            appointments = appointmentRepository.findAvailableBySlotNoProfessional(serviceId, branchId, date, time);
        } else {
            appointments = appointmentRepository.findAvailableBySlot(serviceId, branchId, professionalId, date, time);
        }
        
        if (appointments.isEmpty()) {
            log.warn("[WARN] [APPOINTMENT] No available appointment found for the specified criteria");
            return null;
        }
        
        log.info("[OK] [APPOINTMENT] Found {} candidate appointments", appointments.size());
        
        // Filtrar por entidades activas (Tell Don't Ask: el appointment sabe si sus partes están activas)
        // y por capacidad disponible. Usar isFull() y no hasAvailableCapacity(): cuando maxCapacity==null
        // el appointment es de capacidad ilimitada (isFull()=false), comportamiento del código original.
        Appointment appointment = appointments.stream()
                .filter(apt -> {
                    if (!apt.isFullyActive()) {
                        log.warn("[WARN] [APPOINTMENT] Appointment {} filtered out: one or more related entities inactive", apt.getId());
                        return false;
                    }
                    if (apt.isFull()) {
                        log.warn("[WARN] [APPOINTMENT] Appointment {} is at full capacity ({}/{})",
                                apt.getId(), apt.getCurrentParticipants(), apt.getMaxCapacity());
                        return false;
                    }
                    if (apt.getProfessional() != null
                            && professionalAbsenceService.isAbsentAt(
                                    apt.getProfessional(), apt.getDate(), apt.getStartTime())) {
                        log.warn("[WARN] [APPOINTMENT] Appointment {} filtered out: professional absent on {} at {}",
                                apt.getId(), apt.getDate(), apt.getStartTime());
                        return false;
                    }
                    return true;
                })
                .findFirst()
                .orElse(null);
        
        if (appointment == null) {
            log.warn("[WARN] [APPOINTMENT] No valid appointment found after filtering");
            return null;
        }
        
        log.info("[OK] [APPOINTMENT] Found available appointment: id={}, room={}, professional={}, capacity={}/{}",
                 appointment.getId(), 
                 appointment.getRoom().getName(),
                 appointment.getProfessional() != null ? appointment.getProfessional().getFullName() : "N/A (espacio)",
                 appointment.getCurrentParticipants() != null ? appointment.getCurrentParticipants() : 0,
                 appointment.getMaxCapacity() != null ? appointment.getMaxCapacity() : "N/A");
        
        return appointment;
    }

    /**
     * Devuelve los appointments de un familiar en un rango de fechas.
     * Incluye AMBOS tipos:
     * 1. Appointments reservados por un tutor PARA el familiar (bookedForFamilyMember = B).
     * 2. Appointments que el propio familiar sacó para sí mismo (si tiene cuenta VINDA vinculada).
     *
     * Usado por el tutor para ver el calendario completo del familiar.
     */
    @Override
    @Transactional(readOnly = true)
    public List<AppointmentResponseDTO> getAppointmentsForFamilyMember(
            Long familyMemberId,
            LocalDate startDate,
            LocalDate endDate) {
        log.info("[INFO][APPOINTMENT] Getting appointments for family member {} from {} to {}",
                 familyMemberId, startDate, endDate);

        // Tipo 1: turnos reservados por un tutor para este familiar
        java.util.Set<Long> seen = new java.util.HashSet<>();
        List<AppointmentResponseDTO> result = new ArrayList<>();

        appointmentRepository
                .findByBookedForFamilyMemberAndDateBetween(familyMemberId, startDate, endDate)
                .stream()
                .map(appointmentMapper::toDTO)
                .filter(dto -> dto.getId() != null && seen.add(dto.getId()))
                .forEach(result::add);

        // Tipo 2: turnos que el familiar sacó para sí mismo (solo si tiene cuenta VINDA)
        familyMemberRepository.findById(familyMemberId).ifPresent(member -> {
            UserAccount linkedUser = null;
            try { linkedUser = member.getLinkedUser(); } catch (Exception e) { log.warn("No se pudo resolver linkedUser para familyMember id={}", member.getId(), e); }
            if (linkedUser == null) return;

            clientProfileRepository.findByUserAccount(linkedUser).ifPresent(profile -> {
                appointmentRepository
                        .findByClientAndDateBetweenAllRooms(profile, startDate, endDate)
                        .stream()
                        // Excluir los que ya se incluyeron como "bookedForFamilyMember" (dedup)
                        .filter(apt -> apt.getBookedForFamilyMember() == null
                                    || !familyMemberId.equals(
                                            apt.getBookedForFamilyMember().getId()))
                        .map(appointmentMapper::toDTO)
                        .filter(dto -> dto.getId() != null && seen.add(dto.getId()))
                        .forEach(result::add);
            });
        });

        // Ordenar por fecha y hora
        result.sort((a, b) -> {
            if (a.getStartAt() == null) return 1;
            if (b.getStartAt() == null) return -1;
            return a.getStartAt().compareTo(b.getStartAt());
        });

        log.info("[INFO][APPOINTMENT] Total for family member {}: {} appointments", familyMemberId, result.size());
        return result;
    }

    /**
     * Devuelve los appointments reservados PARA un usuario que es el linkedUser de uno o más FamilyMember.
     * Es decir, turnos que tutores reservaron para él.
     * Usado por el propio familiar (linkedUser) para ver su propio calendario.
     */
    @Override
    @Transactional(readOnly = true)
    public List<AppointmentResponseDTO> getAppointmentsForLinkedUser(
            UserAccount linkedUser,
            LocalDate startDate,
            LocalDate endDate) {
        log.info("[INFO][APPOINTMENT] Getting appointments for linked user {} from {} to {}",
                 linkedUser.getId(), startDate, endDate);

        // Obtener todos los FamilyMember vinculados a este usuario
        List<FamilyMember> linkedMembers = familyMemberRepository.findByLinkedUser(linkedUser);
        if (linkedMembers.isEmpty()) return List.of();

        List<AppointmentResponseDTO> result = new ArrayList<>();
        for (FamilyMember member : linkedMembers) {
            appointmentRepository
                    .findByBookedForFamilyMemberAndDateBetween(member.getId(), startDate, endDate)
                    .stream()
                    .map(appointmentMapper::toDTO)
                    .forEach(result::add);
        }
        return result;
    }

    // ==================== DYNAMIC SLOTS — BOOKING ====================

    /**
     * Crea un appointment al vuelo para slots dinámicos.
     * Usa lock pesimista por profesional+fecha para serializar y evitar race conditions.
     * Incluye validación de overlap con buffer.
     */
    @Transactional
    public AppointmentResponseDTO createDynamicAppointment(
            ProfessionalProfile professional,
            ClientProfile client,
            com.vinda.vinda.model.entity.Service service,
            com.vinda.vinda.model.entity.Branch branch,
            com.vinda.vinda.model.entity.Room room,
            LocalDate date,
            LocalTime time,
            int bufferMinutes,
            AppointmentActor createdByRole) {

        LocalDateTime startAt = LocalDateTime.of(date, time);
        // Q5=A: la duración del turno debe ser la EFECTIVA (override per-rule si existe), la MISMA que el
        // slot que el cliente vio en disponibilidad. Antes se usaba service.getDurationMinutes() global →
        // si había override (ej. 30min) ≠ global (45min), el turno se persistía con la duración equivocada
        // → validateNoOverlapWithBuffer operaba sobre un endAt inflado/deflactado → sobre-booking o bloqueo
        // falso del slot contiguo. resolveEffectiveDurationMinutes hace el MISMO lookup que el lado lectura.
        // Backward compat: sin rule/override o feature flag OFF → cae a service.getDurationMinutes() (idéntico a hoy).
        int effectiveDurationMinutes = dynamicSlotsService
                .resolveEffectiveDurationMinutes(professional.getId(), service.getId(), date, service);
        LocalDateTime endAt = startAt.plusMinutes(effectiveDurationMinutes);

        log.info("[DYNAMIC-SLOTS] Creating dynamic appointment: prof={}, service={} (effective={}min, global={}min), date={}, time={}, buffer={}min",
                professional.getId(), service.getId(), effectiveDurationMinutes, service.getDurationMinutes(), date, time, bufferMinutes);

        // 1. Lock pesimista: serializa todas las reservas del profesional en esta fecha
        List<Appointment> lockedAppointments = appointmentRepository
                .findByProfessionalAndDateForUpdate(professional, date);
        log.debug("[DYNAMIC-SLOTS] Acquired lock on {} appointments for professional {} on {}",
                lockedAppointments.size(), professional.getId(), date);

        // 2. Validaciones estándar
        if (startAt.isBefore(com.vinda.vinda.utils.TimezoneUtils.nowDateTimeFallback())) {
            throw new IllegalArgumentException("No se pueden crear turnos en el pasado");
        }

        com.vinda.vinda.model.entity.Company company = service.getCompany();
        if (company != null && !Boolean.TRUE.equals(company.getIsActive())) {
            throw new IllegalStateException("La empresa no está activa");
        }
        if (company != null && Boolean.TRUE.equals(company.getIsTemporarilyClosed())) {
            throw new IllegalStateException("La empresa está temporalmente cerrada");
        }
        // Pricing V4 D6.1 — mismo gate que createAppointment clásico (L132).
        // ESENCIAL = 50 turnos/mes, otros = ilimitado. Sin este gate, el path de slots
        // dinámicos bypassa el cap y cualquier empresa ESENCIAL puede crear turnos ilimitados.
        // Gate ANTES de lock de overlap, ausencia, holiday y cualquier persistencia.
        if (company != null) {
            entitlementService.enforce(company, EntitlementType.CREATE_APPOINTMENT);
        }

        if (professionalAbsenceService.isAbsentAt(professional, date, time)) {
            throw new IllegalStateException("El profesional tiene una ausencia registrada para " + date + " a las " + time);
        }

        if (company != null && holidayService.isHolidayForCompany(date, company)) {
            throw new IllegalStateException("El " + date + " es feriado para esta empresa");
        }

        // 3. Validación de horario y overlap con buffer (la más crítica)
        appointmentValidator.validateTimeSlotInSchedule(professional, startAt, endAt);
        appointmentValidator.validateBlockedSlot(professional, startAt, endAt);
        appointmentValidator.validateNoOverlapWithBuffer(professional, startAt, endAt, null, bufferMinutes);

        // 4. Verificar strikes
        AppointmentStatus status = AppointmentStatus.CONFIRMED;
        boolean manualPendingConfirmFlag = false;
        if (client != null && company != null) {
            boolean hasReachedLimit = strikeService.hasReachedStrikeLimit(client, company);
            if (hasReachedLimit) {
                log.warn("[DYNAMIC-SLOTS] Client {} has reached strike limit. Status → PENDING_APPROVAL", client.getId());
                status = AppointmentStatus.PENDING_APPROVAL;
            }
        }

        // Flujo Laura (V1.0 2026-05-21): empresa requiere confirmación manual del coordinador.
        // Se evalúa DESPUÉS de strikes para que strike → PENDING_APPROVAL prevalezca.
        // El slot queda BLOQUEADO (PENDING.isActive()=true) hasta confirmManualAppointment().
        // manualPendingConfirmFlag distingue estos PENDING de los PENDING_APPROVAL de strikes.
        if (status == AppointmentStatus.CONFIRMED && company != null && company.isManualConfirmationRequired()) {
            status = AppointmentStatus.PENDING;
            manualPendingConfirmFlag = true;
            log.info("[DYNAMIC-SLOTS] Status = PENDING (manual confirmation required) for company {}", company.getId());
        }

        // 5. Turno de última hora
        if (company != null && company.isEmergencyBooking(startAt)) {
            if (!Boolean.TRUE.equals(company.getAllowEmergencyBooking())) {
                throw new IllegalStateException("La empresa no permite turnos de última hora");
            }
            // Emergency override: si el coordinador tiene que confirmar manualmente,
            // el turno de última hora igual queda PENDING (no se auto-confirma).
            if (!company.autoApprovesEmergencies() && !manualPendingConfirmFlag) {
                status = AppointmentStatus.PENDING_APPROVAL;
            }
        }

        // 6. Crear el appointment
        // Billing integrity: capturar precio ARS del servicio al momento de creación.
        // Multi-moneda: ARS es la moneda de referencia para MP Argentina.
        // Si el servicio no tiene precio ARS, capturedPrice=null y el cobro de seña fallará
        // en MP con mensaje claro (ver MercadoPagoPaymentServiceImpl.resolvePaymentAmount).
        java.math.BigDecimal capturedPrice = service.getPriceFor("ARS").orElse(null);

        // Auto-copy branch.meetingUrl → streamingUrl cuando la sucursal es virtual.
        // El link de sesión vive en Branch (desde migración 2026-05-10) y no en Service.
        // Solo dynamic appointments tienen branch en contexto; createAppointment clásico no.
        String streamingUrl = null;
        if (branch != null && Boolean.TRUE.equals(branch.getIsVirtual())
                && branch.getMeetingUrl() != null && !branch.getMeetingUrl().isBlank()) {
            streamingUrl = branch.getMeetingUrl();
            log.debug("[DYNAMIC-SLOTS] Auto-copying meetingUrl from virtual branch {} to appointment", branch.getId());
        }

        Appointment appointment = Appointment.builder()
                .date(date)
                .startTime(time)
                .endTime(endAt.toLocalTime())
                .status(status)
                .modality(com.vinda.vinda.model.enums.AppointmentModality.IN_PERSON)
                .createdByRole(createdByRole)
                .service(service)
                .professional(professional)
                .company(company)
                .branch(branch)
                .room(room)
                .maxCapacity(service.getMaxCapacity())
                .currentParticipants(0)
                .priceAtBooking(capturedPrice)
                .streamingUrl(streamingUrl)
                // Flujo Laura: manualPendingConfirmFlag set above when isManualConfirmationRequired
                .manualPendingConfirm(manualPendingConfirmFlag)
                .build();

        appointment = appointmentRepository.save(appointment);
        log.info("[DYNAMIC-SLOTS] Appointment created: id={}", appointment.getId());

        // 7. Agregar cliente y capturar snapshot de seña (LF-1 2026-04-28)
        if (client != null) {
            AppointmentClient appointmentClient = AppointmentClient.builder()
                    .appointment(appointment)
                    .client(client)
                    .build();
            appointmentClientRepository.save(appointmentClient);
            appointment.setCurrentParticipants(1);

            // LF-1 Snapshot en turno dinámico: mismo patrón que en joinAppointment.
            // Capturar depositAmountAtBooking en el momento de la creación con cliente directo.
            if (Boolean.TRUE.equals(service.getDepositRequired())) {
                java.math.BigDecimal depositSnapshot = computeDepositSnapshot(appointment);
                if (depositSnapshot != null) {
                    appointment.setDepositAmountAtBooking(depositSnapshot);
                    log.info("[BILLING-LF1] depositAmountAtBooking={} captured for dynamic appointment {} (mode={}, percent={})",
                            depositSnapshot, appointment.getId(), service.getDepositMode(), service.getDepositPercent());
                }
            }

            appointmentRepository.save(appointment);
        }

        eventPublisher.publishEvent(new com.vinda.vinda.event.AppointmentCreatedEvent(this, appointment));
        businessMetricsService.recordAppointmentCreated(createdByRole.name());

        return appointmentMapper.toDTO(appointment);
    }

    /**
     * Calcula el monto de la seña a capturar como snapshot al momento de la reserva (LF-1 2026-04-28).
     *
     * Fórmula:
     *   - PERCENT: priceAtBooking * depositPercent / 100, redondeado HALF_UP (estándar bancario).
     *   - FIXED:   depositAmount del servicio (ya es un monto fijo).
     *   - null mode o !depositRequired: devuelve null (sin seña).
     *
     * El caller valida depositRequired antes de invocar este método.
     * HALF_UP: evita que 33.33% de $1000 = $333.30 (float) vs $333.33 (BigDecimal HALF_UP).
     */
    // ==================== CONFIRMACIÓN MANUAL / FLUJO LAURA (V1.0 2026-05-21) ====================

    /**
     * Transiciona un turno PENDING (manualPendingConfirm=true) → CONFIRMED.
     * El controller ya validó que el caller tiene acceso a la company (OWNER o SUPERVISOR).
     * Aquí solo verificamos que el turno pertenece a la company (multi-tenant R-04)
     * y que está en el estado correcto.
     */
    @Override
    @org.springframework.transaction.annotation.Transactional
    public AppointmentResponseDTO confirmManualAppointment(Long appointmentId, Long companyId) {
        // FIX-C (2026-05-22 Agent C): usar findByIdForUpdate con PESSIMISTIC_WRITE lock
        // para prevenir race condition con PendingManualExpiryScheduler.
        // Escenario: owner clickea "Confirmar" exactamente cuando el scheduler ejecuta el
        // auto-expiry CANCELLED. Sin lock, las 2 transacciones leen PENDING+flag=true, una
        // setea CONFIRMED, la otra CANCELLED — last-writer-wins según orden de commit. Con
        // lock pesimista, la segunda transacción espera y ve el nuevo estado (CONFIRMED o
        // CANCELLED) — la verificación de estado siguiente la rechaza con IllegalStateException.
        Appointment appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Turno no encontrado: " + appointmentId));

        // Multi-tenant: el turno debe pertenecer a la empresa del caller (R-04)
        if (appointment.getCompany() == null
                || !appointment.getCompany().getId().equals(companyId)) {
            throw new BadRequestException("El turno no pertenece a esta empresa.");
        }

        // Verificación de estado: solo transicionamos si es PENDING con flag manual.
        // FIX-C: este check ahora es atómico con el save() siguiente gracias al lock pesimista.
        if (appointment.getStatus() != AppointmentStatus.PENDING
                || !appointment.isManualPendingConfirm()) {
            throw new IllegalStateException(
                    "El turno " + appointmentId + " no está en espera de confirmación manual. " +
                    "Status=" + appointment.getStatus() + ", manualPendingConfirm=" + appointment.isManualPendingConfirm());
        }

        appointment.setStatus(AppointmentStatus.CONFIRMED);
        appointment.setManualPendingConfirm(false); // Ya no está pendiente
        // FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): timestamp para soportar undo dentro de ventana corta.
        // VPS corre UTC; comparamos contra LocalDateTime.now() en unconfirmManualAppointment.
        appointment.setManualConfirmedAt(TimezoneUtils.nowDateTimeFallback());
        Appointment saved = appointmentRepository.save(appointment);

        log.info("[MANUAL-CONFIRM] Appointment {} confirmed manually by owner of company {}",
                appointmentId, companyId);

        return appointmentMapper.toDTO(saved);
    }

    /**
     * FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): revierte CONFIRMED → PENDING+manualPendingConfirm=true
     * dentro de una ventana corta (5min) desde manualConfirmedAt. Permite a Andy deshacer un click
     * accidental en "Confirmar reserva". Pasada la ventana, IllegalStateException — Andy debe
     * cancelar manualmente el turno con cancelAppointment() y avisar al cliente.
     *
     * NO toca el email send (envío sincrónico desde el listener del event de confirmación):
     * trade-off documentado V1.0 — Andy debe avisar al cliente manualmente si confirma por error.
     * Solución completa (delay 5s del email vía scheduler) queda para V1.1.
     *
     * Reusa el lock pesimista (findByIdForUpdate) por la misma razón que confirmManualAppointment
     * — evitar race con scheduler o doble undo.
     */
    @Override
    @org.springframework.transaction.annotation.Transactional
    public AppointmentResponseDTO unconfirmManualAppointment(Long appointmentId, Long companyId) {
        Appointment appointment = appointmentRepository.findByIdForUpdate(appointmentId)
                .orElseThrow(() -> new EntityNotFoundException("Turno no encontrado: " + appointmentId));

        // Multi-tenant (R-04): el turno debe pertenecer a la empresa del caller
        if (appointment.getCompany() == null
                || !appointment.getCompany().getId().equals(companyId)) {
            throw new BadRequestException("El turno no pertenece a esta empresa.");
        }

        // Solo se puede deshacer si el turno fue confirmado vía flujo manual + sigue CONFIRMED
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new IllegalStateException(
                    "Solo se puede deshacer la confirmación si el turno está CONFIRMED. " +
                    "Status actual: " + appointment.getStatus());
        }
        if (appointment.getManualConfirmedAt() == null) {
            throw new IllegalStateException(
                    "Este turno no fue confirmado vía el flujo manual; no se puede deshacer.");
        }

        // Ventana 5min — R-46: deliberadamente corta para evitar undo tardíos que confundan al cliente
        // (si pasaron 10min, el cliente ya recibió/leyó el email de confirmación y revertir es destructivo).
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        LocalDateTime confirmedAt = appointment.getManualConfirmedAt();
        long minutesSinceConfirm = java.time.Duration.between(confirmedAt, now).toMinutes();
        if (minutesSinceConfirm > 5) {
            throw new IllegalStateException(
                    "Ya pasó el tiempo para deshacer (límite 5min). Tiempo transcurrido: "
                            + minutesSinceConfirm + "min. Cancelá el turno manualmente y avisá al cliente.");
        }

        appointment.setStatus(AppointmentStatus.PENDING);
        appointment.setManualPendingConfirm(true);
        appointment.setManualConfirmedAt(null); // limpia el timestamp — el turno vuelve a estado pre-confirm
        Appointment saved = appointmentRepository.save(appointment);

        log.info("[MANUAL-UNCONFIRM] Appointment {} unconfirmed by owner of company {} ({}min since confirm)",
                appointmentId, companyId, minutesSinceConfirm);

        return appointmentMapper.toDTO(saved);
    }

    /**
     * Lista de turnos en cola de confirmación manual para una empresa.
     * Retorna solo PENDING con manualPendingConfirm=true, ordenados FIFO.
     * El controller ya validó que el caller tiene acceso a la company (OWNER o SUPERVISOR).
     * La query en AppointmentRepository usa LEFT JOIN FETCH para evitar N+1 al mapear.
     */
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<AppointmentResponseDTO> getManualPendingAppointments(Long companyId) {
        // Necesitamos la Company entity para la query repo (evitar cross-tenant leak con company.id comparación directa)
        // Obtenemos via appointmentRepository.findById del primer resultado ó vía una query directo a company.
        // Usamos findManualPendingByCompany que espera Company entity — delegamos la búsqueda via un fake Company
        // con solo el id para el filtro JPQL (Hibernate resuelve por id en el WHERE a.company = :company).
        // R-04: el filtro garantiza que solo se devuelven turnos de esta company.
        com.vinda.vinda.model.entity.Company companyRef = new com.vinda.vinda.model.entity.Company();
        companyRef.setId(companyId);

        return appointmentRepository.findManualPendingByCompany(companyRef)
                .stream()
                .map(appointmentMapper::toDTO)
                .collect(java.util.stream.Collectors.toList());
    }

    private java.math.BigDecimal computeDepositSnapshot(Appointment appointment) {
        com.vinda.vinda.model.entity.Service svc = appointment.getService();
        if (svc == null || !Boolean.TRUE.equals(svc.getDepositRequired())) {
            return null;
        }
        com.vinda.vinda.model.enums.DepositMode mode = svc.getDepositMode();
        if (mode == com.vinda.vinda.model.enums.DepositMode.PERCENT) {
            // Base para cálculo de seña: snapshot del turno o precio ARS activo del servicio.
            // ARS es la moneda de referencia para MP Argentina (currencyId="ARS").
            java.math.BigDecimal basePrice = appointment.getPriceAtBooking() != null
                    ? appointment.getPriceAtBooking()
                    : svc.getPriceFor("ARS").orElse(null);
            if (basePrice == null || svc.getDepositPercent() == null) {
                return null;
            }
            // HALF_UP: rounding estándar para montos monetarios cobrados al cliente.
            return basePrice.multiply(svc.getDepositPercent())
                    .divide(new java.math.BigDecimal("100"), 2, java.math.RoundingMode.HALF_UP);
        } else if (mode == com.vinda.vinda.model.enums.DepositMode.FIXED) {
            return svc.getDepositAmount(); // Monto fijo ya definido, no se recalcula
        }
        // null mode + depositRequired=true → cobra precio completo (legacy), no hay snapshot de seña parcial
        return null;
    }
}
