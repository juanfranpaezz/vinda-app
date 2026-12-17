package com.vinda.vinda.service.notification.strategy.impl;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component("chatNewMessageStrategy")
public class ChatNewMessageStrategy implements NotificationStrategy {

    @Override
    public void process(Notification notification) {
        log.debug("[ChatNewMessage] Notificación {} para usuario {}",
                notification.getId(), PiiMaskUtil.maskEmail(notification.getUserAccount().getEmail()));
    }

    @Override
    public String generateTitle(Map<String, Object> data) {
        String senderName = String.valueOf(data.getOrDefault("senderName", "Alguien"));
        return "Nuevo mensaje de " + senderName;
    }

    @Override
    public String formatMessage(Map<String, Object> data) {
        String preview = String.valueOf(data.getOrDefault("preview", ""));
        if (preview.length() > 80) preview = preview.substring(0, 77) + "…";
        return preview;
    }

    @Override
    public String getActionUrl(Map<String, Object> data) {
        Object roomId = data.get("roomId");
        String role = String.valueOf(data.getOrDefault("recipientRole", "CLIENT"));
        if ("OWNER".equals(role) || "SUPERVISOR".equals(role)) {
            return "/owner/chat";
        }
        if ("PROFESSIONAL".equals(role)) {
            return "/professional/chat";
        }
        return "/chat";
    }

    @Override
    public boolean requiresAction() {
        return false;
    }

    @Override
    public Integer getExpirationDays() {
        return 3;
    }
}
