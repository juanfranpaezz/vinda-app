package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Configuración de chat por empresa (relación 1:1 con Company).
 *
 * Controla:
 * - Si el chat está habilitado para la empresa
 * - Si los profesionales pueden acceder al chat de sus sucursales
 * - Si el cliente ve quién le escribe (modo anónimo vs. nombrado)
 * - Horario de atención del chat
 */
@Entity
@Table(name = "chat_configs",
       indexes = {
           @Index(name = "idx_chat_config_company", columnList = "company_id")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false, unique = true)
    private Company company;

    /**
     * Si FALSE, el botón "Contactar" no aparece en el perfil público
     * y no se pueden crear nuevas salas de chat.
     */
    @Column(name = "chat_enabled", nullable = false)
    @Builder.Default
    private Boolean chatEnabled = true;

    /**
     * Si TRUE, los profesionales asignados a la sucursal pueden ver y responder
     * los chats de esa sucursal. Si FALSE, solo owner/supervisor.
     */
    @Column(name = "professional_chat_access", nullable = false)
    @Builder.Default
    private Boolean professionalChatAccess = false;

    /**
     * Si TRUE, los mensajes enviados por el staff (owner/supervisor/profesional)
     * muestran "Equipo de [sucursal]" en vez del nombre real.
     * Cambiar este toggle afecta mensajes futuros (no retroactivo).
     */
    @Column(name = "anonymous_mode", nullable = false)
    @Builder.Default
    private Boolean anonymousMode = false;

    /**
     * Si TRUE, el chat solo está disponible dentro del horario configurado.
     * Fuera de horario se muestra un mensaje informativo.
     */
    @Column(name = "business_hours_only", nullable = false)
    @Builder.Default
    private Boolean businessHoursOnly = false;

    @Column(name = "business_hours_start")
    @Builder.Default
    private LocalTime businessHoursStart = LocalTime.of(9, 0);

    @Column(name = "business_hours_end")
    @Builder.Default
    private LocalTime businessHoursEnd = LocalTime.of(18, 0);

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public boolean isWithinBusinessHours() {
        return isWithinBusinessHours(null);
    }

    public boolean isWithinBusinessHours(String timezone) {
        if (!Boolean.TRUE.equals(businessHoursOnly)) return true;
        ZoneId zone = ZoneId.of("America/Argentina/Buenos_Aires");
        if (timezone != null && !timezone.isBlank()) {
            try { zone = ZoneId.of(timezone); } catch (Exception ignored) { }
        }
        LocalTime now = ZonedDateTime.now(zone).toLocalTime();
        return !now.isBefore(businessHoursStart) && !now.isAfter(businessHoursEnd);
    }
}
