package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.InvitationStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Entidad de invitación para ser profesional en una empresa.
 * 
 * Ciclo de vida:
 * 1. Owner envía invitación (PENDING)
 * 2. Usuario recibe notificación en tiempo real vía WebSocket
 * 3. Usuario acepta -> ACCEPTED (crear ProfessionalProfile + roles)
 *    O usuario rechaza -> REJECTED
 *    O vence el plazo -> EXPIRED (job programado o validación)
 *    O owner cancela -> CANCELLED
 * 
 * Validaciones importantes:
 * - Email debe existir en el sistema
 * - Usuario no debe estar ya en la empresa
 * - Usuario no debe tener invitación PENDING para la misma empresa
 * - Invitación debe estar en estado PENDING al aceptar/rechazar
 * - Invitación no debe haber expirado al aceptar
 * 
 * Aplica Single Responsibility Principle - solo maneja datos de invitación.
 */
@Entity
@Table(name = "professional_invitations",
       uniqueConstraints = {
           @UniqueConstraint(columnNames = {"invitee_email", "company_id", "status"},
                           name = "uk_email_company_status")
       },
       indexes = {
           @Index(name = "idx_invitation_inviter", columnList = "inviter_id"),
           @Index(name = "idx_invitation_invitee_email", columnList = "invitee_email"),
           @Index(name = "idx_invitation_company", columnList = "company_id"),
           @Index(name = "idx_invitation_status", columnList = "status"),
           @Index(name = "idx_invitation_expires_at", columnList = "expires_at"),
           @Index(name = "idx_invitation_invitee_pending", columnList = "invitee_email,status")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"inviter", "company"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalInvitation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Usuario que envía la invitación (debe ser OWNER de la empresa).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inviter_id", nullable = false)
    private UserAccount inviter;

    /**
     * Email del usuario invitado.
     * Debe existir en la tabla user_accounts.
     * Se usa email en lugar de FK para permitir validación más flexible.
     */
    @Column(name = "invitee_email", nullable = false, length = 255)
    private String inviteeEmail;

    /**
     * Empresa a la que se invita al profesional.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Estado de la invitación.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private InvitationStatus status = InvitationStatus.PENDING;

    /**
     * Mensaje personalizado del owner (opcional).
     */
    @Column(columnDefinition = "TEXT")
    private String message;

    /**
     * Fecha y hora de expiración de la invitación.
     * Configurable mediante application.properties (ej: 7 días desde creación).
     */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /**
     * Fecha y hora en que el usuario respondió (aceptó o rechazó).
     * Null si aún está PENDING.
     */
    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    /**
     * Rol objetivo de esta invitación: PROFESSIONAL o SUPERVISOR (legacy single-role, pre-multi-role).
     *
     * DEPRECATED — usar targetRoles. Mantenido para retrocompatibilidad con invitaciones
     * existentes que solo tienen este campo. Al leer, si targetRoles es null, se hace
     * fallback a este campo (ver getEffectiveRoles() helper).
     *
     * Q2=B (selector de rol en modal) + Q-SUP-C=A (una persona puede tener ambos roles).
     * Default PROFESSIONAL para retrocompatibilidad con invitaciones existentes que no tenían este campo.
     * JPA ddl-auto=update agrega la columna target_role automáticamente al arrancar.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "target_role", nullable = false, length = 32)
    @Builder.Default
    private UserRole targetRole = UserRole.PROFESSIONAL;

    /**
     * Roles objetivo de esta invitación almacenados como JSON array (ej: ["PROFESSIONAL","SUPERVISOR"]).
     *
     * Multi-role support: el owner puede invitar a alguien como Profesional + Supervisor
     * simultáneamente (caso de uso: asistente de Laura que atiende clientes Y gestiona el negocio).
     *
     * Patrón JSON igual a serviceIds — usa TEXT column para evitar tabla @ElementCollection.
     * Nulo para invitaciones legacy (usar fallback a targetRole en getEffectiveRoles()).
     *
     * Contrato cruzado con ProfessionalInvitationServiceImpl.acceptInvitation():
     * cada rol en este array genera 1 UserRoleAssignment + 1 PCA entry.
     */
    @Column(name = "target_roles", columnDefinition = "TEXT")
    private String targetRoles;

    /**
     * Define si el profesional permite gestión completa de horarios por la empresa.
     * - NULL: Aún no respondió la invitación
     * - TRUE: Permite que la empresa gestione horarios sin aprobación
     * - FALSE: Requiere aprobación para cada cambio de horario
     * 
     * Este valor se usa al aceptar la invitación para crear ProfessionalSchedulePermission.
     */
    @Column(name = "allows_schedule_management")
    private Boolean allowsScheduleManagement;

    /**
     * ✅ V17: IDs de los servicios que el owner quiere asignar al profesional al aceptar la invitación.
     * Se almacena como JSON array de Longs.
     * Si está vacío y professionalWillSelectServices es false, no se asignan servicios.
     */
    @Column(name = "service_ids", columnDefinition = "TEXT")
    private String serviceIds;

    /**
     * ✅ V17: Si true, indica que el profesional deberá seleccionar sus propios servicios al aceptar la invitación.
     * Si false y serviceIds está vacío, no se asignan servicios.
     */
    @Column(name = "professional_will_select_services")
    private Boolean professionalWillSelectServices;

    /**
     * Token único cripto-seguro (UUID v4 / SecureRandom — 128 bits de entropía) que
     * acompaña al CTA del email "Crear cuenta en VINDA" (Caso B).
     *
     * Frente seguridad 1 (entropy): UUID.randomUUID() = SecureRandom — 122 bits efectivos
     *   de entropía → enumeración por fuerza bruta es computacionalmente inviable (frente 11
     *   adicional limita la ventana via rate limit del endpoint /invitation-verify).
     * Frente 2 (single-use): se marca tokenUsedAt al consumir; el race se cubre con @Version
     *   optimistic lock (intento simultáneo lanza OptimisticLockException, solo 1 gana).
     * Frente 3 (time-bound): comparte expiresAt con la invitación — un token expirado
     *   nunca se valida server-side.
     * Frente 4 (tenant isolation): el token está atado a esta fila → companyId queda
     *   determinado server-side, el cliente NO elige companyId arriba del token.
     * Frente 5 (enumeration): el endpoint de verify devuelve 410 Gone genérico sin
     *   distinguir "no existe" vs "usado" vs "expirado" vs "revocado".
     * Frente 6 (replay): single-use + el primer registro lo gasta + auto-accept del
     *   invitation cierra el flujo.
     * Frente 9 (leak): no se loguea el token completo en logs (PiiMaskUtil.maskToken).
     * Frente 12 (cambio post-invitación): si el owner cancela/reenvía, el token se
     *   regenera al crear una nueva invitación PENDING.
     *
     * Indexado para lookup O(log n) por token en /invitation-verify (hot path).
     * Nullable: invitaciones legacy creadas antes del rollout no lo tienen — fallback
     *   al flow normal verify-email.
     */
    @Column(name = "unique_token", length = 36, unique = true)
    private String uniqueToken;

    /**
     * Timestamp del consumo del token (registro exitoso usando este token).
     * Null mientras el token sigue válido; setea al momento del register-with-invitation.
     *
     * Frente 2 (single-use): junto con @Version garantiza que el token solo se puede
     *   usar 1 vez. Si llega un segundo intento, el SELECT verá tokenUsedAt != null
     *   y rechazará con 410 Gone.
     */
    @Column(name = "token_used_at")
    private LocalDateTime tokenUsedAt;

    /**
     * Optimistic locking version field — Hibernate la incrementa en cada UPDATE.
     * Si 2 transacciones leen la misma fila e intentan UPDATE simultáneo, la segunda
     * recibe OptimisticLockException porque la version cambió debajo.
     *
     * Frente 2 (race condition single-use): sin esto, 2 requests simultáneos podrían
     *   ambos leer tokenUsedAt=null, ambos crear cuenta, ambos marcar usedAt → 2 users
     *   con la misma invitación aceptada. Con @Version: solo el primer commit gana,
     *   el segundo aborta con excepción → frontend ve 409/410.
     *
     * Default 0L para invitaciones legacy en DB sin esta columna; Hibernate la mantiene
     *   desde el primer save.
     */
    @jakarta.persistence.Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Devuelve la lista efectiva de roles de esta invitación.
     *
     * Lógica de fallback para retrocompatibilidad:
     * - Si targetRoles tiene valor → deserializar y retornar.
     * - Si targetRoles es null (invitación legacy) → retornar [targetRole].
     *
     * Consumido por ProfessionalInvitationServiceImpl.acceptInvitation() y
     * ProfessionalInvitationStrategy para generar copy multi-rol.
     *
     * @throws com.fasterxml.jackson.core.JsonProcessingException si el JSON está malformado
     *         (no debería ocurrir en producción — el servicio serializa antes de guardar)
     */
    public List<UserRole> getEffectiveRoles() {
        if (targetRoles != null && !targetRoles.isBlank()) {
            try {
                com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                List<String> roleNames = mapper.readValue(targetRoles,
                        new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
                return roleNames.stream()
                        .map(UserRole::valueOf)
                        .collect(java.util.stream.Collectors.toList());
            } catch (Exception e) {
                // JSON malformado: fallback seguro al campo legacy
                return targetRole != null
                        ? java.util.List.of(targetRole)
                        : java.util.List.of(UserRole.PROFESSIONAL);
            }
        }
        // Legacy: invitación sin targetRoles → usar targetRole
        return targetRole != null
                ? java.util.List.of(targetRole)
                : java.util.List.of(UserRole.PROFESSIONAL);
    }

    /**
     * Método helper para aceptar la invitación.
     */
    public void accept() {
        this.status = InvitationStatus.ACCEPTED;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.respondedAt = TimezoneUtils.nowDateTimeFallback();
    }

    /**
     * Método helper para rechazar la invitación.
     */
    public void reject() {
        this.status = InvitationStatus.REJECTED;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.respondedAt = TimezoneUtils.nowDateTimeFallback();
    }

    /**
     * Método helper para cancelar la invitación (por el owner).
     */
    public void cancel() {
        this.status = InvitationStatus.CANCELLED;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.respondedAt = TimezoneUtils.nowDateTimeFallback();
    }

    /**
     * Método helper para verificar si ha expirado.
     */
    public boolean isExpired() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return expiresAt != null && TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt);
    }

    /**
     * Método helper para verificar si está en estado pendiente y no ha expirado.
     */
    public boolean canBeAccepted() {
        return status == InvitationStatus.PENDING && !isExpired();
    }
}
