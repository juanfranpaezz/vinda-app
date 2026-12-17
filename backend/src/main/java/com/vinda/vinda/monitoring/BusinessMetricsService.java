package com.vinda.vinda.monitoring;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * Servicio centralizado para métricas de negocio (Business Metrics).
 * 
 * Este servicio proporciona un punto único para registrar métricas de negocio
 * que son específicas de la aplicación VINDA. Todas las métricas usan el prefijo
 * "vinda" para facilitar su identificación en Prometheus/Grafana.
 * 
 * Tipos de métricas:
 * - Counter: contadores monotónicos (ej: total de turnos creados)
 * - Gauge: valores que suben/bajan (ej: usuarios activos)
 * - Timer: duración de operaciones (ej: tiempo de creación de turno)
 * - DistributionSummary: distribuciones (ej: tamaño de notificaciones)
 * 
 * @author VINDA Team
 */
@Slf4j
@Service
public class BusinessMetricsService {

    private final MeterRegistry meterRegistry;
    
    // ============================================================
    // COUNTERS: Contadores monotónicos de eventos de negocio
    // ============================================================
    
    private final Counter appointmentsCreated;
    private final Counter appointmentsCancelled;
    private final Counter appointmentsCompleted;
    private final Counter appointmentsFailed;
    
    private final Counter notificationsSent;
    private final Counter notificationsFailed;
    
    private final Counter userRegistrations;
    private final Counter userLogins;
    private final Counter userLoginsFailed;
    
    private final Counter invitationsSent;
    private final Counter invitationsAccepted;
    private final Counter invitationsRejected;
    
    // ============================================================
    // TIMERS: Duración de operaciones críticas
    // ============================================================
    
    private final Timer appointmentCreationTime;
    private final Timer notificationSendTime;
    private final Timer availabilityCheckTime;

    public BusinessMetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        
        // Inicializar counters de turnos (appointments)
        this.appointmentsCreated = Counter.builder("vinda.appointments.created")
                .description("Total de turnos creados")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.appointmentsCancelled = Counter.builder("vinda.appointments.cancelled")
                .description("Total de turnos cancelados")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.appointmentsCompleted = Counter.builder("vinda.appointments.completed")
                .description("Total de turnos completados")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.appointmentsFailed = Counter.builder("vinda.appointments.failed")
                .description("Total de fallos al crear/procesar turnos")
                .tag("type", "business")
                .register(meterRegistry);
        
        // Inicializar counters de notificaciones
        this.notificationsSent = Counter.builder("vinda.notifications.sent")
                .description("Total de notificaciones enviadas")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.notificationsFailed = Counter.builder("vinda.notifications.failed")
                .description("Total de fallos al enviar notificaciones")
                .tag("type", "business")
                .register(meterRegistry);
        
        // Inicializar counters de usuarios
        this.userRegistrations = Counter.builder("vinda.users.registrations")
                .description("Total de registros de usuarios")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.userLogins = Counter.builder("vinda.users.logins")
                .description("Total de logins exitosos")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.userLoginsFailed = Counter.builder("vinda.users.logins.failed")
                .description("Total de logins fallidos")
                .tag("type", "business")
                .register(meterRegistry);
        
        // Inicializar counters de invitaciones
        this.invitationsSent = Counter.builder("vinda.invitations.sent")
                .description("Total de invitaciones enviadas")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.invitationsAccepted = Counter.builder("vinda.invitations.accepted")
                .description("Total de invitaciones aceptadas")
                .tag("type", "business")
                .register(meterRegistry);
                
        this.invitationsRejected = Counter.builder("vinda.invitations.rejected")
                .description("Total de invitaciones rechazadas")
                .tag("type", "business")
                .register(meterRegistry);
        
        // Inicializar timers
        this.appointmentCreationTime = Timer.builder("vinda.appointments.creation.time")
                .description("Tiempo de creación de turnos")
                .tag("type", "performance")
                .register(meterRegistry);
                
        this.notificationSendTime = Timer.builder("vinda.notifications.send.time")
                .description("Tiempo de envío de notificaciones")
                .tag("type", "performance")
                .register(meterRegistry);
                
