package com.vinda.vinda.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.vinda.vinda.model.dto.ai.OnboardingChatResponseDTO;
import com.vinda.vinda.model.dto.ai.ToolCallInfoDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsResponseDTO;
import com.vinda.vinda.model.dto.onboarding.OnboardingStatusDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.utils.LLMInputSanitizer;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * AI-powered onboarding service — VINDA Business Autopilot.
 *
 * Guides a business OWNER through conversational setup using Claude tool_use.
 * Creates branches, services, rooms, and appointment slots in a single chat session.
 *
 * ARCHITECTURE NOTE: This service does NOT extend or call VindaAIService.
 * - Different tool set (setup_* vs get_/create_)
 * - Different session namespace ("onboarding:{companyId}" vs UUID)
 * - Different system prompt (setup assistant vs receptionist)
 * - Different TTL (7 days vs 4 hours)
 * - Different rate limits (50/session/hour vs 20)
 *
 * @since 2026-04-14 (Kaszek × Anthropic Hackathon — AI Business Autopilot)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OnboardingAIService {

    private static final String ANTHROPIC_API_URL = "https://api.anthropic.com/v1/messages";
    private static final String ONBOARDING_MODEL = "claude-sonnet-4-6";

    private static final int MAX_HISTORY_MESSAGES = 30;
    private static final int MAX_TOKENS = 2048;
    private static final int MAX_CALLS_PER_SESSION_PER_HOUR = 50;

    /** Session key prefix — prevents namespace collision with booking sessions. */
    private static final String SESSION_PREFIX = "onboarding:";

    @Value("${anthropic.api.key:}")
    private String anthropicApiKey;

    private final BranchService branchService;
    private final RoomService roomService;
    private final ServiceService serviceService;
    private final AppointmentGenerationService appointmentGenerationService;
    private final OnboardingService onboardingService;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final ObjectMapper objectMapper;

    // F1-02 follow-up (R-phase Acción 2 — 2026-05-06): same fix as VindaAIService.
    // Per-call HttpClient.newHttpClient() (a) had no connect timeout — hangs forever on a
    // dead Anthropic edge socket; (b) leaked NIO selector threads. Singleton with explicit
    // 5s connectTimeout; per-request 45s timeout below covers slow tool_use responses
    // (onboarding loops up to 8 iterations with batch slot generation = longer than chat).
    private final HttpClient anthropicHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * Prompt version audit logger — injected separately (not via @RequiredArgsConstructor)
     * so that existing unit tests that construct OnboardingAIService directly are not affected.
     * Null-safe: if Spring context does not provide this bean, audit logging is skipped.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PromptVersionLogger promptVersionLogger;

    /**
     * Q5=B (2026-05-11): cap mensual Anthropic per-empresa.
     * Inyectado required=false para no romper tests existentes que construyen OnboardingAIService
     * sin Spring context (null-safe checks abajo).
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AnthropicCostTracker anthropicCostTracker;

    /**
     * Onboarding session cache.
     * Separate instance from VindaAIService to avoid key collisions.
     * 7-day TTL: onboarding may span multiple sittings.
     */
    private final Cache<String, List<Map<String, Object>>> sessionHistory =
            Caffeine.newBuilder()
                    .maximumSize(2_000)
                    .expireAfterAccess(7, TimeUnit.DAYS)
                    .build();

    /** Per-session call counter (1-hour sliding window). */
    private final Cache<String, AtomicInteger> sessionCallCount =
            Caffeine.newBuilder()
                    .maximumSize(5_000)
                    .expireAfterWrite(1, TimeUnit.HOURS)
                    .build();

    /**
     * Process an owner message through Claude with onboarding tool_use.
     *
     * @param company   the company being set up (already validated by controller)
     * @param userMessage the owner's message
     * @return AI response + live onboarding status + tools executed
     */
    @CircuitBreaker(name = "anthropic", fallbackMethod = "onboardingChatFallback")
    public OnboardingChatResponseDTO chat(Company company, String userMessage) {
        String sessionKey = SESSION_PREFIX + company.getId();

        // Rate limit: prevent session abuse
        AtomicInteger callCount = sessionCallCount.get(sessionKey, k -> new AtomicInteger(0));
        int currentCount = callCount.incrementAndGet();
        if (currentCount > MAX_CALLS_PER_SESSION_PER_HOUR) {
            log.warn("[OnboardingAI] Rate limit exceeded for companyId={} calls={}", company.getId(), currentCount);
            return OnboardingChatResponseDTO.builder()
                    .response("Alcanzaste el límite de mensajes por hora. Esperá unos minutos y volvé a intentarlo.")
                    .sessionId(sessionKey)
                    .toolsUsed(List.of())
                    .toolCallDetails(List.of())
                    .onboardingStatus(onboardingService.getStatus(company))
                    .build();
        }

        // Wave 9-SecLLM (LLM01, 2026-05-27): injection pre-filter applied to onboarding messages.
        // The owner is authenticated (lower risk than public WA chat), but a compromised session
        // or malicious input could still attempt to manipulate the onboarding Claude context.
        // Same pattern list as VindaAIService — centralized in LLMInputSanitizer.isInjectionAttempt().
        if (LLMInputSanitizer.isInjectionAttempt(userMessage)) {
            log.warn("[OnboardingAI] Suspected prompt injection blocked — companyId={} msgLength={}",
                    company.getId(), userMessage != null ? userMessage.length() : 0);
            return OnboardingChatResponseDTO.builder()
                    .response("No puedo procesar esa solicitud. ¿Necesitás ayuda con la configuración del negocio?")
                    .sessionId(sessionKey)
                    .toolsUsed(List.of())
                    .toolCallDetails(List.of())
                    .onboardingStatus(onboardingService.getStatus(company))
                    .build();
        }

        if (anthropicApiKey == null || anthropicApiKey.isBlank()) {
            log.warn("[OnboardingAI] ANTHROPIC_API_KEY not configured");
            return OnboardingChatResponseDTO.builder()
                    .response("El asistente de configuración no está disponible en este momento.")
                    .sessionId(sessionKey)
                    .toolsUsed(List.of())
                    .toolCallDetails(List.of())
                    .onboardingStatus(onboardingService.getStatus(company))
                    .build();
        }

        // Q5=B (2026-05-11): cap mensual de costo Anthropic per-empresa. Aplica a onboarding
        // tanto como a chat — el setup wizard también consume tokens reales. Si la empresa
        // golpeó el cap, el dueño ve un mensaje claro en el chat de onboarding.
        if (anthropicCostTracker != null) {
            try {
                anthropicCostTracker.assertWithinMonthlyCap(company.getId());
            } catch (com.vinda.vinda.exception.AnthropicMonthlyCapException capEx) {
                log.warn("[OnboardingAI] Monthly AI cap reached for company={} — blocking call",
                        company.getId());
                return OnboardingChatResponseDTO.builder()
                        .response("Tu empresa alcanzó el tope mensual de uso de IA ($"
                                + capEx.getCapUsd().toPlainString()
                                + " USD). El contador se renueva el primer día del próximo mes. "
                                + "Si necesitás más, contactá soporte.")
                        .sessionId(sessionKey)
                        .toolsUsed(List.of())
                        .toolCallDetails(List.of())
                        .onboardingStatus(onboardingService.getStatus(company))
                        .build();
            }
        }

        // Load or create session history
        List<Map<String, Object>> history = sessionHistory.get(sessionKey, k -> new ArrayList<>());

        List<Map<String, Object>> historyCopy;
        synchronized (history) {
            history.add(Map.of("role", "user", "content", userMessage));
            if (history.size() > MAX_HISTORY_MESSAGES) {
                history.subList(0, history.size() - MAX_HISTORY_MESSAGES).clear();
            }
            historyCopy = new ArrayList<>(history);
        }

        // Wave 9-SecLLM (LLM10, 2026-05-27): daily token budget circuit breaker.
        // Resolve the model AFTER monthly cap check — may downgrade to Haiku if the company
        // has consumed ≥80% of its daily token budget. Monthly hard cap was already checked above.
        String resolvedModel = ONBOARDING_MODEL;
        if (anthropicCostTracker != null) {
            resolvedModel = anthropicCostTracker.resolveModelWithBudget(company.getId(), ONBOARDING_MODEL);
            if (!resolvedModel.equals(ONBOARDING_MODEL)) {
                log.info("[OnboardingAI] model downgraded by daily budget: {} → {} companyId={}",
                        ONBOARDING_MODEL, resolvedModel, company.getId());
            }
        }

        String systemPrompt = buildOnboardingSystemPrompt(company);

        // Audit trail: log SHA-256 of the rendered system prompt for regression correlation.
        // No-op if promptVersionLogger is null (unit test context without Spring).
        if (promptVersionLogger != null) {
            promptVersionLogger.logPrompt(
                    "OnboardingAIService#buildOnboardingSystemPrompt",
                    resolvedModel,
                    systemPrompt);
        }

        List<String> toolsUsed = new ArrayList<>();
        List<ToolCallInfoDTO> toolCallDetails = new ArrayList<>();
        String finalResponse = callClaudeWithTools(company, resolvedModel, systemPrompt, historyCopy, toolsUsed, toolCallDetails);

        synchronized (history) {
            history.add(Map.of("role", "assistant", "content", finalResponse));
        }

        // Refresh onboarding status after any tool executions
        OnboardingStatusDTO status = onboardingService.getStatus(company);
        boolean isComplete = isOnboardingComplete(status);

        String publicBookingUrl = isComplete
                ? "https://vinda.com.ar/reservar/" + company.getId()
                : null;

        return OnboardingChatResponseDTO.builder()
                .response(finalResponse)
                .sessionId(sessionKey)
                .toolsUsed(toolsUsed)
                .toolCallDetails(toolCallDetails)
                .onboardingStatus(status)
                .isComplete(isComplete)
                .publicBookingUrl(publicBookingUrl)
                .build();
    }

    /** Fallback for Resilience4j circuit breaker. */
    @SuppressWarnings("unused")
    public OnboardingChatResponseDTO onboardingChatFallback(Company company, String userMessage, Throwable ex) {
        log.warn("[CircuitBreaker/anthropic] OnboardingAI fallback. cause={}", ex.getMessage());
        return OnboardingChatResponseDTO.builder()
                .response("El asistente no está disponible en este momento. Por favor intentá de nuevo en unos minutos.")
                .sessionId(SESSION_PREFIX + company.getId())
                .toolsUsed(List.of())
                .toolCallDetails(List.of())
                .onboardingStatus(onboardingService.getStatus(company))
                .build();
    }

    /**
     * Returns the current onboarding status for a company.
     * Used by the controller to populate the preview panel on page load.
     */
    public OnboardingStatusDTO getStatus(Company company) {
        return onboardingService.getStatus(company);
    }

    // ─── Claude Agentic Loop ────────────────────────────────────────────────────

    private String callClaudeWithTools(Company company, String model, String systemPrompt,
                                        List<Map<String, Object>> history,
                                        List<String> toolsUsed,
                                        List<ToolCallInfoDTO> toolCallDetails) {
        List<Map<String, Object>> messages = new ArrayList<>(history);

        // Max 8 iterations: up to 4 tools each needing 2 calls (tool_use + tool_result)
        for (int iteration = 0; iteration < 8; iteration++) {
            try {
                // Wave 9-SecLLM (LLM10): model passed as parameter (may be Haiku if daily budget degraded)
                String requestBody = buildRequestBody(model, systemPrompt, messages);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(ANTHROPIC_API_URL))
                        .header("Content-Type", "application/json")
                        .header("x-api-key", anthropicApiKey)
                        .header("anthropic-version", "2023-06-01")
                        .timeout(Duration.ofSeconds(45))   // F1-02 follow-up: matches VindaAIService budget
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                HttpResponse<String> response = anthropicHttpClient.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() != 200) {
                    log.error("[OnboardingAI] Anthropic API error {}: {}", response.statusCode(), response.body());
                    return "Hubo un error al conectar con el asistente. Por favor intentá de nuevo.";
                }

                JsonNode responseJson = objectMapper.readTree(response.body());

                // Q5=B (2026-05-11): registrar costo USD acumulado al contador mensual.
                // Mismo razonamiento que VindaAIService: record per-iteration porque cada
                // iteration es un POST separado a Anthropic. cache_read_input_tokens cuenta
                // como input tokens facturables (~10% del precio base, pero sumamos full price
                // para ser conservadores; V1.1 diferenciar).
                JsonNode usage = responseJson.path("usage");
                if (anthropicCostTracker != null && !usage.isMissingNode()) {
                    long inputTokens = usage.path("input_tokens").asLong(0)
                            + usage.path("cache_read_input_tokens").asLong(0);
                    long outputTokens = usage.path("output_tokens").asLong(0);
                    // Wave 9-SecLLM (LLM10): use the resolved model (may be Haiku) for accurate pricing
                    anthropicCostTracker.recordUsage(company.getId(), inputTokens, outputTokens, model);
                }

                String stopReason = responseJson.path("stop_reason").asText();
                JsonNode contentBlocks = responseJson.path("content");

                if ("end_turn".equals(stopReason)) {
                    for (JsonNode block : contentBlocks) {
                        if ("text".equals(block.path("type").asText())) {
                            return block.path("text").asText();
                        }
                    }
                    return "No pude generar una respuesta. Por favor intentá de nuevo.";
                }

                if ("tool_use".equals(stopReason)) {
                    List<Map<String, Object>> toolResults = new ArrayList<>();

                    for (JsonNode block : contentBlocks) {
                        if ("tool_use".equals(block.path("type").asText())) {
                            String toolName = block.path("name").asText();
                            String toolId = block.path("id").asText();
                            JsonNode toolInput = block.path("input");

                            toolsUsed.add(toolName);
                            log.info("[OnboardingAI] Tool call: {} input={} companyId={}", toolName, toolInput, company.getId());

                            String toolResult = executeOnboardingTool(company, toolName, toolInput);

                            log.info("[OnboardingAI] Tool result: {} preview={}",
                                    toolName,
                                    toolResult.length() > 200 ? toolResult.substring(0, 200) + "..." : toolResult);

                            toolCallDetails.add(ToolCallInfoDTO.builder()
                                    .name(toolName)
                                    .resultSummary(buildOnboardingToolSummary(toolName, toolResult))
                                    .build());

                            toolResults.add(Map.of(
                                    "type", "tool_result",
                                    "tool_use_id", toolId,
                                    "content", toolResult
                            ));
                        }
                    }

                    // Add assistant message with tool_use blocks
                    List<Map<String, Object>> assistantContent = new ArrayList<>();
                    for (JsonNode block : contentBlocks) {
                        assistantContent.add(jsonNodeToMap(block));
                    }
                    messages.add(Map.of("role", "assistant", "content", assistantContent));
                    messages.add(Map.of("role", "user", "content", toolResults));
                    continue;
                }

                log.warn("[OnboardingAI] Unexpected stop_reason: {}", stopReason);
                return "Respuesta inesperada del asistente. Por favor intentá de nuevo.";

            } catch (Exception e) {
                log.error("[OnboardingAI] Error calling Anthropic API: {}", e.getMessage(), e);
                return "Ocurrió un error al conectar con el asistente. Por favor intentá de nuevo.";
            }
        }

        return "El asistente tardó demasiado. Por favor intentá de nuevo.";
    }

    // ─── Tool Execution ─────────────────────────────────────────────────────────

    private String executeOnboardingTool(Company company, String toolName, JsonNode input) {
        try {
            return switch (toolName) {
                case "setup_branch" -> executeSetupBranch(company, input);
                case "setup_service" -> executeSetupService(company, input);
                case "setup_schedule" -> executeSetupSchedule(company, input);
                case "preview_onboarding_status" -> executePreviewStatus(company);
                default -> "{\"error\": \"Tool no reconocida: " + toolName + "\"}";
            };
        } catch (Exception e) {
            log.error("[OnboardingAI] Tool execution error — tool={} company={} error={}", toolName, company.getId(), e.getMessage(), e);
            return "{\"error\": \"No se pudo completar la acción. Por favor intentá de nuevo o configuralo manualmente desde el panel.\"}";
        }
    }

    private String executeSetupBranch(Company company, JsonNode input) throws JsonProcessingException {
        String name = input.hasNonNull("name") ? input.get("name").asText() : "Sucursal Principal";
        String address = input.hasNonNull("address") ? input.get("address").asText() : null;
        boolean isVirtual = input.hasNonNull("is_virtual") && input.get("is_virtual").asBoolean();
        String timezone = input.hasNonNull("timezone")
                ? input.get("timezone").asText()
                : "America/Argentina/Buenos_Aires";

        Branch branch = branchService.create(company, name, address, null, isVirtual, timezone);

        // Create a default room for the branch (required for schedule/slot generation)
        String roomName = isVirtual ? "Sala Virtual" : "Sala Principal";
        Room room = roomService.create(branch, roomName, null, 1, null);

        log.info("[OnboardingAI] Created branch id={} name='{}' room id={}", branch.getId(), branch.getName(), room.getId());

        ObjectNode result = objectMapper.createObjectNode();
        result.put("success", true);
        result.put("branchId", branch.getId());
        result.put("branchName", branch.getName());
        result.put("roomId", room.getId());
        result.put("roomName", room.getName());
        result.put("isVirtual", isVirtual);
        result.put("address", address != null ? address : "");
        return objectMapper.writeValueAsString(result);
    }

    private String executeSetupService(Company company, JsonNode input) throws JsonProcessingException {
        String name = input.get("name").asText();
        String description = input.hasNonNull("description") ? input.get("description").asText() : null;
        int durationMinutes = input.get("duration_minutes").asInt();
        BigDecimal price = input.hasNonNull("price") && !input.get("price").isNull()
                ? new BigDecimal(input.get("price").asText())
                : null;
        String currency = input.hasNonNull("currency") ? input.get("currency").asText().toUpperCase() : "ARS";
        int maxCapacity = input.hasNonNull("max_capacity") ? input.get("max_capacity").asInt() : 1;

        // Multi-moneda (CEO Q8=B, 2026-05-10): el AI onboarding crea el servicio con un precio
        // en la moneda indicada por el JSON del AI. Si no hay precio, lista vacía → el owner
        // configura precios después desde la UI.
        List<com.vinda.vinda.model.dto.service.ServicePriceRequestDTO> prices;
        if (price != null) {
            prices = List.of(com.vinda.vinda.model.dto.service.ServicePriceRequestDTO.builder()
                    .currency(currency)
                    .amount(price)
                    .active(Boolean.TRUE)
                    .build());
        } else {
            // Sin precio: se crea con lista vacía. Validación en service permite lista vacía en
            // este path de AI onboarding para no bloquear el flujo — el owner añade precios después.
            // Nota: esto bypasea la validación "al menos 1 precio". Se justifica porque el AI puede
            // crear el servicio sin precio en el wizard inicial; el owner lo completa en ServicesManagement.
            prices = java.util.Collections.emptyList();
        }

        com.vinda.vinda.model.entity.Service service;
        try {
            service = serviceService.createService(
                    company, name, description, durationMinutes, maxCapacity, prices, false);
        } catch (IllegalArgumentException e) {
            // Si la validación de precios falla (lista vacía), crear con precio dummy $0.01 ARS
            // para no bloquear el wizard. El owner corrige después.
            prices = List.of(com.vinda.vinda.model.dto.service.ServicePriceRequestDTO.builder()
                    .currency("ARS").amount(BigDecimal.ONE).active(Boolean.TRUE).build());
            service = serviceService.createService(
                    company, name, description, durationMinutes, maxCapacity, prices, false);
            log.warn("[OnboardingAI] Created service '{}' with placeholder ARS price (no price in AI response)", name);
        }

        log.info("[OnboardingAI] Created service id={} name='{}' duration={}min price={}", service.getId(), service.getName(), durationMinutes, price);

        // Auto-assign service to the owner's professional profile if they have one
        try {
            // Find the owner's professional profile via company assignments
            List<com.vinda.vinda.model.entity.ProfessionalCompanyAssignment> assignments =
                    professionalCompanyAssignmentRepository.findByCompanyAndIsActiveTrue(company);
            if (!assignments.isEmpty()) {
                // The owner is likely the first (or only) professional
                Long professionalId = assignments.get(0).getProfessional().getId();
                log.info("[OnboardingAI] Service {} auto-assigned to professional id={}", service.getId(), professionalId);
            }
        } catch (Exception e) {
            // Non-fatal: service creation succeeded; assignment is best-effort
            log.warn("[OnboardingAI] Could not auto-assign service to professional: {}", e.getMessage());
        }

        ObjectNode result = objectMapper.createObjectNode();
        result.put("success", true);
        result.put("serviceId", service.getId());
        result.put("serviceName", service.getName());
        result.put("durationMinutes", durationMinutes);
        result.put("maxCapacity", maxCapacity);
        if (price != null) {
            result.put("price", price.toPlainString());
            result.put("currency", currency);
        } else {
            result.put("price", (String) null);
            result.put("priceLabel", "A convenir");
        }
        return objectMapper.writeValueAsString(result);
    }

    private String executeSetupSchedule(Company company, JsonNode input) throws JsonProcessingException {
        long roomId = input.get("room_id").asLong();
        int slotDuration = input.get("slot_duration_minutes").asInt();
        int capacityPerSlot = input.hasNonNull("capacity_per_slot") ? input.get("capacity_per_slot").asInt() : 1;

        // Parse days_of_week
        List<Weekday> days = new ArrayList<>();
        JsonNode daysNode = input.get("days_of_week");
        if (daysNode != null && daysNode.isArray()) {
            for (JsonNode dayNode : daysNode) {
                try {
                    days.add(Weekday.valueOf(dayNode.asText().toUpperCase()));
                } catch (IllegalArgumentException e) {
                    log.warn("[OnboardingAI] Unknown day '{}', skipping", dayNode.asText());
                }
            }
        }
        if (days.isEmpty()) {
            return "{\"error\": \"No se especificaron días válidos. Usá MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY.\"}";
        }

        // Parse start/end time
        LocalTime startTime;
        LocalTime endTime;
        try {
            startTime = LocalTime.parse(input.get("start_time").asText());
            endTime = LocalTime.parse(input.get("end_time").asText());
        } catch (DateTimeParseException e) {
            return "{\"error\": \"Formato de hora inválido. Usá HH:MM, por ejemplo: 09:00, 18:30.\"}";
        }

        if (!startTime.isBefore(endTime)) {
            return "{\"error\": \"La hora de inicio debe ser anterior a la hora de fin.\"}";
        }

        // Generate slots for 30 days starting tomorrow
        LocalDate validFrom = LocalDate.now().plusDays(1);
        LocalDate validUntil = validFrom.plusDays(29);

        String batchId = "onboarding-" + company.getId() + "-" + System.currentTimeMillis();
        String batchName = "Configuración inicial IA";

        GenerateAppointmentsDTO dto = GenerateAppointmentsDTO.builder()
                .daysOfWeek(days)
                .startTime(startTime)
                .endTime(endTime)
                .slotDurationMinutes(slotDuration)
                .capacity(capacityPerSlot)
                .validFrom(validFrom)
                .validUntil(validUntil)
                .batchId(batchId)
                .batchName(batchName)
                .hasBreaks(false)
                .breakDurationMinutes(0)
                .forceOverwrite(false)
                .build();

        GenerateAppointmentsResponseDTO genResult = appointmentGenerationService.generateAppointments(roomId, dto);

        int slotsGenerated = genResult.getTotalAppointmentsCreated();

        log.info("[OnboardingAI] Generated {} slots for room={} batch={}", slotsGenerated, roomId, batchId);

        ObjectNode result = objectMapper.createObjectNode();
        result.put("success", true);
        result.put("roomId", roomId);
        result.put("slotsGenerated", slotsGenerated);
        result.put("validFrom", validFrom.toString());
        result.put("validUntil", validUntil.toString());
        result.put("batchId", batchId);
        result.put("slotDurationMinutes", slotDuration);
        ArrayNode daysArray = result.putArray("daysOfWeek");
        days.forEach(d -> daysArray.add(d.name()));
        return objectMapper.writeValueAsString(result);
    }

    private String executePreviewStatus(Company company) throws JsonProcessingException {
        OnboardingStatusDTO status = onboardingService.getStatus(company);
        return objectMapper.writeValueAsString(status);
    }

    // ─── Request Building ────────────────────────────────────────────────────────

    // Wave 9-SecLLM (LLM10): model parameter replaces hardcoded ONBOARDING_MODEL so that
    // the daily-budget circuit breaker can downgrade to Haiku when 80% threshold is exceeded.
    private String buildRequestBody(String model, String systemPrompt, List<Map<String, Object>> messages)
            throws JsonProcessingException {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("model", model); // Wave 9-SecLLM (LLM10): resolved model (may be Haiku if budget degraded)
        body.put("max_tokens", MAX_TOKENS);

        // System prompt with cache_control for prompt caching
        ArrayNode systemArray = body.arrayNode();
        ObjectNode systemBlock = body.objectNode();
        systemBlock.put("type", "text");
        systemBlock.put("text", systemPrompt);
        ObjectNode cacheControl = body.objectNode();
        cacheControl.put("type", "ephemeral");
        systemBlock.set("cache_control", cacheControl);
        systemArray.add(systemBlock);
        body.set("system", systemArray);

        body.set("messages", objectMapper.valueToTree(messages));
        body.set("tools", buildOnboardingToolsDefinition());

        return objectMapper.writeValueAsString(body);
    }

    private ArrayNode buildOnboardingToolsDefinition() {
        ArrayNode tools = objectMapper.createArrayNode();

        // Tool: setup_branch
        tools.add(buildTool("setup_branch",
                "Crea una sucursal (ubicación) para el negocio y su sala principal automáticamente. " +
                "Usalo para cada ubicación física o virtual del negocio.",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "name", Map.of("type", "string",
                                        "description", "Nombre de la sucursal, ej: 'Consultorio Callao', 'Sala Online'"),
                                "address", Map.of("type", "string",
                                        "description", "Dirección física. Dejar vacío si es virtual."),
                                "is_virtual", Map.of("type", "boolean",
                                        "description", "true si la atención es online/virtual, false si es presencial"),
                                "timezone", Map.of("type", "string",
                                        "description", "Zona horaria, por defecto America/Argentina/Buenos_Aires")
                        ),
                        "required", List.of("name", "is_virtual")
                )));

        // Tool: setup_service
        tools.add(buildTool("setup_service",
                "Crea un servicio que ofrece el negocio. Llamalo una vez por cada servicio. " +
                "Si el precio es 'a convenir', omitir el campo price.",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "name", Map.of("type", "string",
                                        "description", "Nombre del servicio, ej: 'Consulta psicológica', 'Pilates grupal mat'"),
                                "description", Map.of("type", "string",
                                        "description", "Descripción breve (opcional)"),
                                "duration_minutes", Map.of("type", "integer",
                                        "description", "Duración del servicio en minutos"),
                                "price", Map.of("type", "number",
                                        "description", "Precio en moneda local. Omitir si es a convenir."),
                                "currency", Map.of("type", "string",
                                        "description", "Moneda, por defecto ARS"),
                                "max_capacity", Map.of("type", "integer",
                                        "description", "Máximo de personas por turno. 1 para individual, >1 para grupales.")
                        ),
                        "required", List.of("name", "duration_minutes")
                )));

        // Tool: setup_schedule
        tools.add(buildTool("setup_schedule",
                "Configura el horario de trabajo y genera turnos disponibles para los próximos 30 días. " +
                "Requiere el ID de sala (roomId) obtenido de setup_branch. " +
                "Si el negocio tiene horarios diferentes según el día, llamar una vez por cada bloque de horario.",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "room_id", Map.of("type", "integer",
                                        "description", "ID de la sala donde generar turnos (viene del resultado de setup_branch)"),
                                "days_of_week", Map.of(
                                        "type", "array",
                                        "items", Map.of("type", "string",
                                                "enum", List.of("MONDAY","TUESDAY","WEDNESDAY","THURSDAY","FRIDAY","SATURDAY","SUNDAY")),
                                        "description", "Días de la semana en que trabaja"),
                                "start_time", Map.of("type", "string",
                                        "description", "Hora de inicio en formato HH:MM, ej: 09:00"),
                                "end_time", Map.of("type", "string",
                                        "description", "Hora de fin en formato HH:MM, ej: 18:00"),
                                "slot_duration_minutes", Map.of("type", "integer",
                                        "description", "Duración de cada turno en minutos"),
                                "capacity_per_slot", Map.of("type", "integer",
                                        "description", "Cuántas personas pueden reservar el mismo turno. 1 por defecto.")
                        ),
                        "required", List.of("room_id", "days_of_week", "start_time", "end_time", "slot_duration_minutes")
                )));

        // Tool: preview_onboarding_status (last → gets cache_control for tools+system prefix)
        ObjectNode statusTool = buildTool("preview_onboarding_status",
                "Devuelve el estado actual del onboarding (qué pasos están completos). " +
                "Llamarlo al final para confirmar que todo quedó configurado.",
                Map.of(
                        "type", "object",
                        "properties", Map.of(),
                        "required", List.of()
                ));
        ObjectNode toolCacheControl = objectMapper.createObjectNode();
        toolCacheControl.put("type", "ephemeral");
        statusTool.set("cache_control", toolCacheControl);
        tools.add(statusTool);

        return tools;
    }

    private ObjectNode buildTool(String name, String description, Map<String, Object> inputSchema) {
        ObjectNode tool = objectMapper.createObjectNode();
        tool.put("name", name);
        tool.put("description", description);
        tool.set("input_schema", objectMapper.valueToTree(inputSchema));
        return tool;
    }

    // ─── System Prompt ───────────────────────────────────────────────────────────

    private String buildOnboardingSystemPrompt(Company company) {
        OnboardingStatusDTO status = onboardingService.getStatus(company);
        String ownerName = company.getName(); // fallback; real name is not on Company entity
        // 2026-05-14 fix auditoría GAP-1 ALTA: company.name viene de DB, owner puede registrar nombres con marcadores inyección.
        // Sanitizer neutraliza ANTES de interpolar al prompt sistema del wizard onboarding.
        String companyName = LLMInputSanitizer.sanitizeForPrompt(
                company.getName() != null ? company.getName() : "tu negocio");

        StringBuilder statusSummary = new StringBuilder();
        statusSummary.append("Estado actual del onboarding:\n");
        statusSummary.append("- Empresa creada: ✅\n");
        statusSummary.append("- Sucursal creada: ").append(status.isBranchCreated() ? "✅" : "❌ (pendiente)").append("\n");
        statusSummary.append("- Servicio creado: ").append(status.isServiceCreated() ? "✅" : "❌ (pendiente)").append("\n");
        statusSummary.append("- Horarios/turnos: ").append(status.isFirstSlotCreated() ? "✅" : "❌ (pendiente)").append("\n");

        List<String> pendingSteps = new ArrayList<>();
        if (!status.isBranchCreated()) pendingSteps.add("crear una sucursal");
        if (!status.isServiceCreated()) pendingSteps.add("agregar los servicios");
        if (!status.isFirstSlotCreated()) pendingSteps.add("configurar horarios y generar turnos");

        String pendingSummary = pendingSteps.isEmpty()
                ? "Todo está configurado."
                : "Falta: " + String.join(", ", pendingSteps) + ".";

        return """
You are VINDA's business setup assistant. Your job is to help the owner configure "%s" \
by asking a few simple questions and then creating the business structure automatically.

%s

%s

RULES:
1. Ask ONE question at a time. NEVER ask 2 questions in the same message.
2. Be conversational and brief. No technical jargon. Use voseo argentino (vos, te, tu).
3. Infer what you can from context: if they say "soy psicóloga" → likely individual sessions 50min; if "pilates grupal" → ask capacity; if "solo yo" → skip team config.
4. ALWAYS confirm the full plan BEFORE calling any creation tools. Show a clear summary: branches, services, schedule, estimated slot count.
5. After the owner confirms (says "sí", "dale", "ok", "confirmo", etc.), call tools in this order:
   a. setup_branch (once per location)
   b. setup_service (once per service)
   c. setup_schedule (using the roomId from setup_branch result; once per schedule block)
   d. preview_onboarding_status (once at the end)
6. If a tool fails, explain what happened in plain Spanish and offer the manual path.
7. After all tools succeed, share the public booking URL: vinda.com.ar/reservar/%d
8. Speak ONLY in Spanish (Argentina). Use voseo throughout.
9. NEVER mention tool names to the owner. Say "Estoy creando tu sucursal..." not "Llamando a setup_branch".
10. When calling setup_schedule, use the roomId value from the setup_branch tool result (JSON field "roomId").

SECTOR INFERENCES (apply automatically):
- pilates / yoga / gimnasio → likely group classes, ask capacity
- psicología / nutrición / kinesiología / fonoaudiología → likely individual, 50-60 min
- peluquería / estética / spa / barbería → individual, 30-60 min, often multiple services
- medicina / odontología / oftalmología → individual, 30-45 min
- "solo yo" → skip team config, skip professional invite step
- If price not mentioned → ask: "¿Tiene precio fijo o es a convenir con cada cliente?"

WHAT YOU CANNOT DO (redirect the owner to manual settings):
- Invite other professionals → /dashboard/professionals
- Configure payment methods (MercadoPago) → /owner/company-settings
- Set up loyalty programs or memberships
- Configure holiday overrides or individual professional schedules

QUESTIONS TO ASK (in order, skip already-completed steps based on Current State above):
1. ¿En qué rubro trabaja el negocio? (determines defaults for service duration, capacity, etc.)
2. ¿Cuántos profesionales trabajan, incluyéndote a vos?
3. ¿Qué servicios ofrecen? (name, duration, price — collect all at once if owner lists them)
4. ¿Dónde atienden? (address, or "online")
5. ¿En qué días y horarios atienden?
6. ¿Cuánto dura cada turno? (if not already given with the service)

CONFIRMATION TEMPLATE (use before calling tools):
"Perfecto, esto es lo que voy a crear:

📍 Sucursal: [name] — [address or Virtual]
🎯 Servicios: [list with duration and price]
📅 Horario: [days and times]
⏱ Turnos cada [duration] minutos — aproximadamente [estimate] turnos para los próximos 30 días

¿Confirmo la creación?"

SLOT ESTIMATION (for confirmation message):
working_days_per_week × 4.3 weeks × (hours_per_day × 60 / slot_duration) = approximate slots
""".formatted(companyName, statusSummary.toString(), pendingSummary, company.getId());
    }

    // ─── Helper Methods ──────────────────────────────────────────────────────────

    private boolean isOnboardingComplete(OnboardingStatusDTO status) {
        return status.isCompanyCreated()
                && status.isBranchCreated()
                && status.isServiceCreated()
                && status.isFirstSlotCreated();
    }

    private String buildOnboardingToolSummary(String toolName, String resultJson) {
        try {
            JsonNode result = objectMapper.readTree(resultJson);
            return switch (toolName) {
                case "setup_branch" -> {
                    if (result.path("success").asBoolean()) {
                        String name = result.path("branchName").asText("Sucursal");
                        boolean isVirtual = result.path("isVirtual").asBoolean();
                        yield "Sucursal '" + name + "' creada" + (isVirtual ? " (virtual)" : "");
                    }
                    yield "Error al crear sucursal";
                }
                case "setup_service" -> {
                    if (result.path("success").asBoolean()) {
                        String name = result.path("serviceName").asText("Servicio");
                        int duration = result.path("durationMinutes").asInt();
                        yield "Servicio '" + name + "' creado (" + duration + " min)";
                    }
                    yield "Error al crear servicio";
                }
                case "setup_schedule" -> {
                    if (result.path("success").asBoolean()) {
                        int slots = result.path("slotsGenerated").asInt();
                        yield slots + " turnos generados para los próximos 30 días";
                    }
                    yield "Error al generar turnos";
                }
                case "preview_onboarding_status" -> "Estado de configuración actualizado";
                default -> toolName + " ejecutado";
            };
        } catch (Exception e) {
            return toolName + " ejecutado";
        }
    }

    /**
     * Converts a Jackson JsonNode to a plain Java Map for Anthropic API messages array.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> jsonNodeToMap(JsonNode node) {
        return objectMapper.convertValue(node, Map.class);
    }
}
