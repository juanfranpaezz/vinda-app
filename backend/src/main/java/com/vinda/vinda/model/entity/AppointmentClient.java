package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.PaymentMethod;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad que representa la relación M:N entre Appointments y Clients.
 * 
 * Permite turnos con capacidad múltiple:
 * - Un appointment puede tener múltiples clientes (ej: clase grupal)
 * - Un cliente puede estar en múltiples appointments
 * 
 * Casos de uso:
 * 1. Consulta individual: 1 appointment → 1 cliente
 * 2. Clase grupal: 1 appointment → 15 clientes
 * 3. Taller: 1 appointment → 10 clientes
 * 
 * La tabla appointments mantiene el contador current_participants
 * que se actualiza automáticamente via triggers.
 * 
 * Aplica Single Responsibility Principle - solo representa la participación.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Entity
@Table(name = "appointment_clients",
       indexes = {
           @Index(name = "idx_appt_client_appointment", columnList = "appointment_id"),
           @Index(name = "idx_appt_client_client", columnList = "client_id"),
           @Index(name = "idx_appt_client_walkin", columnList = "walk_in_client_id"),
           @Index(name = "idx_appt_client_joined", columnList = "appointment_id,joined_at")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"appointment", "client"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppointmentClient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Appointment (turno) al que pertenece el cliente.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", nullable = false)
    private Appointment appointment;

    /**
     * Cliente registrado participante del turno.
     * Nullable desde POST-05: puede ser null si el participante es un walk-in.
     * Exactamente uno de client o walkInClient debe tener valor.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id")
    private ClientProfile client;

    /**
     * Cliente walk-in (sin cuenta VINDA) participante del turno.
     * Nullable: solo tiene valor cuando el participante es un walk-in.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "walk_in_client_id")
    private WalkInClient walkInClient;

    /**
     * Fecha y hora en que el cliente se registró en el turno.
     * Útil para auditoría y orden de llegada en caso de lista de espera.
     */
    @CreationTimestamp
    @Column(name = "joined_at", nullable = false, updatable = false)
    private LocalDateTime joinedAt;

    /**
     * Notas específicas del cliente para este turno.
     * Ejemplo: "Silla de ruedas", "Primera vez", "Alergia a X"
     */
    @Column(columnDefinition = "TEXT")
    private String notes;

    /**
     * Método de pago usado por este participante para este turno.
     * NULL = legacy o pago estándar no especificado.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 25)
    private PaymentMethod paymentMethod;

    /**
     * Helper: Obtiene el ID del appointment sin cargar la entidad completa.
     */
    public Long getAppointmentId() {
        return appointment != null ? appointment.getId() : null;
    }

    /**
     * Helper: Obtiene el ID del cliente sin cargar la entidad completa.
     */
    public Long getClientId() {
        return client != null ? client.getId() : null;
    }

    public boolean isWalkIn() {
        return walkInClient != null;
    }

    public String getParticipantName() {
        if (client != null) return client.getFullName();
        if (walkInClient != null) return walkInClient.getFullName();
        return null;
    }

    public String getParticipantEmail() {
        if (client != null && client.getUserAccount() != null) {
            return client.getUserAccount().getEmail();
        }
        if (walkInClient != null) return walkInClient.getEmail();
        return null;
    }

    public String getParticipantPhone() {
        if (client != null) return client.getPhone();
        if (walkInClient != null) return walkInClient.getPhone();
        return null;
    }

    public Long getWalkInClientId() {
        return walkInClient != null ? walkInClient.getId() : null;
    }
}