        this.availabilityCheckTime = Timer.builder("vinda.availability.check.time")
                .description("Tiempo de verificación de disponibilidad")
                .tag("type", "performance")
                .register(meterRegistry);
    }

    // ============================================================
    // MÉTODOS PÚBLICOS: Registrar eventos de negocio
    // ============================================================
    
    /**
     * Registra la creación exitosa de un turno.
     * @param professionalRole Rol del profesional (ej: "PSYCHOLOGIST", "DENTIST")
     */
    public void recordAppointmentCreated(String professionalRole) {
        appointmentsCreated.increment();
        log.debug("Metric recorded: appointment created for role {}", professionalRole);
    }
    
    /**
     * Registra la cancelación de un turno.
     * @param reason Razón de cancelación
     */
    public void recordAppointmentCancelled(String reason) {
        appointmentsCancelled.increment();
        log.debug("Metric recorded: appointment cancelled, reason: {}", reason);
    }
    
    /**
     * Registra la finalización exitosa de un turno.
     */
    public void recordAppointmentCompleted() {
        appointmentsCompleted.increment();
        log.debug("Metric recorded: appointment completed");
    }
    
    /**
     * Registra un fallo al crear/procesar un turno.
     * @param errorType Tipo de error
     */
    public void recordAppointmentFailed(String errorType) {
        appointmentsFailed.increment();
        log.warn("Metric recorded: appointment failed, error type: {}", errorType);
    }
    
    /**
     * Registra el envío exitoso de una notificación.
     * @param notificationType Tipo de notificación (ej: "APPOINTMENT_REMINDER")
     */
    public void recordNotificationSent(String notificationType) {
        notificationsSent.increment();
        log.debug("Metric recorded: notification sent, type: {}", notificationType);
    }
    
    /**
     * Registra un fallo al enviar una notificación.
     * @param notificationType Tipo de notificación
     */
    public void recordNotificationFailed(String notificationType) {
        notificationsFailed.increment();
        log.warn("Metric recorded: notification failed, type: {}", notificationType);
    }
    
    /**
     * Registra un nuevo registro de usuario.
     * @param userRole Rol del usuario (ej: "PROFESSIONAL", "CLIENT")
     */
    public void recordUserRegistration(String userRole) {
        userRegistrations.increment();
        log.info("Metric recorded: user registration, role: {}", userRole);
    }
    
    /**
     * Registra un login exitoso.
     * @param userEmail Email del usuario (hasheado para privacidad)
     */
    public void recordUserLogin(String userEmail) {
        userLogins.increment();
        log.debug("Metric recorded: user login successful");
    }
    
    /**
     * Registra un login fallido.
     * @param reason Razón del fallo
     */
    public void recordUserLoginFailed(String reason) {
        userLoginsFailed.increment();
        log.warn("Metric recorded: user login failed, reason: {}", reason);
    }
    
    /**
     * Registra el envío de una invitación.
     */
    public void recordInvitationSent() {
        invitationsSent.increment();
        log.debug("Metric recorded: invitation sent");
    }
    
    /**
     * Registra la aceptación de una invitación.
     */
    public void recordInvitationAccepted() {
        invitationsAccepted.increment();
        log.info("Metric recorded: invitation accepted");
    }
    
    /**
     * Registra el rechazo de una invitación.
     */
    public void recordInvitationRejected() {
        invitationsRejected.increment();
        log.info("Metric recorded: invitation rejected");
    }
    
    /**
     * Registra el tiempo de creación de un turno.
     * @param durationMs Duración en milisegundos
     */
    public void recordAppointmentCreationTime(long durationMs) {
        appointmentCreationTime.record(durationMs, TimeUnit.MILLISECONDS);
        log.debug("Metric recorded: appointment creation time {}ms", durationMs);
    }
    
    /**
     * Registra el tiempo de envío de una notificación.
     * @param durationMs Duración en milisegundos
     */
    public void recordNotificationSendTime(long durationMs) {
        notificationSendTime.record(durationMs, TimeUnit.MILLISECONDS);
        log.debug("Metric recorded: notification send time {}ms", durationMs);
    }
    
    /**
     * Registra el tiempo de verificación de disponibilidad.
     * @param durationMs Duración en milisegundos
     */
    public void recordAvailabilityCheckTime(long durationMs) {
        availabilityCheckTime.record(durationMs, TimeUnit.MILLISECONDS);
        log.debug("Metric recorded: availability check time {}ms", durationMs);
    }
    
    /**
     * Registra un gauge personalizado (valor que sube/baja).
     * Útil para métricas dinámicas como "usuarios activos ahora".
     * 
     * @param name Nombre de la métrica
     * @param value Valor actual
     */
    public void recordGauge(String name, Number value) {
        meterRegistry.gauge("vinda." + name, value);
        log.debug("Metric recorded: gauge {} = {}", name, value);
    }
}

