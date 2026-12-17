package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Strategy for payment confirmed notifications (MercadoPago webhook APPROVED).
 *
 * Expected data keys:
 * - appointmentId    : Long
 * - clientName       : String (optional — shown to owner)
 * - serviceName      : String (optional)
 * - appointmentDate  : String (dd/MM/yyyy)
 * - startTime        : String (HH:mm)
 * - amount           : String (optional)
 */
@Slf4j
@Component("paymentConfirmedStrategy")
public class PaymentConfirmedStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing PAYMENT_CONFIRMED for user {}",
                PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String serviceName = (String) data.get("serviceName");
        String date        = String.valueOf(data.getOrDefault("appointmentDate", ""));
        String time        = String.valueOf(data.getOrDefault("startTime", ""));
        String amount      = (String) data.get("amount");

        String serviceText = (serviceName != null && !serviceName.isBlank())
                ? " para " + serviceName : "";
        String amountText  = (amount != null && !amount.isBlank())
                ? " por $" + amount : "";

        return String.format("Tu pago%s fue confirmado. Turno%s el %s a las %s. ¡Te esperamos!",
                amountText, serviceText, date, time);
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
        return "Pago confirmado";
    }

    @Override
    public Integer getExpirationDays() {
        return 7;
    }
}
