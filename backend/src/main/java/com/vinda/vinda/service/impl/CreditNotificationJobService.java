package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.ClientCreditPackage;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.service.RealTimeNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Job diario que envía notificaciones de créditos bajos,
 * próximos a vencer, expirados y recordatorios de auto-renovación.
 * Se ejecuta después de expirePackages (1:15 AM).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreditNotificationJobService {

    private final CreditServiceImpl creditService;
    private final RealTimeNotificationService notificationService;
    private final ClientCreditPackageRepository clientCreditPackageRepository;

    private static final int AUTO_RENEW_REMINDER_DAYS = 3;

    @Scheduled(cron = "0 15 1 * * *", zone = "America/Argentina/Buenos_Aires")
    public void sendCreditNotifications() {
        notifyLowCredits();
        notifyExpiringCredits();
        notifyAutoRenewReminders();
    }

    private void notifyLowCredits() {
        List<ClientCreditPackage> lowCredit = creditService.getPackagesWithLowCredits();
        for (ClientCreditPackage ccp : lowCredit) {
            try {
                String companyName = ccp.getCompany() != null ? ccp.getCompany().getName() : "tu empresa";
                notificationService.createAndSendNotification(
                        ccp.getClient(),
                        NotificationType.CREDIT_LOW,
                        Map.of("remaining", ccp.getRemainingCredits(),
                               "companyName", companyName));
            } catch (Exception e) {
                log.warn("Error enviando notificación CREDIT_LOW para paquete {}: {}", ccp.getId(), e.getMessage());
            }
        }
        if (!lowCredit.isEmpty()) {
            log.info("CREDIT_LOW notifications sent: {}", lowCredit.size());
        }
    }

    private void notifyExpiringCredits() {
        List<ClientCreditPackage> expiringSoon = creditService.getPackagesExpiringIn(5);
        for (ClientCreditPackage ccp : expiringSoon) {
            try {
                String companyName = ccp.getCompany() != null ? ccp.getCompany().getName() : "tu empresa";
                notificationService.createAndSendNotification(
                        ccp.getClient(),
                        NotificationType.CREDIT_EXPIRING,
                        Map.of("companyName", companyName,
                               "expirationDate", ccp.getExpirationDate().toString()));
            } catch (Exception e) {
                log.warn("Error enviando notificación CREDIT_EXPIRING para paquete {}: {}", ccp.getId(), e.getMessage());
            }
        }
        if (!expiringSoon.isEmpty()) {
            log.info("CREDIT_EXPIRING notifications sent: {}", expiringSoon.size());
        }
    }

    /**
     * Envía recordatorios de auto-renovación 3 días antes del vencimiento.
     * MVP: no cobra automáticamente, solo recuerda al cliente que su paquete
     * vence y que tiene auto-renovación activada.
     */
    private void notifyAutoRenewReminders() {
        LocalDate targetDate = LocalDate.now().plusDays(AUTO_RENEW_REMINDER_DAYS);
        List<ClientCreditPackage> autoRenew = clientCreditPackageRepository
                .findAutoRenewExpiringOn(targetDate);

        int sent = 0;
        for (ClientCreditPackage ccp : autoRenew) {
            try {
                String companyName = ccp.getCompany() != null ? ccp.getCompany().getName() : "tu empresa";
                String packageName = ccp.getCreditPackage() != null ? ccp.getCreditPackage().getName() : "tu paquete";
                notificationService.createAndSendNotification(
                        ccp.getClient(),
                        NotificationType.CREDIT_EXPIRING,
                        Map.of("companyName", companyName,
                               "packageName", packageName,
                               "expirationDate", ccp.getExpirationDate().toString(),
                               "autoRenew", true,
                               "message", "Tu paquete \"" + packageName + "\" vence el "
                                       + ccp.getExpirationDate() + ". Tenés auto-renovación activada. "
                                       + "Contactá a " + companyName + " para coordinar el pago del próximo periodo."));
                sent++;
            } catch (Exception e) {
                log.warn("Error enviando recordatorio de auto-renovación para paquete {}: {}",
                        ccp.getId(), e.getMessage());
            }
        }
        if (sent > 0) {
            log.info("Auto-renew reminders sent: {}", sent);
        }
    }
}
