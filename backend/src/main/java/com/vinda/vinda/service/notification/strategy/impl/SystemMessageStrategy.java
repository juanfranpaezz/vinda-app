package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("systemMessageStrategy")
public class SystemMessageStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.info("Processing SYSTEM_MESSAGE for user {}", PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String message = (String) data.get("message");
        return message != null ? message : "Tenés un nuevo mensaje del sistema.";
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        String url = (String) data.get("actionUrl");
        return url != null ? url : "/notifications";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String title = (String) data.get("title");
        return title != null ? title : "Mensaje del sistema";
    }

    @Override
    public Integer getExpirationDays() {
        return 30;
    }
}
