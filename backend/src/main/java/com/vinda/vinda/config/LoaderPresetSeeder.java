package com.vinda.vinda.config;

import com.vinda.vinda.service.LoaderPresetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
@Order(2)
public class LoaderPresetSeeder implements CommandLineRunner {

    private final LoaderPresetService loaderPresetService;

    @Override
    public void run(String... args) {
        // Canonical brand presets are ALWAYS guaranteed on startup via saveOrUpdate.
        // This ensures they exist even after a DB reset, partial data loss, or config mismatch.
        // NOTE: NO @Transactional here — LoaderPresetService.saveOrUpdate() manages its own
        // transaction. Adding @Transactional here causes "Can't call commit when autocommit=true"
        // on MySQL prod because the outer transaction commit fires AFTER the try-catch exits.
        try {
            seedLoaderPresets();
        } catch (Exception e) {
            log.error("[LoaderPresetSeeder] Error seeding presets (app continues): {}", e.getMessage());
        }
    }

    private void seedLoaderPresets() {
        log.info("[LoaderPresetSeeder] Verificando presets del loader...");

        // [UX-LOCK] VINDA LOGO NUEVO — canonical auth logo preset. CEO decision 2026-04-08.
        // Values MUST match the FALLBACK_CONFIG in AuthLogo.jsx exactly.
        // Uses saveOrUpdate to correct any previously seeded wrong config.
        // Name "VINDA LOGO NUEVO" matches CANONICAL_NAMES in LoaderPresetService.
        loaderPresetService.saveOrUpdate("VINDA LOGO NUEVO", Map.ofEntries(
                Map.entry("size", 80),
                Map.entry("speed", 2.4),
                Map.entry("strokeV", 36),
                Map.entry("strokeOrbit", 36),
                Map.entry("vAngle", 60),
                Map.entry("dotRadius", 33),
                Map.entry("dotVisible", false),
                Map.entry("orbitYOffset", -70),
                Map.entry("orbitScale", 0.96),
                Map.entry("easingMode", "linear"),
                Map.entry("easingIntensity", 100),
                Map.entry("outlineEnabled", true),
                Map.entry("outlineVWidth", 18),
                Map.entry("outlineOrbitWidth", 18),
                Map.entry("backgroundColor", "transparent"),
                Map.entry("color", "#0f3a5a"),
                Map.entry("floatEnabled", false),
                Map.entry("floatIntensity", "medium"),
                Map.entry("floatSpeed", "normal"),
                Map.entry("floatPattern", "smooth")
        ));

        // Preset used globally as the main app loading indicator.
        // Uses saveOrUpdate so config is corrected if it exists with wrong values.
        loaderPresetService.saveOrUpdate("VINDA DEFINITIVO", Map.ofEntries(
                Map.entry("size", 140),
                Map.entry("speed", 2.5),
                Map.entry("strokeV", 56),
                Map.entry("strokeOrbit", 8),
                Map.entry("vAngle", 57),
                Map.entry("dotRadius", 12),
                Map.entry("dotVisible", true),
                Map.entry("orbitYOffset", 0),
                Map.entry("orbitScale", 1.0),
                Map.entry("easingMode", "linear"),
                Map.entry("easingIntensity", 100),
                Map.entry("outlineEnabled", true),
                Map.entry("outlineVWidth", 2),
                Map.entry("outlineOrbitWidth", 2),
                Map.entry("backgroundColor", "#ffffff"),
                Map.entry("color", "#0f3a5a"),
                Map.entry("floatEnabled", false),
                Map.entry("floatIntensity", "medium"),
                Map.entry("floatSpeed", "normal"),
                Map.entry("floatPattern", "smooth")
        ));

        log.info("[LoaderPresetSeeder] Presets verificados/creados.");
    }
}
