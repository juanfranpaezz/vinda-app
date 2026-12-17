package com.vinda.vinda.exception;

import com.vinda.vinda.exception.strategy.ErrorCodeMappingStrategy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Arrays;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Global exception handler.
 * Captures all exceptions and returns appropriate HTTP responses with error codes for i18n.
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final List<ErrorCodeMappingStrategy> errorCodeStrategies;
    private final Environment environment;

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ApiError> handleEntityNotFound(EntityNotFoundException ex) {
        log.warn("Entity not found: {}", ex.getMessage());
        
        // Traducir mensaje técnico a mensaje amigable
        String friendlyMessage = translateToFriendlyMessage(ex.getMessage());
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.NOT_FOUND.value())
                .error("Recurso no encontrado")
                .code(ErrorCode.ENTITY_NOT_FOUND.getCode())
                .message(friendlyMessage)
                .build();
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(NotFoundException ex) {
        log.warn("Not found: {}", ex.getMessage());
        
        String friendlyMessage = translateToFriendlyMessage(ex.getMessage());
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.NOT_FOUND.value())
                .error("Recurso no encontrado")
                .code(ErrorCode.ENTITY_NOT_FOUND.getCode())
                .message(friendlyMessage)
                .build();
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    /**
     * Refactor flujo único de registro (2026-05-06, Q5=A): user logueado intenta crear
     * empresa sin email verificado. 412 Precondition Failed permite que el frontend
     * muestre CTA "reenviar verificación" sin desloguear al usuario.
     */
    @ExceptionHandler(EmailNotVerifiedException.class)
    public ResponseEntity<ApiError> handleEmailNotVerified(EmailNotVerifiedException ex) {
        log.warn("Email not verified for business onboarding: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.PRECONDITION_FAILED.value())
                .error("Email no verificado")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message(ex.getMessage())
                .build();
        return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED).body(error);
    }

    /**
     * Refactor flujo único de registro (2026-05-06, Q6=A V1.0): user logueado ya tiene
     * OWNER role activo (BRK-004: 1 user = 1 empresa). Mensaje genérico — el frontend
     * tiene los IDs de la empresa en el JWT (companies[]) y redirige al panel owner.
     */
    @ExceptionHandler(OwnerAlreadyExistsException.class)
    public ResponseEntity<ApiError> handleOwnerAlreadyExists(OwnerAlreadyExistsException ex) {
        log.warn("Owner already exists for business onboarding attempt: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.CONFLICT.value())
                .error("Empresa ya existe")
                .code(ErrorCode.DUPLICATE_ENTITY.getCode())
                .message(ex.getMessage())
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    /**
     * Q5=B (2026-05-11): empresa alcanzó el cap mensual de uso de IA Anthropic.
     * Mapeada a 429 Too Many Requests — mismo statusCode que rate limits per-hour para
     * que el frontend pueda manejar ambos casos con el mismo handler (mostrar mensaje
     * + sugerir esperar).
     */
    @ExceptionHandler(AnthropicMonthlyCapException.class)
    public ResponseEntity<ApiError> handleAnthropicMonthlyCap(AnthropicMonthlyCapException ex) {
        log.warn("Anthropic monthly cap reached: company={} cost=${} cap=${}",
                ex.getCompanyId(), ex.getCurrentCostUsd(), ex.getCapUsd());
        Map<String, String> details = new HashMap<>();
        details.put("companyId", String.valueOf(ex.getCompanyId()));
        details.put("currentCostUsd", ex.getCurrentCostUsd().toPlainString());
        details.put("capUsd", ex.getCapUsd().toPlainString());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.TOO_MANY_REQUESTS.value())
                .error("Tope mensual de IA alcanzado")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message("Tu empresa alcanzó el tope mensual de uso de IA ($" + ex.getCapUsd().toPlainString()
                        + " USD). El contador se renueva el primer día del próximo mes. Si necesitás más, contactá soporte.")
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(error);
    }

    /**
     * BUG-3 fix (2026-05-17): SMTP / Resend failure during registration email dispatch.
     * HTTP 503 Service Unavailable — the user account IS persisted; the upstream email
     * provider is temporarily unavailable. The user can retry via /verify-email resend.
     *
     * 503 chosen over 500 because: the failure is in an external dependency (Resend SMTP),
     * not in VINDA's internal logic. 503 correctly signals "try again later".
     * 503 over 404 (CEO suggestion): 404 implies "not found", which is semantically wrong here.
     */
    @ExceptionHandler(EmailDeliveryException.class)
    public ResponseEntity<ApiError> handleEmailDelivery(EmailDeliveryException ex) {
        log.error("Email delivery failed: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.SERVICE_UNAVAILABLE.value())
                .error("Error al enviar email")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message("No pudimos enviarte el código de verificación. Reintentá en unos minutos.")
                .build();
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ApiError> handleBadRequest(BadRequestException ex) {
        log.warn("Bad request: {}", ex.getMessage());
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Solicitud inválida")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message(ex.getMessage())
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(InvalidEntityException.class)
    public ResponseEntity<ApiError> handleInvalidEntity(InvalidEntityException ex) {
        log.warn("Invalid entity: {}", ex.getMessage());

        String rawMessage = ex.getMessage();

        // 1. Try full-message friendly translation first (handles "already exists with email: X")
        String fullTranslation = translateToFriendlyMessage(rawMessage);
        boolean wasTranslated = rawMessage != null && !fullTranslation.equals(rawMessage);

        String friendlyMessage;
        if (wasTranslated) {
            friendlyMessage = fullTranslation;
        } else if (rawMessage != null && rawMessage.contains(":")) {
            // Format "EntityName: technical detail" — strip the entity prefix and translate remainder
            String[] parts = rawMessage.split(":", 2);
            String detail = parts.length == 2 ? parts[1].trim() : rawMessage;
            friendlyMessage = translateToFriendlyMessage(detail);
        } else {
            friendlyMessage = fullTranslation;
        }

        // Detect duplicate/conflict patterns → return 409 CONFLICT.
        // Bug fix 2026-05-30: UserRegistrationStrategy throws InvalidEntityException with a
        // Spanish message ("Ya tenés una cuenta con este email...") — English-only keywords
        // missed it and the handler returned 400 instead of 409. Added Spanish equivalents.
        // Both languages checked because other callers may still throw English messages.
        boolean isDuplicate = rawMessage != null &&
                (rawMessage.toLowerCase().contains("already exists") ||
                 rawMessage.toLowerCase().contains("duplicate") ||
                 rawMessage.toLowerCase().contains("ya tenés una cuenta") ||
                 rawMessage.toLowerCase().contains("ya existe una cuenta") ||
                 rawMessage.toLowerCase().contains("ya está registrado"));

        HttpStatus httpStatus = isDuplicate ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
        String errorLabel = isDuplicate ? "Recurso duplicado" : "Datos inválidos";
        ErrorCode errorCode = isDuplicate ? ErrorCode.DUPLICATE_ENTITY : ErrorCode.INVALID_ENTITY;

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(httpStatus.value())
                .error(errorLabel)
                .code(errorCode.getCode())
                .message(friendlyMessage)
                .build();
        return ResponseEntity.status(httpStatus).body(error);
    }

    @ExceptionHandler(AppointmentOverlapException.class)
    public ResponseEntity<ApiError> handleAppointmentOverlap(AppointmentOverlapException ex) {
        log.warn("Appointment overlap: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.CONFLICT.value())
                .error("Conflicto de horarios")
                .code(ErrorCode.APPOINTMENT_OVERLAP.getCode())
                .message("El horario seleccionado ya está ocupado. Por favor, elige otro horario.")
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(InvalidScheduleException.class)
    public ResponseEntity<ApiError> handleInvalidSchedule(InvalidScheduleException ex) {
        log.warn("Invalid schedule: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Horario inválido")
                .code(ErrorCode.INVALID_SCHEDULE.getCode())
                .message(translateToFriendlyMessage(ex.getMessage()))
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(MinimumNoticeViolationException.class)
    public ResponseEntity<ApiError> handleMinimumNoticeViolation(MinimumNoticeViolationException ex) {
        log.warn("Minimum notice violation: {}", ex.getMessage());
        Map<String, String> details = new HashMap<>();
        if (ex.getMinHours() != null) {
            details.put("horasRequeridas", ex.getMinHours().toString());
        }
        if (ex.getHoursRemaining() != null) {
            details.put("horasRestantes", String.format("%.1f", ex.getHoursRemaining()));
        }
        
        String message = ex.getMinHours() != null 
            ? String.format("Debes reservar con al menos %d horas de anticipación.", ex.getMinHours())
            : "No se puede reservar con tan poca anticipación.";
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.UNPROCESSABLE_ENTITY.value())
                .error("Anticipación insuficiente")
                .code(ErrorCode.MIN_NOTICE_VIOLATION.getCode())
                .message(message)
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(error);
    }

    @ExceptionHandler(BlockedSlotException.class)
    public ResponseEntity<ApiError> handleBlockedSlot(BlockedSlotException ex) {
        log.warn("Blocked slot error: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Horario bloqueado")
                .code(ErrorCode.BLOCKED_SLOT_NOT_ALLOWED.getCode())
                .message("El horario seleccionado no está disponible. Por favor, elige otro.")
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(AppointmentOperationException.class)
    public ResponseEntity<ApiError> handleAppointmentOperation(AppointmentOperationException ex) {
        log.error("Appointment operation failed: {} for appointment id: {}", 
                ex.getOperation(), ex.getAppointmentId(), ex);
        Map<String, String> details = new HashMap<>();
        details.put("operacion", ex.getOperation());
        if (ex.getAppointmentId() != null) {
            details.put("turnoId", ex.getAppointmentId().toString());
        }
        
        Throwable cause = ex.getCause();
        boolean isBusinessRule = cause instanceof IllegalStateException
                || cause instanceof com.vinda.vinda.exception.InvalidScheduleException
                || cause instanceof com.vinda.vinda.exception.BlockedSlotException
                || cause instanceof com.vinda.vinda.exception.InvalidEntityException;

        String message;
        HttpStatus status;
        if (isBusinessRule) {
            // R-ERR-03: cause may be IllegalStateException with English or technical content (see B-1/B-4).
            // Route through translateToFriendlyMessage to guarantee Spanish output to the client.
            message = translateToFriendlyMessage(cause.getMessage());
            status = HttpStatus.CONFLICT;
        } else {
            String friendlyOp = ex.getOperation().equalsIgnoreCase("CANCEL") ? "cancelar" : 
                               ex.getOperation().equalsIgnoreCase("UPDATE") ? "actualizar" : 
                               ex.getOperation().equalsIgnoreCase("CREATE") ? "crear" : "procesar";
            message = String.format("No se pudo %s el turno. Por favor, intenta nuevamente.", friendlyOp);
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(status.value())
                .error("Error en operación de turno")
                .code(ErrorCode.APPOINTMENT_OPERATION_FAILED.getCode())
                .message(message)
                .details(details)
                .build();
        return ResponseEntity.status(status).body(error);
    }

    @ExceptionHandler(TokenCreationException.class)
    public ResponseEntity<ApiError> handleTokenCreation(TokenCreationException ex) {
        log.error("Token creation failed: {} for user id: {}", ex.getTokenType(), ex.getUserId(), ex);
        Map<String, String> details = new HashMap<>();
        details.put("tipoToken", ex.getTokenType());
        if (ex.getUserId() != null) {
            details.put("usuarioId", ex.getUserId().toString());
        }
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .error("Error al crear sesión")
                .code(ErrorCode.TOKEN_CREATION_FAILED.getCode())
                .message("Hubo un problema al iniciar sesión. Por favor, intenta nuevamente.")
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }

    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<ApiError> handleInvalidToken(InvalidTokenException ex) {
        log.warn("Invalid token: {} - {}", ex.getTokenType(), ex.getReason());

        // R-ERR-04: Token type enumeration (REFRESH/ACCESS) and raw reason strings must not be exposed
        // to clients in production — they aid token-type probing attacks. Dev-only gate mirrors generic handler.
        Map<String, String> details = null;
        if (environment != null && Arrays.stream(environment.getActiveProfiles()).anyMatch(p -> "dev".equals(p))) {
            details = new HashMap<>();
            details.put("tipoToken", ex.getTokenType());
            details.put("razon", ex.getReason());
        }

        String message = ex.getReason() != null && ex.getReason().toLowerCase().contains("expired")
            ? "Tu sesión ha expirado. Por favor, inicia sesión nuevamente."
            : "Sesión inválida. Por favor, inicia sesión nuevamente.";

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.UNAUTHORIZED.value())
                .error("Sesión inválida")
                .code(ErrorCode.INVALID_TOKEN.getCode())
                .message(message)
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(InvalidParticipantException.class)
    public ResponseEntity<ApiError> handleInvalidParticipant(InvalidParticipantException ex) {
        log.warn("Invalid participant: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Participante inválido")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message("El participante seleccionado no es válido para este turno.")
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(InvalidStatusTransitionException.class)
    public ResponseEntity<ApiError> handleInvalidStatusTransition(InvalidStatusTransitionException ex) {
        log.warn("Invalid status transition: {} from {} to {}", 
                ex.getEntityType(), ex.getCurrentStatus(), ex.getAttemptedStatus());
        Map<String, String> details = new HashMap<>();
        details.put("tipoEntidad", ex.getEntityType());
        details.put("estadoActual", ex.getCurrentStatus());
        details.put("estadoIntentado", ex.getAttemptedStatus());
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.UNPROCESSABLE_ENTITY.value())
                .error("Cambio de estado inválido")
                .code(ErrorCode.INVALID_STATUS_TRANSITION.getCode())
                .message("No se puede realizar este cambio de estado en el turno.")
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(error);
    }

    @ExceptionHandler(ConfigurationException.class)
    public ResponseEntity<ApiError> handleConfiguration(ConfigurationException ex) {
        log.error("Configuration error in {}: {}", ex.getComponent(), ex.getMessage(), ex);

        // R-ERR-04: configurationKey exposes internal config key names (e.g. "JWT_SECRET").
        // Future callers may add sensitive keys — gate early so they are never sent to prod clients.
        Map<String, String> details = null;
        if (environment != null && Arrays.stream(environment.getActiveProfiles()).anyMatch(p -> "dev".equals(p))) {
            details = new HashMap<>();
            details.put("componente", ex.getComponent());
            details.put("claveConfiguracion", ex.getConfigurationKey());
        }

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .error("Error de configuración")
                .code(ErrorCode.CONFIGURATION_ERROR.getCode())
                .message("Hay un problema con la configuración del sistema. Por favor, contacta al administrador.")
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }

    @ExceptionHandler(StrategyNotFoundException.class)
    public ResponseEntity<ApiError> handleStrategyNotFound(StrategyNotFoundException ex) {
        // P-4 SEC: Log internally but return generic 400 — do not leak internal strategy names.
        // Typical cause: caller sent an invalid role/type value (e.g. role=OWNER on public registration).
        log.warn("Strategy not found: type={}, value={}", ex.getStrategyType(), ex.getRequestedValue());

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Solicitud inválida")
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("El valor enviado no es válido para esta operación.")
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> handleIllegalState(IllegalStateException ex) {
        log.warn("Illegal state: {}", ex.getMessage());
        
        // Use Strategy Pattern to determine error code
        ErrorCode errorCode = errorCodeStrategies.stream()
                .filter(strategy -> strategy.canHandle(ex.getMessage()))
                .findFirst()
                .map(ErrorCodeMappingStrategy::getErrorCode)
                .orElse(ErrorCode.INVALID_STATUS_TRANSITION);
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.UNPROCESSABLE_ENTITY.value())
                .error("Estado inválido")
                .code(errorCode.getCode())
                .message(translateToFriendlyMessage(ex.getMessage()))
                .build();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(error);
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataIntegrity(org.springframework.dao.DataIntegrityViolationException ex) {
        String msg = ex.getMostSpecificCause().getMessage();
        log.warn("Data integrity violation: {}", msg);

        String friendlyMessage;
        HttpStatus httpStatus;
        if (msg != null && msg.contains("active_slot_key")) {
            friendlyMessage = "Ya existe un turno activo para ese profesional, sala, fecha y horario.";
            httpStatus = HttpStatus.CONFLICT;
        } else if (msg != null && (msg.contains("meeting_url") || msg.contains("UK_branch_meeting_url"))) {
            // Constraint UNIQUE de meetingUrl a nivel DB (segunda barrera — el service ya valida antes del save,
            // pero ante race condition o bypass del service este handler captura la violación a nivel DB).
            // R-46: mensaje criollo específico que le dice al owner exactamente qué hacer.
            friendlyMessage = "Ya existe una sala con ese link en tu empresa. Usá un link distinto para esta sala.";
            httpStatus = HttpStatus.CONFLICT;
        } else if (msg != null && (msg.contains("UK_branch_name") || msg.contains("branch_name_company"))) {
            // Constraint UNIQUE de nombre de branch a nivel DB (segunda barrera).
            friendlyMessage = "Ya existe una sala o sucursal con ese nombre en tu empresa. Usá un nombre distinto.";
            httpStatus = HttpStatus.CONFLICT;
        } else if (msg != null && msg.contains("Duplicate entry")) {
            friendlyMessage = "Ya existe un registro con esos datos. Por favor, verifica e intenta nuevamente.";
            httpStatus = HttpStatus.CONFLICT;
        } else {
            friendlyMessage = "Error de integridad de datos. Por favor, intenta nuevamente.";
            httpStatus = HttpStatus.UNPROCESSABLE_ENTITY;
        }

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(httpStatus.value())
                .error("Conflicto de datos")
                .code(ErrorCode.DUPLICATE_ENTITY.getCode())
                .message(friendlyMessage)
                .build();
        return ResponseEntity.status(httpStatus).body(error);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("Illegal argument: {}", ex.getMessage());

        // R-ERR-02: Entity-level invariants throw English messages (e.g. "Professional cannot be null",
        // "durationMinutes must be > 0"). translateToFriendlyMessage returns a generic Spanish fallback
        // for any message without Spanish characters, so internal Java field names never reach the client.
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Solicitud inválida")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message(translateToFriendlyMessage(ex.getMessage()))
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    /**
     * ADMIN-07 step-up auth: destructive endpoints throw this when no valid ActionToken is
     * present. HTTP 403 with errorCode STEP_UP_REQUIRED lets the frontend distinguish
     * "you're not an admin" (generic 403) from "you need to re-authenticate" (step-up modal).
     */
    @ExceptionHandler(StepUpRequiredException.class)
    public ResponseEntity<ApiError> handleStepUpRequired(StepUpRequiredException ex) {
        // Log at WARN: this is expected during normal step-up flow; not an attack on its own.
        log.warn("Step-up authentication required for action: {}", ex.getAction());
        Map<String, String> details = new HashMap<>();
        details.put("action", ex.getAction());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.FORBIDDEN.value())
                .error("Confirmación requerida")
                .code(ErrorCode.STEP_UP_REQUIRED.getCode())
                .message("Esta acción requiere verificación adicional. Por favor, confirmá tu identidad.")
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex) {
        log.warn("Access denied: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.FORBIDDEN.value())
                .error("Acceso denegado")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message("No tenés permisos para realizar esta acción.")
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiError> handleUnauthorized(UnauthorizedException ex) {
        log.warn("Unauthorized access: {}", ex.getMessage());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.UNAUTHORIZED.value())
                .error("No autorizado")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message("No tienes permisos para realizar esta acción.")
                .build();
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(InvitationException.class)
    public ResponseEntity<ApiError> handleInvitationException(InvitationException ex) {
        log.warn("Invitation error: {}", ex.getMessage());
        
        // Detectar tipo de error por prefijo
        String message = ex.getMessage();
        String friendlyMessage;
        String errorType = "INVITATION_ERROR";
        
        if (message.startsWith("USUARIO_NO_ENCONTRADO:")) {
            friendlyMessage = message.substring("USUARIO_NO_ENCONTRADO:".length());
            errorType = "USUARIO_NO_ENCONTRADO";
        } else if (message.startsWith("AUTO_INVITACION:")) {
            friendlyMessage = message.substring("AUTO_INVITACION:".length());
            errorType = "AUTO_INVITACION";
        } else if (message.startsWith("YA_EN_EMPRESA:")) {
            friendlyMessage = message.substring("YA_EN_EMPRESA:".length());
            errorType = "YA_EN_EMPRESA";
        } else {
            friendlyMessage = translateToFriendlyMessage(message);
        }
        
        Map<String, String> details = new HashMap<>();
        details.put("errorType", errorType);
        
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Error en invitación")
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message(friendlyMessage)
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationErrors(MethodArgumentNotValidException ex) {
        log.warn("Validation errors: {}", ex.getMessage());
        Map<String, String> fieldErrors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            fieldErrors.put(fieldName, errorMessage);
        });

        // Construir un mensaje descriptivo con los errores reales de cada campo
        String descriptiveMessage = fieldErrors.isEmpty()
                ? "Error de validación en los datos enviados."
                : fieldErrors.values().stream()
                        .distinct()
                        .collect(java.util.stream.Collectors.joining("; "));

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Error de validación")
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message(descriptiveMessage)
                .details(fieldErrors)
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleJsonParseError(HttpMessageNotReadableException ex) {
        log.error("JSON parse error: {}", ex.getMessage(), ex);
        
        String userMessage = "Error al procesar los datos enviados. Verifica que el formato sea correcto.";
        
        // Intentar extraer mensaje más específico sin exponer detalles técnicos
        if (ex.getCause() != null) {
            String causeMessage = ex.getCause().getMessage();
            if (causeMessage != null) {
                if (causeMessage.contains("Cannot deserialize")) {
                    userMessage = "Error de formato en los datos enviados. Verificá que los valores sean del tipo correcto.";
                } else if (causeMessage.contains("Cannot construct")) {
                    userMessage = "Error al procesar los datos. Verificá que todos los campos requeridos estén presentes.";
                }
            }
        }
        
        // Only include technical details in dev profile to avoid leaking internal info
        Map<String, String> details = null;
        if (environment != null && Arrays.stream(environment.getActiveProfiles()).anyMatch(p -> "dev".equals(p))) {
            details = new HashMap<>();
            details.put("technicalError", ex.getMessage() != null ? ex.getMessage() : "Unknown JSON error");
            details.put("hint", "Verifica que los datos enviados tengan el formato correcto (fechas, horas, IDs numéricos)");
        }

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Datos inválidos")
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message(userMessage)
                .details(details)
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(NotificationException.class)
    public ResponseEntity<ApiError> handleNotificationException(NotificationException ex) {
        log.warn("Notification error: {}", ex.getMessage());

        String msg = ex.getMessage() != null ? ex.getMessage() : "";
        boolean isNotFound = msg.toLowerCase().contains("not found");
        boolean isForbidden = msg.toLowerCase().contains("permission") || msg.toLowerCase().contains("permiso");

        HttpStatus status = isForbidden ? HttpStatus.FORBIDDEN
                : isNotFound ? HttpStatus.NOT_FOUND
                : HttpStatus.BAD_REQUEST;

        String errorLabel = isForbidden ? "Acceso denegado"
                : isNotFound ? "Notificación no encontrada"
                : "Error de notificación";

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(status.value())
                .error(errorLabel)
                .code(isNotFound ? ErrorCode.ENTITY_NOT_FOUND.getCode() : ErrorCode.INVALID_ENTITY.getCode())
                .message(translateToFriendlyMessage(msg))
                .build();
        return ResponseEntity.status(status).body(error);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> handleResponseStatus(ResponseStatusException ex) {
        log.warn("ResponseStatus: {} - {}", ex.getStatusCode(), ex.getReason());

        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;

        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .code(ErrorCode.INVALID_ENTITY.getCode())
                .message(ex.getReason() != null ? ex.getReason() : "Error en la solicitud.")
                .build();
        return ResponseEntity.status(status).body(error);
    }

    /**
     * Handles cases where a path variable or request parameter cannot be converted
     * to the expected type (e.g. /services/abc where Long is expected).
     * Returns 400 instead of letting Spring throw a 500.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Type mismatch for parameter '{}': value='{}' expected type={}",
                ex.getName(), ex.getValue(),
                ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "unknown");
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Parámetro inválido")
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("El valor '" + ex.getValue() + "' no es válido para el parámetro '" + ex.getName() + "'.")
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    /**
     * Handles unsupported Content-Type (e.g. text/plain where application/json is required).
     * Returns 415 instead of 500.
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiError> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex) {
        log.warn("Unsupported media type: {}", ex.getContentType());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.UNSUPPORTED_MEDIA_TYPE.value())
                .error("Tipo de contenido no soportado")
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("El tipo de contenido '" + ex.getContentType() + "' no está soportado. Use application/json.")
                .build();
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(error);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingParam(MissingServletRequestParameterException ex) {
        log.warn("Missing required parameter: {}", ex.getParameterName());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Parámetro requerido faltante")
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("Falta el parámetro requerido: " + ex.getParameterName())
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    /**
     * C-01 (pentest 2026-04-23): HEAD on POST-only endpoints returned 500 (empty body, noisy logs).
     * Returns 405 Method Not Allowed + Allow header with the real supported methods from Spring's dispatcher.
     * ex.getSupportedHttpMethods() is accurate per-endpoint — no hardcoding needed.
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        log.warn("HTTP method not supported: {} — supported: {}", ex.getMethod(), ex.getSupportedMethods());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.METHOD_NOT_ALLOWED.value())
                .error("Método no permitido")
                .code(ErrorCode.VALIDATION_FAILED.getCode())
                .message("El método HTTP '" + ex.getMethod() + "' no está permitido para este recurso.")
                .build();
        // Include Allow header so clients (and pentest scanners) see the real supported methods
        String allowHeader = ex.getSupportedHttpMethods() != null
                ? ex.getSupportedHttpMethods().stream()
                        .map(org.springframework.http.HttpMethod::name)
                        .collect(java.util.stream.Collectors.joining(", "))
                : (ex.getSupportedMethods() != null ? String.join(", ", ex.getSupportedMethods()) : "");
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .header("Allow", allowHeader)
                .body(error);
    }

    /**
     * P-3 SEC: Handles requests to non-existent paths.
     * Spring Boot 3.x throws NoResourceFoundException (not NoHandlerFoundException).
     * Returns 404 instead of letting it bubble to the generic 500 handler.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNoResourceFound(NoResourceFoundException ex) {
        log.warn("No resource found: {}", ex.getResourcePath());
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.NOT_FOUND.value())
                .error("Recurso no encontrado")
                .code(ErrorCode.ENTITY_NOT_FOUND.getCode())
                .message("El recurso solicitado no existe.")
                .build();
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGenericException(Exception ex) {
        log.error("Unexpected error: ", ex);
        Map<String, String> details = null;
        if (environment != null && Arrays.stream(environment.getActiveProfiles()).anyMatch(p -> "dev".equals(p))) {
            details = new HashMap<>();
            details.put("exception", ex.getClass().getName());
            details.put("message", ex.getMessage() != null ? ex.getMessage() : "");
            if (ex.getCause() != null) {
                details.put("cause", ex.getCause().getClass().getName() + ": " + (ex.getCause().getMessage() != null ? ex.getCause().getMessage() : ""));
            }
        }
        ApiError error = ApiError.builder()
                .timestamp(LocalDateTime.now())
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .error("Error interno del servidor")
                .code(ErrorCode.INTERNAL_SERVER_ERROR.getCode())
                .message("Ha ocurrido un error inesperado. Por favor, contacta al administrador o intenta nuevamente.")
                .details(details)
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }
    
    /**
     * Traduce mensajes técnicos a mensajes amigables para el usuario.
     * Aplica Strategy Pattern para determinar el mensaje apropiado.
     */
    private String translateToFriendlyMessage(String technicalMessage) {
        if (technicalMessage == null) {
            return "Ha ocurrido un error. Por favor, intenta nuevamente.";
        }
        
        String lowerMsg = technicalMessage.toLowerCase();
        
        // Usuario no encontrado
        if (lowerMsg.contains("useraccount") && (lowerMsg.contains("not found") || lowerMsg.contains("no encontrado"))) {
            if (lowerMsg.contains("email")) {
                return "No existe una cuenta con ese correo electrónico. Por favor, verifica el email o regístrate.";
            }
            return "Usuario no encontrado. Por favor, verifica tus datos.";
        }
        
        // Credenciales inválidas
        if (lowerMsg.contains("invalid email or password") || lowerMsg.contains("credencial")) {
            return "Correo electrónico o contraseña incorrectos. Por favor, intenta nuevamente.";
        }
        
        // Profesional no encontrado
        if (lowerMsg.contains("professionalprofile") && lowerMsg.contains("not found")) {
            return "Profesional no encontrado. Por favor, verifica los datos.";
        }
        
        // Cliente no encontrado
        if (lowerMsg.contains("clientprofile") && lowerMsg.contains("not found")) {
            return "Cliente no encontrado. Por favor, verifica los datos.";
        }
        
        // Empresa no encontrada
        if (lowerMsg.contains("company") && lowerMsg.contains("not found")) {
            return "Empresa no encontrada. Por favor, verifica los datos.";
        }
        
        // Turno no encontrado
        if (lowerMsg.contains("appointment") && lowerMsg.contains("not found")) {
            return "Turno no encontrado. Es posible que haya sido cancelado.";
        }
        
        // Email duplicado
        if (lowerMsg.contains("email") && (lowerMsg.contains("already exists") || lowerMsg.contains("duplicate"))) {
            return "Ya existe una cuenta con este email. ¿Querés iniciar sesión?";
        }
        
        // Token inválido
        if (lowerMsg.contains("token") && (lowerMsg.contains("invalid") || lowerMsg.contains("expired"))) {
            return "Tu sesión ha expirado. Por favor, inicia sesión nuevamente.";
        }
        
        // Permisos insuficientes
        if (lowerMsg.contains("unauthorized") || lowerMsg.contains("no autorizado")) {
            return "No tienes permisos para realizar esta acción.";
        }
        
        // Si no hay traducción específica, determinar si el mensaje ya está en español o es técnico inglés.
        //
        // Heurística anterior (bug 2026-05-17): detectar inglés con "tiene letras latinas y no tiene tildes".
        // Eso era demasiado agresivo — mensajes criollos válidos como "Usá el link de Zoom o Teams." no tienen
        // tildes en todas las palabras y se reemplazaban por el genérico, causando los "warnings inespecíficos"
        // que reportó el CEO en turno 4.
        //
        // Heurística corregida: un mensaje es técnico inglés (necesita reemplazo) si:
        //   (a) No tiene NINGUNA tilde/ñ (sin acentos en absoluto), Y
        //   (b) Tiene patrones de Java técnico: camelCase de clase (mayúscula interior),
        //       o keywords Java/HTTP ("null", "not found", "already exists", "must be", "cannot", "invalid entity"),
        //       o contiene ":" con texto tipo "SomeClass: detail"
        // Mensajes criollos con palabras técnicas (Zoom, Teams, https) se pasan tal cual.
        boolean hasNoSpanishAccents = !technicalMessage.matches(".*[áéíóúñÁÉÍÓÚÑüÜ].*");
        boolean looksLikeJavaTechnical = hasNoSpanishAccents && (
                lowerMsg.contains("not found") ||
                lowerMsg.contains("already exists") ||
                lowerMsg.contains("must be") ||
                lowerMsg.contains("cannot be null") ||
                lowerMsg.contains("cannot be empty") ||
                lowerMsg.contains("is required") ||
                lowerMsg.contains("invalid entity") ||
                lowerMsg.contains("null pointer") ||
                // CamelCase de clase Java: ej "UserAccount", "BranchService", "AppointmentId"
                technicalMessage.matches(".*[a-z][A-Z].*")
        );
        if (looksLikeJavaTechnical) {
            // Mensaje técnico Java en inglés — reemplazar por genérico criollo.
            return "Ha ocurrido un error. Por favor, intenta nuevamente o contacta al soporte.";
        }

        return technicalMessage;
    }
}

