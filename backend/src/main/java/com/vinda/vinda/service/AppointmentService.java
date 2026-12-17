package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.MarkAppointmentPaymentRequestDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public interface AppointmentService {
    
    /**
     * Crea un appointment nuevo (arquitectura V1.0).
     * 
     * @param professional Profesional (opcional, puede ser null)
     * @param client Cliente que reserva
     * @param service Servicio a reservar (define duración y capacidad)
     * @param startAt Fecha/hora de inicio
     * @param endAt Fecha/hora de fin
     * @param status Estado inicial (AVAILABLE, CONFIRMED, PENDING_APPROVAL)
     * @param modality Modalidad (presencial, virtual)
     * @param createdByRole Rol que crea el turno
     * @return AppointmentResponseDTO
     */
    AppointmentResponseDTO createAppointment(ProfessionalProfile professional,
                                             ClientProfile client,
                                             Service service,
                                             LocalDateTime startAt,
                                             LocalDateTime endAt,
                                             AppointmentStatus status,
                                             AppointmentModality modality,
                                             AppointmentActor createdByRole);
    
    AppointmentResponseDTO rescheduleAppointment(Long appointmentId,
                                                LocalDateTime newStartAt,
                                                LocalDateTime newEndAt,
                                                AppointmentModality newModality,
                                                AppointmentActor rescheduledBy);
    
    AppointmentResponseDTO confirmAppointment(Long appointmentId);
    
    /**
     * Cancela un appointment y verifica si debe sumar strike.
     * Si el cliente cancela fuera de tiempo, se agrega un strike automáticamente.
     * 
     * @param appointmentId ID del turno
     * @param cancellationReason Razón de cancelación
     * @param cancelledBy Rol que cancela (CLIENT, PROFESSIONAL, OWNER)
     * @return AppointmentResponseDTO
     */
    AppointmentResponseDTO cancelAppointment(Long appointmentId,
                                           String cancellationReason,
                                           AppointmentActor cancelledBy);
    
    /**
     * Cliente se une a un appointment grupal (capacidad > 1).
     * Verifica capacidad disponible y strikes del cliente.
     * 
     * @param appointmentId ID del turno
     * @param client Cliente que se une
     * @return AppointmentResponseDTO actualizado
     * @throws IllegalStateException si capacidad llena o cliente con strikes
     */
    AppointmentResponseDTO joinAppointment(Long appointmentId, ClientProfile client);

    /**
     * joinAppointment con método de pago explícito.
     * Si paymentMethod es CREDIT se consumen créditos. Se valida booking mode.
     */
    AppointmentResponseDTO joinAppointment(Long appointmentId, ClientProfile client,
                                           com.vinda.vinda.model.enums.PaymentMethod paymentMethod);

    /**
     * Versión extendida de joinAppointment para reservas en nombre de un familiar.
     * Registra quién reservó (bookedByUser) y para quién (bookedForFamilyMember).
     *
     * @param appointmentId          ID del turno
     * @param client                 ClientProfile del usuario que hace la reserva
     * @param bookedByUser           UserAccount del usuario que hace la reserva
     * @param bookedForFamilyMember  FamilyMember para quien se reserva (null = para sí mismo)
     */
    AppointmentResponseDTO joinAppointment(Long appointmentId, ClientProfile client,
                                           com.vinda.vinda.model.entity.UserAccount bookedByUser,
                                           com.vinda.vinda.model.entity.FamilyMember bookedForFamilyMember);
    
    /**
     * Cliente abandona un appointment grupal.
     * Decrementa el contador de participantes.
     * 
     * @param appointmentId ID del turno
     * @param client Cliente que abandona
     * @return AppointmentResponseDTO actualizado
     */
    AppointmentResponseDTO leaveAppointment(Long appointmentId, ClientProfile client);
    
    /**
     * Obtiene la cantidad actual de participantes en un appointment.
     * 
     * @param appointmentId ID del turno
     * @return Cantidad de participantes actuales
     */
    int getCurrentParticipants(Long appointmentId);
    
    /**
     * Verifica si un appointment tiene capacidad disponible.
     * 
     * @param appointmentId ID del turno
     * @return TRUE si hay espacio disponible
     */
    boolean hasAvailableCapacity(Long appointmentId);
    
    Appointment findById(Long id);

    /**
     * Guarda un appointment modificado externamente y devuelve el DTO.
     * Útil para operaciones que modifican la entidad antes de persistir (ej: NO_SHOW).
     */
    AppointmentResponseDTO saveAndMap(Appointment appointment);

    /**
     * Actualiza el registro de pago manual del turno (PAGO-01).
     * El caller debe validar permisos (owner o profesional del turno).
     */
    AppointmentResponseDTO updatePayment(Long appointmentId, MarkAppointmentPaymentRequestDTO dto,
                                         com.vinda.vinda.model.entity.Company company);

    List<AppointmentResponseDTO> getAppointmentsByProfessionalAndDate(ProfessionalProfile professional, 
                                                                     LocalDate date);
    
    Page<AppointmentResponseDTO> getAppointmentsByProfessionalAndDate(ProfessionalProfile professional, 
                                                                      LocalDate date,
                                                                      Pageable pageable);
    
    /**
     * Obtiene appointments del profesional en un rango de fechas (arquitectura simplificada).
     * 
     * @param professional Profesional
     * @param startDate Fecha de inicio (inclusive)
     * @param endDate Fecha de fin (inclusive)
     * @param status Filtro opcional por estado (ej: "AVAILABLE", "CONFIRMED")
     * @param pageable Paginación
     * @return Page de appointments
     */
    Page<AppointmentResponseDTO> getAppointmentsByProfessionalAndDateRange(
            ProfessionalProfile professional, 
            LocalDate startDate, 
            LocalDate endDate,
            String status,
            Pageable pageable);
    
    /**
     * Obtiene appointments de un profesional filtrados por empresa y rango de fechas (V1.0).
     * Query crítico para multi-tenant - asegura que solo se vean los turnos de la empresa actual.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @param status Estado opcional (AVAILABLE, CONFIRMED, etc.)
     * @param pageable Paginación
     * @return Página de appointments
     */
    Page<AppointmentResponseDTO> getAppointmentsByProfessionalAndCompanyAndDateRange(
            ProfessionalProfile professional,
            com.vinda.vinda.model.entity.Company company,
            LocalDate startDate,
            LocalDate endDate,
            String status,
            Pageable pageable);
    
    Page<AppointmentResponseDTO> getAppointmentsByProfessional(ProfessionalProfile professional, 
                                                               Pageable pageable);
    
    List<AppointmentResponseDTO> getAppointmentsByPatient(ClientProfile client, 
                                                          LocalDateTime from, 
                                                          LocalDateTime to);
    
    Page<AppointmentResponseDTO> getAppointmentsByPatient(ClientProfile client, 
                                                          LocalDateTime from, 
                                                          LocalDateTime to,
                                                          Pageable pageable);
    
    AppointmentResponseDTO getAppointmentById(Long appointmentId, 
                                              ProfessionalProfile professional, 
                                              ClientProfile client);

    /**
     * Contenido iCalendar (.ics) del turno para el cliente participante.
     * Misma regla de acceso que {@link #getAppointmentById(Long, ProfessionalProfile, ClientProfile)} con client.
     */
    String buildClientAppointmentIcs(Long appointmentId, ClientProfile client);
    
    void validateNoOverlap(ProfessionalProfile professional, 
                           LocalDateTime startAt, 
                           LocalDateTime endAt, 
                           Long excludeAppointmentId);
    
    void validateTimeSlotInSchedule(ProfessionalProfile professional, 
                                   LocalDateTime startAt, 
                                   LocalDateTime endAt);

    /**
     * Obtiene los turnos confirmados de un cliente en un rango de fechas.
     * Usado para construir la agenda del cliente y detectar conflictos.
     * 
     * @param client Cliente
     * @param startDate Fecha de inicio
     * @param endDate Fecha de fin
     * @param status Estado de los turnos (ej: CONFIRMED)
     * @return Lista de appointments
     */
    List<Appointment> getClientAppointmentsByDateRange(
            ClientProfile client,
            LocalDate startDate,
            LocalDate endDate,
            AppointmentStatus status);

    /**
     * Busca un appointment AVAILABLE que coincida con los criterios especificados.
     * Usado para el flujo de reserva pública sin necesidad de tener el appointmentId.
     * 
     * @param serviceId ID del servicio
     * @param branchId ID de la sucursal
     * @param professionalId ID del profesional (puede ser null para auto-asignar)
     * @param date Fecha del turno
     * @param time Hora de inicio del turno
     * @return Appointment AVAILABLE que coincide, o null si no se encuentra
     */
    Appointment findAvailableAppointmentBySlot(
            Long serviceId,
            Long branchId,
            Long professionalId,
            LocalDate date,
            LocalTime time);

    /**
     * Obtiene todos los appointments reservados para un familiar específico.
     * Usado por el tutor para ver el calendario del familiar.
     *
     * @param familyMemberId ID del familiar
     * @param startDate      Inicio del rango
     * @param endDate        Fin del rango
     * @return Lista de AppointmentResponseDTO
     */
    List<AppointmentResponseDTO> getAppointmentsForFamilyMember(
            Long familyMemberId,
            LocalDate startDate,
            LocalDate endDate);

    /**
     * Devuelve los appointments reservados para un usuario que es el linkedUser de uno o más FamilyMember.
     *
     * @param linkedUser El usuario vinculado
     * @param startDate  Inicio del rango
     * @param endDate    Fin del rango
     * @return Lista de AppointmentResponseDTO
     */
    List<AppointmentResponseDTO> getAppointmentsForLinkedUser(
            UserAccount linkedUser,
            LocalDate startDate,
            LocalDate endDate);

    /**
     * Creates a dynamic appointment on-the-fly (dynamic slots mode).
     * Used by WalkIn flow and direct client booking in dynamic-slot companies.
     */
    AppointmentResponseDTO createDynamicAppointment(
            ProfessionalProfile professional,
            ClientProfile client,
            Service service,
            Branch branch,
            Room room,
            LocalDate date,
            LocalTime time,
            int bufferMinutes,
            AppointmentActor createdByRole);

    /**
     * Flujo Laura (V1.0): el owner/coordinador confirma manualmente un turno PENDING.
     * Transiciona PENDING (manualPendingConfirm=true) → CONFIRMED.
     * Solo el OWNER o SUPERVISOR de la empresa puede llamar a este método.
     *
     * @param appointmentId ID del turno en estado PENDING con manualPendingConfirm=true
     * @param companyId     companyId del caller para validación multi-tenant
     * @return AppointmentResponseDTO con status=CONFIRMED
     * @throws IllegalStateException si el turno no está en estado PENDING manual
     */
    AppointmentResponseDTO confirmManualAppointment(Long appointmentId, Long companyId);

    /**
     * FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): undo del confirm-manual dentro de ventana corta (5min).
     * Revierte CONFIRMED → PENDING+manualPendingConfirm=true si manualConfirmedAt está dentro
     * de la ventana. Pasada la ventana: IllegalStateException.
     *
     * NO toca el email send (trade-off V1.0 documentado en impl).
     *
     * @param appointmentId ID del turno CONFIRMED con manualConfirmedAt no-null
     * @param companyId     companyId del caller para validación multi-tenant
     * @return AppointmentResponseDTO con status=PENDING
     * @throws IllegalStateException si el turno no fue confirmado manual O si pasó la ventana
     */
    AppointmentResponseDTO unconfirmManualAppointment(Long appointmentId, Long companyId);

    /**
     * Flujo Laura (V1.0): lista de turnos PENDING esperando confirmación manual del coordinador.
     * Solo visible para OWNER/SUPERVISOR de la empresa (multi-tenant enforced).
     *
     * @param companyId ID de la empresa
     * @return Lista de turnos PENDING con manualPendingConfirm=true, ordenados por createdAt ASC
     */
    List<AppointmentResponseDTO> getManualPendingAppointments(Long companyId);
}

