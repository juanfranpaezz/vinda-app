package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Strategy for payment failed/rejected notifications (MercadoPago webhook REJECTED).
 *
 * Expected data keys:
 * - appointmentId    : Long
 * - serviceName      : String (optional)
 * - appointmentDate  : String (dd/MM/yyyy)
 * - startTime        : String (HH:mm)
 */
@Slf4j
@Component("paymentFailedStrategy")
public class PaymentFailedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing PAYMENT_FAILED for user {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String serviceName = (String) data.get("serviceName");
        String date        = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time        = String.valueOf(data.getOrDefault("startTime", ""));

        String serviceText = (serviceName != null && !serviceName.isBlank())
                ? " para " + serviceName : "";

        return String.format(
                "Tu pago%s no pudo procesarse (turno el %s a las %s). Podés intentar nuevamente o comunicarte con el local.",
                serviceText, date, time);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object id = data.get("appointmentId");
        return id != null ? "/client/appointments/" + id : "/client/appointments";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        return "Pago no procesado";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
