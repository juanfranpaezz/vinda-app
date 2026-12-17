package com.vinda.vinda.model.dto.company.settings;

/**
 * Request para configurar el flujo de confirmación manual de reservas (V1.0 Laura).
 *
 * Todos los campos son nullable: solo se actualizan los campos enviados.
 * @see ManualConfirmConfigResponse para la respuesta correspondiente.
 */
public record ManualConfirmConfigRequest(

        /**
         * Activa el modo de confirmación manual: el turno queda PENDING hasta que
         * un coordinador llame al cliente y confirme manualmente.
         * false (default) = comportamiento actual de todas las empresas existentes.
         */
        Boolean manualConfirmationRequired,

        // CEO 2026-05-29: requiresClientAccount eliminado del request DTO.
        // Decisión: "siempre requerirán cuenta". El modo invitado (cuenta ghost V1.1) quedó
        // descartado. Si una request V1.0 mandaba el campo, Jackson lo ignora silenciosamente
        // (no hay @JsonIgnoreProperties strict). Company.requiresClientAccount sigue existiendo
        // como campo legacy defensive (Builder.Default true) — nunca se setea desde este endpoint.

        /**
         * Mensaje mostrado al cliente post-reserva en estado PENDING.
         * Max 2000 chars. Ej: "Te contactaremos en 24hs para confirmar tu turno."
         */
        String postBookingMessage,

        /**
         * Mensaje de bienvenida en la pantalla de reserva (antes de confirmar).
         * Max 1000 chars. Ej: "Reservas sujetas a disponibilidad. Andy te confirma por WhatsApp."
         */
        String bookingWelcomeMessage,

        /**
         * Nombre del coordinador que contacta al cliente. Ej: "Andy".
         * Max 100 chars.
         */
        String coordinatorName,

        /**
         * WhatsApp del coordinador en formato E.164. Ej: "+5491112345678".
         * Validado en Company.validateBookingWindow(). NUNCA en APIs públicas.
         * Max 20 chars.
         */
        String coordinatorWhatsapp,

        /**
         * Horas antes de expirar un turno PENDING_MANUAL sin confirmación del coordinador.
         * Default 48hs. El scheduler libera el slot al expirar.
         * <p>
         * CM2 (CEO 2026-05-23 voto B): la SEMÁNTICA NULL de este campo se mantiene como
         * PATCH (no tocar lo guardado) para retrocompat con MC3. Para EXPLÍCITAMENTE setear
         * "sin expiración", el owner envía disablePendingManualExpiry=true (campo separado abajo).
         */
        Integer pendingManualExpiryHours,

        /**
         * CM2 (CEO 2026-05-23 voto B): si TRUE, el campo pendingManualExpiryHours se persiste
         * como null (= "sin expiración automática"). El scheduler skipea esa empresa.
         * Diseño: campo separado del Integer para distinguir "no cambiar" (null) vs "opt-out
         * explícito" (true) — los records de Java no soportan distinguir absent vs null nativamente.
         * <p>
         * Casos:
         *  - disablePendingManualExpiry=true                            → backend setea null.
         *  - disablePendingManualExpiry=false + pendingManualExpiryHours=N → backend setea N.
         *  - disablePendingManualExpiry=null/absent + pendingManualExpiryHours=N → backend setea N.
         *  - disablePendingManualExpiry=null/absent + pendingManualExpiryHours=null → no toca nada.
         */
        Boolean disablePendingManualExpiry

) {}
