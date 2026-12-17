package com.vinda.vinda.listener;

import com.vinda.vinda.event.UserRegisteredEvent;
import com.vinda.vinda.model.entity.ProfessionalInvitation;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.InvitationStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.ProfessionalInvitationRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Listener post-registro de usuario.
 *
 * Aplica Observer Pattern + Separation of Concerns (mismo patrón que AppointmentEventListener):
 * la lógica de "detectar invitaciones PENDING y crear notificaciones in-app" se ejecuta
 * DESPUÉS del commit de la transacción de registro, en un hilo separado.
 *
 * Por qué AFTER_COMMIT (incidente 2026-05-16 producción):
 *   El flujo "Caso B" (invitar a alguien sin cuenta VINDA) creaba la invitación PENDING +
 *   mandaba email correctamente. Cuando el invitado se registraba, UnifiedRegisterServiceImpl
 *   llamaba a detectAndNotifyPendingInvitations DENTRO de su propia @Transactional. El
 *   createAndSendNotification subyacente (REQUIRES_NEW) hacía INSERT INTO notifications con
 *   FK al user_accounts recién creado pero NO commiteado todavía. MySQL tomaba shared lock
 *   sobre la fila padre. Resultado: inner espera outer → outer espera retorno del inner →
 *   deadlock circular → "Lock wait timeout exceeded; try restarting transaction" a los 50s.
 *
 *   Síntoma observado por el owner: la invitación queda PENDING en /mi-equipo, el invitado
 *   se registra pero nunca ve la notificación in-app para aceptar.
 *
 * Por qué reload del UserAccount aquí:
 *   El listener corre en otro hilo + tras commit. La instancia UserAccount del publisher
 *   está detached. Recargamos por ID dentro del EntityManager de este thread.
 *
 * Multi-tenant note: findByInviteeEmailAndStatus es cross-tenant (correcto: el email
 * pertenece al invitee, no a una company puntual). Un usuario puede tener invitaciones
 * de N empresas distintas — todas se materializan como notificaciones independientes.
 *
 * Fallo silencioso: si la creación de notificación falla, el registro ya está commiteado;
 * la notificación es secundaria y nunca debe revertir el registro.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserRegisteredEventListener {

    private final UserAccountRepository userAccountRepository;
    private final ProfessionalInvitationRepository professionalInvitationRepository;
    private final RealTimeNotificationService realTimeNotificationService;

    /**
     * AFTER_COMMIT + @Async: garantiza que el user_account ya está visible en DB cuando
     * arranca el listener (sin esto: deadlock por FK a fila padre uncommitted — ver Javadoc
     * de la clase). El segundo @Async hace que el trabajo corra en otro hilo y no bloquee
     * el HTTP response del registro.
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleUserRegistered(UserRegisteredEvent event) {
        Long userId = event.getUserId();

        // Reload dentro del EntityManager de este thread — la instancia del publisher
        // está detached y puede tener proxies Hibernate inicializables sólo en su sesión original.
        UserAccount user = userAccountRepository.findById(userId).orElse(null);
        if (user == null) {
            log.warn("[Caso B] UserAccount id={} no encontrado post-commit — skipping invitation detection",
                    userId);
            return;
        }

        try {
            List<ProfessionalInvitation> pendingInvitations =
                    professionalInvitationRepository.findByInviteeEmailAndStatus(
                            user.getEmail(), InvitationStatus.PENDING);

            if (pendingInvitations.isEmpty()) {
                return; // Camino común: no hay invitaciones pendientes
            }

            log.info("[Caso B] Found {} pending invitation(s) for newly registered user {}",
                    pendingInvitations.size(), PiiMaskUtil.maskEmail(user.getEmail()));

            for (ProfessionalInvitation invitation : pendingInvitations) {
                try {
                    // Skip expired — no se pueden aceptar de todas formas
                    if (invitation.isExpired()) {
                        log.debug("[Caso B] Skipping expired invitation id={} for user {}",
                                invitation.getId(), PiiMaskUtil.maskEmail(user.getEmail()));
                        continue;
                    }

                    Map<String, Object> notificationData = new HashMap<>();
                    notificationData.put("invitationId", invitation.getId());
                    notificationData.put("companyId", invitation.getCompany().getId());
                    notificationData.put("companyName", invitation.getCompany().getName());
                    notificationData.put("inviterName", invitation.getInviter().getEmail());
                    // Contrato F2-BE-2: ProfessionalInvitationStrategy lee "role" para el copy
                    notificationData.put("role", invitation.getTargetRole().name());

                    realTimeNotificationService.createAndSendNotification(
                            user, NotificationType.PROFESSIONAL_INVITATION, notificationData);

                    log.info("[Caso B] Created invitation notification id={} for newly registered user {}",
                            invitation.getId(), PiiMaskUtil.maskEmail(user.getEmail()));
                } catch (Exception e) {
                    // Per-invitation failure no debe abortar el loop — otras invitaciones pueden ser exitosas
                    log.error("[Caso B] Failed to create notification for invitation id={}: {}",
                            invitation.getId(), e.getMessage());
                }
            }
        } catch (Exception e) {
            // No propagar — el registro ya commiteó; la notificación es secundaria
            log.error("[Caso B] Error detecting pending invitations for {}: {}",
                    PiiMaskUtil.maskEmail(user.getEmail()), e.getMessage());
        }
    }
}
