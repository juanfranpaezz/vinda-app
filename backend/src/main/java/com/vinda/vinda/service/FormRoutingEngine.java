package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.form.FormSubmitDTO;
import com.vinda.vinda.model.entity.RoutingRule;

import java.util.List;

/**
 * Motor de routing para formularios condicionales (LF-8 2026-04-28).
 *
 * Evalúa las reglas de un formulario contra las respuestas del cliente y retorna
 * la primera regla que coincide (ordenadas por priority ASC).
 * Si ninguna regla coincide, retorna null.
 *
 * Contrato de seguridad:
 * - NO usa eval() ni reflection dinámica.
 * - El DSL conditionJson tiene un set de operadores ALLOWLIST estricto: AND, OR, condition.
 * - Cualquier operator desconocido = la condición no se cumple (fail-closed).
 * - El parser es determinístico: mismo input → mismo output siempre.
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
public interface FormRoutingEngine {

    /**
     * Evalúa las reglas de routing contra las respuestas del cliente.
     * Retorna la PRIMERA regla que coincide (backward compat).
     *
     * @param answers   Lista de respuestas del cliente (questionId → answer).
     * @param rules     Lista de reglas ordenadas por priority ASC.
     * @return          La primera regla que coincide, o null si ninguna coincide.
     */
    RoutingRule resolve(List<FormSubmitDTO.AnswerDTO> answers, List<RoutingRule> rules);

    /**
     * Evalúa TODAS las reglas de routing contra las respuestas del cliente.
     *
     * Flujo Laura V1.0 (2026-05-22 / EJE E9): para construir las listas de
     * filteredServiceIds y filteredProfessionalIds se necesitan TODAS las reglas
     * que coinciden, no solo la primera. El resultado es la unión de targets de
     * todas las reglas matcheadas en orden de priority ASC.
     *
     * La semántica de resolve() (primera regla) se mantiene intacta para backward compat;
     * resolveAll() es la extensión usada solo por el nuevo flujo.
     *
     * @param answers   Lista de respuestas del cliente (questionId → answer).
     * @param rules     Lista de reglas ordenadas por priority ASC.
     * @return          Lista (posiblemente vacía) de todas las reglas que coinciden.
     *                  Nunca null — retorna lista vacía si ninguna coincide.
     */
    List<RoutingRule> resolveAll(List<FormSubmitDTO.AnswerDTO> answers, List<RoutingRule> rules);
}
