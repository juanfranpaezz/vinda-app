package com.vinda.vinda.model.dto.dynamicslots;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.vinda.vinda.model.enums.Weekday;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para una regla de horario por servicio.
 *
 * Usado tanto en request (PUT batch) como en response (GET).
 *
 * NOTA Jackson+Lombok serialización de boolean isXxx (Wave SD-2 root-cause fix 2026-05-28):
 *   Patrón usado: Boolean wrapper (NO primitivo boolean) + @JsonProperty("isActive").
 *
 *   Por qué Boolean wrapper en vez de boolean primitivo:
 *     - `boolean isActive` (primitivo) + Lombok @Data → getter `isActive()`. Jackson aplica
 *       JavaBeans rule "strip is-prefix for boolean primitive getter" → property name `active`.
 *       Si encima ponés @JsonProperty("isActive") en el FIELD, Jackson termina emitiendo AMBAS
 *       keys en el JSON: `isActive` (del field annotation) Y `active` (del getter inferido).
 *       Esto rompe el round-trip y al deserializar Jackson puede leer cualquiera (no determinístico).
 *     - `Boolean isActive` (wrapper) + Lombok @Data → getter `getIsActive()`. Jackson NO aplica
 *       el strip-prefix para wrappers (regla solo para primitivos). Property name = `isActive` natural.
 *       Con @JsonProperty("isActive") encima queda explícito y robusto. Emite UNA sola key.
 *
 *   Patrón ya ocurrió 3 veces en el repo (TierPreview, OnboardingChat, TeamMember) — todos
 *   esos casos eran Boolean wrapper y se resolvieron solo agregando @JsonProperty. Este caso
 *   (boolean primitivo) requirió el fix adicional de cambiar el tipo a wrapper.
 *   Ver feedback_jackson_lombok_boolean_is_serializacion.md
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceScheduleRuleDTO {

    /** ID de la rule (null en requests de creación, presente en responses). */
    private Long id;

    /**
     * Día de la semana.
     * En JSON: "MONDAY", "TUESDAY", etc. (EnumType.STRING en entidad).
     */
    @NotNull(message = "El día de la semana es obligatorio")
    private Weekday weekday;

    /**
     * Inicio del rango (HH:mm).
     * NULL = "todo el horario del profesional ese día" (sin restricción).
     * Si startTime es null, endTime también debe ser null (validado en service).
     */
    private LocalTime startTime;

    /**
     * Fin del rango (HH:mm, exclusive al generar slots).
     * NULL = "todo el horario del profesional ese día".
     */
    private LocalTime endTime;

    /**
     * Estado activo de la rule.
     *
     * Tipo Boolean (wrapper) — NO boolean primitivo — para evitar el bug Jackson+Lombok
     * de dual-key serialization (`isActive` + `active`). Ver Javadoc de clase arriba.
     *
     * @JsonProperty("isActive") explicit aunque con wrapper sería el default natural —
     * marker para futuras refactorings que no toquen el wire-format por accidente.
     *
     * @Builder.Default Boolean.TRUE → si el frontend NO manda el campo (omitted), Jackson
     * deserializa null y eso es OK para el service que solo lee este DTO para upsert
     * (siempre se persiste active=true en el service). Si el frontend manda explícito
     * false, el null-safety del service decide (actualmente lo ignora — cross-scope SD-1).
     */
    @JsonProperty("isActive")
    @Builder.Default
    private Boolean isActive = Boolean.TRUE;

    /**
     * Duración override del slot para esta rule específica.
     *
     * NULL = usa Service.durationMinutes (backward compat — comportamiento previo intacto).
     * Non-null = usa este valor en lugar del global. Validado en DynamicSlotsServiceImpl (> 0).
     *
     * Opcional en requests: el frontend puede omitirlo o mandarlo null para mantener el global.
     * Presente en responses: indica si la rule tiene una duración propia o hereda el global.
     *
     * CEO Q5=A 2026-05-26: override por-rule, NO modifica el servicio global.
     *
     * @Positive: defensa en profundidad — si un caller bypasea el service y persiste el DTO
     *   directamente vía otro flujo, Bean Validation rechaza valores ≤ 0 antes de persistir.
     *   La validación equivalente en DynamicSlotsServiceImpl.saveScheduleRules sigue presente
     *   por backward compat (mensaje custom + tira IllegalArgumentException). NULL permitido
     *   intencionalmente: @Positive no se dispara para null (= fallback a Service.durationMinutes).
     */
    @Positive(message = "La duración del slot debe ser mayor a 0 minutos")
    private Integer slotDurationOverrideMinutes;

    /**
     * Factory para response (mapeo desde entidad).
     *
     * entity.isActive() retorna boolean primitivo (entity sigue siendo primitivo internamente
     * porque NO viaja por JSON — solo se persiste). El autoboxing a Boolean es seguro y
     * preserva el valor.
     */
    public static ServiceScheduleRuleDTO fromEntity(com.vinda.vinda.model.entity.ServiceScheduleRule entity) {
        return ServiceScheduleRuleDTO.builder()
                .id(entity.getId())
                .weekday(entity.getWeekday())
                .startTime(entity.getStartTime())
                .endTime(entity.getEndTime())
                .isActive(entity.isActive()) // boolean primitivo → Boolean wrapper (autoboxing seguro)
                // slotDurationOverrideMinutes: null si no configurado (backward compat — servicio global aplica)
                .slotDurationOverrideMinutes(entity.getSlotDurationOverrideMinutes())
                .build();
    }
}
