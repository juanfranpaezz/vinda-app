package com.vinda.vinda.config;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Set;

/**
 * Migration runner que asigna usernames (@slugs) a todas las empresas que aún no tienen uno.
 *
 * Ejecuta una sola vez al startup cuando vinda.migration.company-username.enabled=true.
 * Una vez que todos los negocios tienen username, setear el flag a false en prod env vars.
 *
 * Algoritmo de generación de slugs:
 *   1. Normalizar el nombre de la empresa (NFD, remover diacríticos, lowercase, reemplazar espacios con _)
 *   2. Truncar a máximo 27 chars para dejar espacio a sufijos numéricos (_2, _3...)
 *   3. Si el slug base está en RESERVED_USERNAMES → prefijo "biz_"
 *   4. Si ya existe una empresa con ese slug → agregar sufijo incremental (_2, _3...)
 *   5. Fallback si sufijo llega a 99 → slug + "_" + 4 chars random (extremo improbable con 20 negocios)
 *
 * Idempotente: solo procesa empresas con username IS NULL (safe para re-runs).
 *
 * NOTA DE DEPLOY: Ejecutar con ddl-update activo; el campo username se crea como nullable.
 * Post-migration: cambiar a username NOT NULL puede hacerse en el siguiente deploy (tech-debt).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CompanyUsernameMigrationRunner implements ApplicationRunner {

    private final CompanyRepository companyRepository;

    /**
     * Flag que habilita la migration. Default true en dev/staging, false en prod post-migration.
     * Controlado via env var: VINDA_MIGRATION_COMPANY_USERNAME_ENABLED=false
     */
    @Value("${vinda.migration.company-username.enabled:true}")
    private boolean migrationEnabled;

    /**
     * Lista de usernames reservados que no pueden ser asignados a ningún negocio.
     * Evita squatting de rutas del sistema, términos de la plataforma, y nombres de rol.
     *
     * Esta constante también es usada por CompanyUsernameService (Batch 2 Worker-F) para
     * validar updates de username por parte de los owners. Si se modifica esta lista,
     * actualizar ambos lugares (future tech-debt: extraer a constante compartida).
     */
    public static final Set<String> RESERVED_USERNAMES = Set.of(
        // Rutas del sistema (colisionan con paths de la API y frontend)
        "admin", "api", "www", "app", "auth", "login", "register",
        "public", "private", "static", "assets", "favicon",
        // MF-4 2026-04-19: rutas de sistema adicionales (Spring Boot Actuator, webhooks, OAuth)
        "health", "actuator", "webhook", "webhooks", "ws", "oauth", "callback",
        // Nombre de la plataforma y términos de marketing
        "vinda", "vindaapp",
        // MF-4 2026-04-19: typosquatting de marca (prevenir impersonación oficial)
        "vindaoficial", "vinda_oficial",
        // Rutas de soporte y legal
        "support", "help", "faq", "terms", "privacy", "billing", "pay",
        "contact", "about", "careers",
        // MF-4 2026-04-19: soporte en español (prevenir squatting de rutas futuras)
        "soporte", "ayuda",
        // Roles de usuario (evitar confusión semántica)
        "owner", "client", "consumer", "professional", "supervisor", "administrator",
        // Rutas de entidades principales
        "businesses", "businessess", "business", "negocio", "negocios",
        "company", "companies",
        // Palabras reservadas de JavaScript (por si se usa en deep-links)
        "null", "undefined", "true", "false",
        // Términos de sistema
        "system", "bot", "vinda_bot", "vindabot"
    );

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!migrationEnabled) {
            log.info("[CompanyUsernameMigration] Migration disabled (vinda.migration.company-username.enabled=false). Skipping.");
            return;
        }

        List<Company> companiesWithoutUsername = companyRepository.findCompaniesWithoutUsername();

        if (companiesWithoutUsername.isEmpty()) {
            log.info("[CompanyUsernameMigration] All companies already have a username. Nothing to migrate.");
            return;
        }

        log.info("[CompanyUsernameMigration] Starting username migration for {} companies.", companiesWithoutUsername.size());

        int assigned = 0;
        int skipped = 0;

        for (Company company : companiesWithoutUsername) {
            try {
                String slug = generateSlug(company.getName());
                String uniqueSlug = ensureUnique(slug);
                company.setUsername(uniqueSlug);
                companyRepository.save(company);
                log.info("[CompanyUsernameMigration] Assigned '{}' to company {} '{}'",
                        uniqueSlug, company.getId(), company.getName());
                assigned++;
            } catch (Exception e) {
                log.error("[CompanyUsernameMigration] Failed to assign username to company {} '{}': {}",
                        company.getId(), company.getName(), e.getMessage());
                skipped++;
            }
        }

        log.info("[CompanyUsernameMigration] Migration complete. Assigned: {}, Skipped: {}", assigned, skipped);
        if (skipped > 0) {
            log.warn("[CompanyUsernameMigration] {} companies could not be assigned a username. Check logs above.", skipped);
        }
    }

    /**
     * Genera un slug base a partir del nombre de la empresa.
     * Normaliza NFD (remueve diacríticos), convierte a lowercase, reemplaza espacios y
     * caracteres no-alfanuméricos con _, trunca a 27 chars.
     */
    private String generateSlug(String name) {
        if (name == null || name.isBlank()) {
            return "negocio";
        }

        // NFD normalization + remove diacritics (é→e, ñ→n, ü→u, etc.)
        String normalized = Normalizer.normalize(name, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "");

        // Lowercase, replace non-alphanumeric with underscore, collapse multiple underscores
        String slug = normalized
                .toLowerCase()
                .replaceAll("[^a-z0-9]+", "_")
                // MF-4 2026-04-19: trim leading/trailing underscores — prevents squatting on internal routes (_health, _admin, etc.)
                .replaceAll("^_+|_+$", "")
                .replaceAll("_+", "_");       // collapse multiple underscores

        // Ensure minimum length of 3
        if (slug.length() < 3) {
            slug = slug + "_biz";
        }

        // Truncate to 27 chars to leave room for numeric suffix (_2, _3, ..., _99)
        if (slug.length() > 27) {
            slug = slug.substring(0, 27);
            // Remove trailing underscore after truncation
            slug = slug.replaceAll("_+$", "");
        }

        // If slug is reserved, prefix with "biz_"
        if (RESERVED_USERNAMES.contains(slug)) {
            slug = "biz_" + slug;
            if (slug.length() > 27) {
                slug = slug.substring(0, 27).replaceAll("_+$", "");
            }
        }

        return slug;
    }

    /**
     * Garantiza unicidad del slug agregando sufijo numérico incremental si es necesario.
     * Fallback a random 4-char suffix si se llega a _99 (improbable con 20 negocios).
     */
    private String ensureUnique(String baseSlug) {
        if (!companyRepository.existsByUsernameIgnoreCase(baseSlug)) {
            return baseSlug;
        }

        // Suffix incremental _2, _3, ... _99
        for (int i = 2; i <= 99; i++) {
            String candidate = baseSlug + "_" + i;
            if (candidate.length() > 30) {
                // Truncate base to fit suffix
                String truncatedBase = baseSlug.substring(0, Math.max(1, 27 - String.valueOf(i).length()));
                candidate = truncatedBase + "_" + i;
            }
            if (!companyRepository.existsByUsernameIgnoreCase(candidate)) {
                return candidate;
            }
        }

        // Fallback: random 4-char suffix (extremely unlikely with < 100 businesses sharing same base slug)
        String randomSuffix = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 4);
        String fallback = baseSlug + "_" + randomSuffix;
        if (fallback.length() > 30) {
            fallback = baseSlug.substring(0, 25) + "_" + randomSuffix;
        }
        log.warn("[CompanyUsernameMigration] Suffix _99 reached for slug '{}'. Using random fallback: '{}'",
                baseSlug, fallback);
        return fallback;
    }
}
