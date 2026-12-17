package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.search.SearchRequestDTO;
import com.vinda.vinda.model.dto.search.UnifiedSearchResponseDTO;
import com.vinda.vinda.monitoring.metrics.SearchMetrics;
import com.vinda.vinda.service.UnifiedSearchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Controlador REST para búsqueda unificada.
 * Endpoint público (no requiere autenticación).
 */
@Slf4j
@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
public class UnifiedSearchController {

    private final UnifiedSearchService unifiedSearchService;
    /** Vector-DB analysis 2026-04-25 Rec 2: click instrumentation for the /click endpoint. */
    private final SearchMetrics searchMetrics;

    /**
     * Búsqueda unificada de sucursales, profesionales y empresas.
     *
     * GET /api/search?q=traumatolog&type=ALL&page=0&pageSize=20
     *
     * @param query Query de búsqueda (texto libre)
     * @param type Filtro por tipo: ALL (default), BRANCH, PROFESSIONAL, COMPANY
     * @param latitude Latitud del usuario (opcional, para cálculo de distancia)
     * @param longitude Longitud del usuario (opcional)
     * @param radiusKm Radio de búsqueda en km (opcional)
     * @param minRating Rating mínimo (opcional)
     * @param sortBy Criterio de ordenamiento: RELEVANCE (default), DISTANCE, RATING, NAME
     * @param page Número de página (default: 0)
     * @param pageSize Tamaño de página (default: 20, max: 100)
     * @param onlyAvailable Solo mostrar con disponibilidad (default: false)
     * @return Lista de resultados paginados
     */
    @GetMapping
    public ResponseEntity<UnifiedSearchResponseDTO> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "ALL") String type,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Double radiusKm,
            @RequestParam(required = false) Double minRating,
            @RequestParam(required = false, defaultValue = "RELEVANCE") String sortBy,
            @RequestParam(required = false, defaultValue = "0") Integer page,
            @RequestParam(required = false, defaultValue = "20") Integer pageSize,
            @RequestParam(required = false, defaultValue = "false") Boolean onlyAvailable,
            HttpServletRequest httpRequest
    ) {
        // SEC-10: Sanitize user-controlled parameters before logging to prevent log injection.
        // CRLF (\r\n) injection can forge fake log entries and confuse SIEM/log analysis tools.
        String safeQ = q != null ? q.replaceAll("[\r\n\t]", "_") : null;
        String safeType = type != null ? type.replaceAll("[\r\n\t]", "_") : null;
        log.info("Search request: q='{}', type='{}', location=({},{}), page={}, pageSize={}",
                safeQ, safeType, latitude, longitude, page, pageSize);

        // Validar pageSize
        if (pageSize > 100) {
            pageSize = 100;
        }

        SearchRequestDTO request = SearchRequestDTO.builder()
                .query(q)
                .type(type)
                .latitude(latitude)
                .longitude(longitude)
                .radiusKm(radiusKm)
                .minRating(minRating)
                .sortBy(sortBy)
                .page(page)
                .pageSize(pageSize)
                .onlyAvailable(onlyAvailable)
                .clientId(anonymizedClientId(httpRequest))
                .build();

        UnifiedSearchResponseDTO response = unifiedSearchService.search(request);

        return ResponseEntity.ok(response);
    }

    /**
     * Búsqueda con método POST (para requests más complejos).
     *
     * POST /api/search
     * Body: SearchRequestDTO
     */
    @PostMapping
    public ResponseEntity<UnifiedSearchResponseDTO> searchPost(@Valid @RequestBody SearchRequestDTO request,
                                                               HttpServletRequest httpRequest) {
        String safeQuery = request.getQuery() != null ? request.getQuery().replaceAll("[\r\n\t]", "_") : null;
        String safeType2 = request.getType() != null ? request.getType().replaceAll("[\r\n\t]", "_") : null;
        log.info("Search POST request: query='{}', type='{}'", safeQuery, safeType2);

        // Always overwrite clientId server-side — @JsonIgnore on the DTO prevents body injection,
        // but defense in depth: explicitly stomp any value that may have slipped through.
        request.setClientId(anonymizedClientId(httpRequest));

        UnifiedSearchResponseDTO response = unifiedSearchService.search(request);

        return ResponseEntity.ok(response);
    }

    /**
     * Click-through reporting for the search instrumentation. Fire-and-forget — frontend
     * sends this when the user clicks a result so we can compute click-rate per position.
     * Vector-DB analysis 2026-04-25 Rec 2.
     *
     * Public endpoint (matches /api/search/** permitAll). No PII captured: only the rank,
     * the result type (BRANCH/PROFESSIONAL/COMPANY), and a hashed query fingerprint.
     */
    @PostMapping("/click")
    public ResponseEntity<Void> reportClick(@Valid @RequestBody SearchClickRequest payload) {
        searchMetrics.recordClick(payload.position(), payload.resultType());
        return ResponseEntity.noContent().build();
    }

    /**
     * Click report payload. Kept as a record local to the controller because it is consumed
     * only here and conveys no domain entity.
     *
     * FUTURE: queryHash and resultId are accepted but not consumed by recordClick today.
     * Frontend (UnifiedSearchPage.jsx + unifiedSearchAPI.js reportClick) sends them as analytics
     * signal placeholders. Reserved for: queryHash → dedup detection, resultId → IDOR-safe correlation.
     * Per R-phase FINDING-02 (.planning/R_PHASE_VECTOR_DB_REC2_2026-04-25.md): option (b) selected
     * over (a) because frontend already sends them. Removing them would break the contract silently.
     */
    public record SearchClickRequest(
            @NotBlank String queryHash,
            @Min(1) int position,
            @NotBlank String resultType,
            Long resultId
    ) {}

    /**
     * Build an anonymized client identifier for reformulation detection. SHA-256 of the client IP
     * (CF-Connecting-IP if behind Cloudflare, else X-Real-IP, else remoteAddr) — first 8 hex chars.
     * Truncation is intentional: ~4 billion possible values is more than enough to dedupe queries
     * within a 2-minute window, while preventing reverse lookup to a single IP.
     */
    private String anonymizedClientId(HttpServletRequest request) {
        String ip = request.getHeader("CF-Connecting-IP");
        if (ip == null || ip.isBlank()) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isBlank()) {
            ip = request.getRemoteAddr();
        }
        if (ip == null || ip.isBlank()) {
            return "anon";
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(ip.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 4); // 8 hex chars
        } catch (NoSuchAlgorithmException e) {
            return "anon";
        }
    }
}
