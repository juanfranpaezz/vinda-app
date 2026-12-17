package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para el resumen diario de agenda enviado al owner.
 *
 * Datos esperados en el mapa:
 * - companyId    : Long
 * - companyName  : String
 * - totalCount   : Integer  (turnos totales del día siguiente)
 * - date         : String   (dd/MM/yyyy del día siguiente)
 */
@Slf4j
@Component("ownerDailySummaryStrategy")
public class OwnerDailySummaryStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing OWNER_DAILY_SUMMARY for owner {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        Integer count      = data.get("totalCount") instanceof Number n ? n.intValue() : 0;
        String  date       = String.valueOf(data.getOrDefault("date", "mañana"));
        String  companyName = String.valueOf(data.getOrDefault("companyName", "tu empresa"));

        if (count == 0) {
            return String.format("No hay turnos confirmados para mañana (%s) en %s.", date, companyName);
        }
        return String.format(
                "Mañana (%s) tenés %d turno%s confirmado%s en %s. ¡Revisá tu agenda!",
                date, count,
                count == 1 ? "" : "s",
                count == 1 ? "" : "s",
                companyName);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        return "/dashboard/clients";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        Integer count = data.get("totalCount") instanceof Number n ? n.intValue() : 0;
        return "📅 Agenda de mañana: " + count + " turno" + (count == 1 ? "" : "s");
    }

    @Override
    public Integer getExpirationDays() {
        return 1;
    }
}
