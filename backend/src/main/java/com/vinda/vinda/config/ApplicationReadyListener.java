package com.vinda.vinda.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Listener que muestra un banner cuando la aplicación está completamente inicializada.
 */
@Slf4j
@Component
public class ApplicationReadyListener {

    @Value("${server.port:8080}")
    private String serverPort;

    @Value("${spring.profiles.active:default}")
    private String activeProfile;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        String banner = "\n" +
                "╔════════════════════════════════════════════════════════════════╗\n" +
                "║                                                                ║\n" +
                "║   🚀  VINDA BACKEND INICIADO CORRECTAMENTE  🚀                 ║\n" +
                "║                                                                ║\n" +
                "║   ✅ Puerto: " + String.format("%-48s", serverPort) + "║\n" +
                "║   ✅ Perfil: " + String.format("%-47s", activeProfile) + "║\n" +
                "║   ✅ API Docs: http://localhost:" + serverPort + "/swagger-ui.html" + String.format("%-14s", "") + "║\n" +
                "║   ✅ Health: http://localhost:" + serverPort + "/actuator/health" + String.format("%-16s", "") + "║\n" +
                "║                                                                ║\n" +
                "║   📡 El servidor está listo para recibir peticiones           ║\n" +
                "║                                                                ║\n" +
                "╚════════════════════════════════════════════════════════════════╝\n";

        log.info(banner);
    }
}

