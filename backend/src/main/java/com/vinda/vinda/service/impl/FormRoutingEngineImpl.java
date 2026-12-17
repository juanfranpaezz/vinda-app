package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.form.FormSubmitDTO;
import com.vinda.vinda.model.entity.RoutingRule;
import com.vinda.vinda.service.FormRoutingEngine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementación del motor de routing (LF-8 2026-04-28).
 *
 * DSL conditionJson — formato allowlist:
 *
 * Condición simple:
 * { "questionId": 1, "answer": "primera_vez" }
 *
 * Condición AND (todas deben cumplirse):
 * { "operator": "AND", "conditions": [ { "questionId": 1, "answer": "si" }, { "questionId": 2, "answer": "laura" } ] }
 *
 * Condición OR (al menos una debe cumplirse):
 * { "operator": "OR", "conditions": [ { "questionId": 1, "answer": "primera_vez" }, { "questionId": 1, "answer": "segunda_vez" } ] }
 *
 * Reglas de evaluación:
 * 1. Las reglas se evalúan en orden por priority ASC (menor priority = mayor precedencia).
 * 2. EC-20: si dos reglas tienen el mismo priority, gana la de menor id (DB row order → SQL ORDER BY priority ASC, id ASC).
 * 3. Si conditionJson es null → la regla coincide siempre (catch-all).
 * 4. Operators desconocidos → fail-closed (la condición NO se cumple). NO eval().
 * 5. Comparación de respuestas: case-insensitive, trim de espacios.
 *
 * Seguridad:
 * - Solo ObjectMapper para parseo — NO eval(), NO SpEL, NO reflection dinámica.
 * - Operators desconocidos → return false (fail-closed).
 * - Máximo 50 condiciones anidadas por regla (previene DoS por parsing recursivo profundo).
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FormRoutingEngineImpl implements FormRoutingEngine {

    private final ObjectMapper objectMapper;

    // Límite de condiciones anidadas para prevenir DoS (regla con 10.000 condiciones)
    private static final int MAX_CONDITIONS = 50;

    @Override
    public RoutingRule resolve(List<FormSubmitDTO.AnswerDTO> answers, List<RoutingRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return null;
        }

        // Construir mapa questionId -> answer para lookup O(1)
        Map<Long, String> answerMap = buildAnswerMap(answers);

        for (RoutingRule rule : rules) {
            try {
                if (matches(rule.getConditionJson(), answerMap)) {
                    log.debug("Routing rule '{}' (id={}, priority={}) matched", rule.getRuleName(), rule.getId(), rule.getPriority());
                    return rule;
                }
            } catch (Exception e) {
                // Fail-closed: si no se puede parsear el conditionJson, la regla no aplica.
                // Log como WARN para que el owner sepa que la regla tiene un DSL inválido.
                log.warn("RoutingRule id={} conditionJson invalid, skipping (fail-closed): {}", rule.getId(), e.getMessage());
            }
        }

        log.debug("No routing rule matched for {} answers", answers == null ? 0 : answers.size());
        return null;
    }

    @Override
    public List<RoutingRule> resolveAll(List<FormSubmitDTO.AnswerDTO> answers, List<RoutingRule> rules) {
        // Retorna lista vacía (nunca null) — el caller puede hacer isEmpty() sin NPE
        if (rules == null || rules.isEmpty()) {
            return new ArrayList<>();
        }

        // Reusar el mismo mapa de respuestas; resolveAll comparte la misma lógica de evaluación
        // que resolve() — solo difiere en "detener en primera" vs "coleccionar todas"
        Map<Long, String> answerMap = buildAnswerMap(answers);
        List<RoutingRule> matched = new ArrayList<>();

        for (RoutingRule rule : rules) {
            try {
                if (matches(rule.getConditionJson(), answerMap)) {
                    log.debug("Routing rule '{}' (id={}, priority={}) matched (resolveAll)", rule.getRuleName(), rule.getId(), rule.getPriority());
                    matched.add(rule);
                }
            } catch (Exception e) {
                // Mismo fail-closed que resolve(): regla con DSL inválido no cuenta como match
                log.warn("RoutingRule id={} conditionJson invalid, skipping (fail-closed, resolveAll): {}", rule.getId(), e.getMessage());
            }
        }

        log.debug("resolveAll: {} rule(s) matched out of {} total", matched.size(), rules.size());
        return matched;
    }

    /**
     * Construye mapa de respuestas questionId → answer para lookup O(1).
     * Si hay múltiples respuestas para el mismo questionId, se usa la última (EC-21: ignorar graciosamente).
     */
    private Map<Long, String> buildAnswerMap(List<FormSubmitDTO.AnswerDTO> answers) {
        Map<Long, String> map = new HashMap<>();
        if (answers == null) return map;
        for (FormSubmitDTO.AnswerDTO a : answers) {
            if (a.getQuestionId() != null && a.getAnswer() != null) {
                map.put(a.getQuestionId(), a.getAnswer().trim());
            }
        }
        return map;
    }

    /**
     * Evalúa si conditionJson se cumple contra el mapa de respuestas.
     *
     * Casos:
     * - conditionJson null → true (catch-all: la regla siempre aplica).
     * - conditionJson con "operator" → evaluar condiciones compuestas AND/OR.
     * - conditionJson con "questionId" → evaluar condición simple.
     * - Operator desconocido → false (fail-closed).
     */
    private boolean matches(String conditionJson, Map<Long, String> answerMap) throws JsonProcessingException {
        if (conditionJson == null || conditionJson.isBlank()) {
            // null conditionJson = catch-all (la regla aplica a todos)
            return true;
        }

        JsonNode node = objectMapper.readTree(conditionJson);
        return evaluateNode(node, answerMap, 0);
    }

    /**
     * Evaluación recursiva del DSL allowlist.
     * depth <= MAX_CONDITIONS para prevenir DoS por recursión profunda.
     *
     * Allowlist de operadores: AND, OR.
     * Hojas del árbol: { "questionId": N, "answer": "valor" }.
     * Cualquier otro campo/operator → fail-closed (false).
     */
    private boolean evaluateNode(JsonNode node, Map<Long, String> answerMap, int depth) {
        if (depth > MAX_CONDITIONS) {
            // Prevenir DoS por parsing de árboles JSON profundos
            log.warn("FormRoutingEngine: conditionJson exceeded MAX_CONDITIONS={}, failing closed", MAX_CONDITIONS);
            return false;
        }

        if (node.has("operator")) {
            String operator = node.get("operator").asText("").toUpperCase();
            JsonNode conditions = node.get("conditions");
            if (conditions == null || !conditions.isArray()) {
                // Operador sin condiciones → fail-closed
                return false;
            }

            if ("AND".equals(operator)) {
                // FIX-INT1 (F-02 2026-05-22): AND vacío → fail-closed (false), NO vacuous truth (true).
                // El comportamiento matemático "AND de cero condiciones es true" es contra-intuitivo para
                // owners no-tech (Laura) — si un owner crea una regla AND vacía en el wizard sin querer,
                // el comportamiento vacuous-truth la convierte en catch-all silenciosa, ruteando todas
                // las reservas a esa regla. Principio de menor sorpresa: regla vacía = inactiva (fail-closed).
                // Si el owner quiere catch-all, debe usar conditionJson=null (sin operator) — semántica explícita.
                if (conditions.size() == 0) {
                    log.warn("FormRoutingEngine: AND con conditions=[] (fail-closed, no vacuous truth)");
                    return false;
                }
                // Todas las condiciones deben cumplirse
                for (JsonNode child : conditions) {
                    if (!evaluateNode(child, answerMap, depth + 1)) {
                        return false;
                    }
                }
                return true;
            } else if ("OR".equals(operator)) {
                // Al menos una condición debe cumplirse
                for (JsonNode child : conditions) {
                    if (evaluateNode(child, answerMap, depth + 1)) {
                        return true;
                    }
                }
                return false; // OR vacío = false
            } else {
                // Operator desconocido → fail-closed (NO eval, NO reflection)
                log.warn("FormRoutingEngine: unknown operator '{}', failing closed", operator);
                return false;
            }
        }

        if (node.has("questionId") && node.has("answer")) {
            // Condición simple: comparar respuesta del cliente
            long questionId = node.get("questionId").asLong(-1L);
            String expectedAnswer = node.get("answer").asText("").trim();

            if (questionId < 0) {
                return false; // questionId inválido → fail-closed
            }

            String actualAnswer = answerMap.get(questionId);
            if (actualAnswer == null) {
                // El cliente no respondió esta pregunta → la condición no se cumple
                return false;
            }

            // Comparación case-insensitive + trim (feedback UX: "Primera_vez" == "primera_vez")
            return actualAnswer.equalsIgnoreCase(expectedAnswer);
        }

        // Nodo con estructura desconocida → fail-closed
        log.warn("FormRoutingEngine: unknown conditionJson node structure, failing closed");
        return false;
    }
}
