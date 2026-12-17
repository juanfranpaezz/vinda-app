package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import org.apache.tika.Tika;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Owner: upload de imágenes para perfil y portada de la empresa.
 * POST /api/owner/companies/{companyId}/upload/image
 * Returns: { "url": "/uploads/{filename}" }
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies/{companyId}/upload")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class ImageUploadController {

    private static final long MAX_FILE_SIZE = 2 * 1024 * 1024; // 2 MB
    private static final List<String> ALLOWED_CONTENT_TYPES = List.of(
            "image/jpeg", "image/png", "image/webp", "image/gif"
    );

    // Q14-2026-05-11: Tika instance is thread-safe and lightweight — reuse across requests.
    // Uses magic-bytes detection (reads file header only, never the full content).
    private static final Tika TIKA = new Tika();

    @Value("${vinda.uploads.path:uploads}")
    private String uploadsPath;

    @Value("${vinda.app.base-url:http://localhost:8080}")
    private String appBaseUrl;

    private final UserCompanyContextService userCompanyContextService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    @PostMapping("/image")
    public ResponseEntity<Map<String, String>> uploadImage(
            @PathVariable Long companyId,
            @RequestParam("file") MultipartFile file) throws IOException {

        resolveAndValidate(companyId);

        // Validate file size first (before reading bytes for MIME detection)
        if (file.getSize() > MAX_FILE_SIZE) {
            return ResponseEntity.badRequest().body(
                    Map.of("error", "El archivo supera el tamaño máximo permitido de 2 MB.")
            );
        }

        // Q14-2026-05-11: SEC-7 reforzado — validar MIME por magic bytes, NO por el
        // Content-Type del cliente (que el atacante puede falsificar trivialmente).
        // BufferedInputStream permite reset() para que Tika lea el header y el
        // Files.copy posterior pueda leer desde el inicio del stream.
        String detectedMime;
        try (InputStream rawStream = file.getInputStream();
             BufferedInputStream buffered = new BufferedInputStream(rawStream)) {
            // Tika.detect() lee solo los primeros bytes del archivo (magic number header).
            // No parsea el documento completo — O(header size), no O(file size).
            detectedMime = TIKA.detect(buffered);
        }

        if (!ALLOWED_CONTENT_TYPES.contains(detectedMime)) {
            log.warn("Image upload rejected for company {}: detected MIME={}, client-claimed={}",
                    companyId, detectedMime, file.getContentType());
            return ResponseEntity.badRequest().body(
                    Map.of("error", "El archivo no es una imagen válida (jpg, png, webp o gif).")
            );
        }

        // Build upload directory: uploads/companies/{companyId}/
        Path uploadDir = Paths.get(uploadsPath, "companies", String.valueOf(companyId));
        Files.createDirectories(uploadDir);

        // SEC-7: Extension is derived ONLY from Tika-detected MIME, never from original filename
        // or client Content-Type header. Prevents stored XSS via extension mismatch.
        String extension = detectedMime.contains("png") ? ".png"
                : detectedMime.contains("webp") ? ".webp"
                : detectedMime.contains("gif") ? ".gif"
                : ".jpg";
        String filename = UUID.randomUUID() + extension;
        Path targetPath = uploadDir.resolve(filename);

        // Save file using a fresh InputStream (Tika consumed the buffered one above)
        Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);
        log.info("Image uploaded for company {}: {}", companyId, targetPath);

        // Return the public URL path
        String relativePath = "/uploads/companies/" + companyId + "/" + filename;
        return ResponseEntity.ok(Map.of("url", relativePath));
    }

    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            throw new IllegalStateException("Usuario no autenticado");
        }
        UserAccount user = userAccountService.findById(userId);
        List<Company> companies = userCompanyContextService.getCompaniesByRole(user, UserRole.OWNER);
        if (companies.isEmpty()) {
            companies = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);
        }
        return companies.stream()
                .filter(c -> c.getId().equals(companyId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("No tenés permiso para subir imágenes en esta empresa"));
    }
}
