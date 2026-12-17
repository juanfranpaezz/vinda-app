package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Estrategia para notificaciones de nueva publicación en el muro de empresa.
 *
 * Datos esperados en el mapa:
 * - companyId   : Long
 * - companyName : String
 * - postTitle   : String
 */
@Slf4j
@Component("companyUpdateStrategy")
public class CompanyUpdateStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing COMPANY_UPDATE for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String companyName = String.valueOf(data.getOrDefault("companyName", "La empresa"));
        String postTitle   = (String) data.get("postTitle");
        if (postTitle != null && !postTitle.isBlank()) {
            return String.format("%s publicó una novedad: \"%s\"", companyName, postTitle);
        }
        return String.format("%s publicó una nueva novedad en su muro.", companyName);
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object companyId = data.get("companyId");
        return companyId != null ? "/companies/" + companyId : "/companies";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String companyName = String.valueOf(data.getOrDefault("companyName", "Empresa"));
        return "📢 " + companyName + " publicó una novedad";
    }

    @Override
    public Integer getExpirationDays() {
        return 14;
    }
}
