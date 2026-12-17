/**
 * RoutingMatrix — tabla visual de routing rules.
 *
 * Estructura (psicología flujo Laura):
 *   - 2 tablas separadas: una para "Servicios" y otra para "Profesionales".
 *     Razón: una misma respuesta puede mapear A 1 servicio + N profesionales, o subconjuntos.
 *     Mostrar ambos en la misma matriz confunde (¿el checkbox marca servicio o profesional?).
 *   - Filas = OPCIONES de las preguntas SINGLE_CHOICE / MULTI_CHOICE.
 *     Cada fila etiquetada con: "Pregunta N — Opción X" (contexto que cliente verá al elegir).
 *   - Columnas = servicios activos (tabla 1) y profesionales (tabla 2).
 *   - Cada celda = checkbox que crea/borra `RoutingRule`:
 *     * marcado → existe RoutingRule con conditionJson={"questionId":Q,"answer":"value"} + resolvedServiceId=S
 *     * desmarcado → NO existe esa RoutingRule (DELETE si estaba)
 *   - Si una opción no tiene ningún check marcado → el routing es "vacío" para esa respuesta
 *     (el cliente queda sin filtro = ve TODOS los servicios/profesionales).
 *
 * Empty state si no hay preguntas con opciones (TEXT/BOOLEAN no routean).
 * Tooltip explicativo arriba del primer load.
 *
 * EJE 17 — Flujo Laura V1.0 (2026-05-22).
 *
 * Props:
 *   questions       FormQuestionDTO.Response[]
 *   routingRules    RoutingRuleDTO.Response[]
 *   services        Array<{id, name, isActive}>
 *   professionals   Array<{id, fullName, isActive}> — shape: TeamMemberDTO o ProfessionalProfile-like
 *   onAddRule       (payload) => Promise<RoutingRuleDTO.Response>
 *   onDeleteRule    (ruleId) => Promise<void>
 *   onAfterChange   () => void  // refresh rules tras mutación
 */
import React, { useMemo, useState } from 'react';

/**
 * Empty state inline — replica del de QuestionList.jsx.
 * R-46: NO uso ui/EmptyState porque importa prop-types y no está disponible como dep.
 */
const InlineEmptyState = ({ icon, title, description }) => (
  <div style={{
    display: 'flex',
    flexDirection: 'column',
    alignItems: 'center',
    justifyContent: 'center',
    padding: '3rem 1.5rem',
    textAlign: 'center',
  }}>
    {icon && (
      <div style={{
        marginBottom: '1rem',
        color: 'var(--color-text-tertiary)',
        fontSize: '3rem',
        lineHeight: 1,
      }} aria-hidden="true">
        {icon}
      </div>
    )}
    <h3 style={{
      margin: 0,
      marginBottom: '0.5rem',
      fontSize: 'var(--text-lg)',
      fontWeight: 600,
      color: 'var(--color-text)',
      lineHeight: 1.3,
    }}>{title}</h3>
    {description && (
      <p style={{
        margin: 0,
        fontSize: 'var(--text-sm)',
        color: 'var(--color-text-secondary)',
        lineHeight: 1.5,
        maxWidth: '420px',
      }}>{description}</p>
    )}
  </div>
);

const TYPES_WITH_OPTIONS = new Set(['SINGLE_CHOICE', 'MULTI_CHOICE']);

/**
 * Parsea conditionJson y devuelve { questionId, answer } si el formato es simple.
 * Acepta tanto el formato simple ({questionId, answer}) como el AND/OR wrapper.
 * R-46: en V1.0 wizard solo genera formato simple — el parser tolera ambos por backward compat.
 * Returns null si no se puede parsear.
 */
const parseSimpleCondition = (conditionJson) => {
  if (!conditionJson) return null;
  try {
    const obj = typeof conditionJson === 'string' ? JSON.parse(conditionJson) : conditionJson;
    // Caso 1: formato simple { questionId, answer }
    if (obj.questionId != null && obj.answer != null) {
      return { questionId: Number(obj.questionId), answer: String(obj.answer) };
    }
    // Caso 2: AND/OR wrapper con UNA condición — extraer la simple
    if (obj.conditions && Array.isArray(obj.conditions) && obj.conditions.length === 1) {
      const c = obj.conditions[0];
      if (c.questionId != null && c.answer != null) {
        return { questionId: Number(c.questionId), answer: String(c.answer) };
      }
    }
    return null;
  } catch {
    return null;
  }
};

const RoutingMatrix = ({
  questions = [],
  routingRules = [],
  services = [],
  professionals = [],
  onAddRule,
  onDeleteRule,
  onAfterChange,
}) => {
  // Pendientes pendientes de mutación (loading per cell)
  const [pendingCells, setPendingCells] = useState(new Set());

  // Lista de "filas" = todas las opciones de todas las preguntas con opciones
  // Cada fila tiene: questionId, questionText, questionIdx (1-based), optionId, optionText, optionValue
  const rows = useMemo(() => {
    const out = [];
    questions
      .filter((q) => TYPES_WITH_OPTIONS.has(q.questionType))
      .forEach((q, qIdx) => {
        (q.options || []).forEach((opt) => {
          out.push({
            questionId: q.id,
            questionIdx: qIdx + 1,
            questionText: q.questionText,
            optionId: opt.id,
            optionText: opt.optionText,
            optionValue: opt.optionValue,
          });
        });
      });
    return out;
  }, [questions]);

  // Index de rules para lookup O(1) por (questionId, answer, resolvedServiceId) / (questionId, answer, resolvedProfessionalId)
  // Map<"qId|answer|svc:ID" → ruleObj>
  // Map<"qId|answer|pro:ID" → ruleObj>
  const ruleIndex = useMemo(() => {
    const index = new Map();
    routingRules.forEach((rule) => {
      const cond = parseSimpleCondition(rule.conditionJson);
      if (!cond) return;
      const baseKey = `${cond.questionId}|${cond.answer}`;
      if (rule.resolvedServiceId != null) {
        index.set(`${baseKey}|svc:${rule.resolvedServiceId}`, rule);
      }
      if (rule.resolvedProfessionalId != null) {
        index.set(`${baseKey}|pro:${rule.resolvedProfessionalId}`, rule);
      }
    });
    return index;
  }, [routingRules]);

  const cellKey = (row, kind, resourceId) =>
    `${row.questionId}|${row.optionValue}|${kind}:${resourceId}`;

  const isPending = (key) => pendingCells.has(key);

  const markPending = (key, on) => {
    setPendingCells((prev) => {
      const next = new Set(prev);
      if (on) next.add(key); else next.delete(key);
      return next;
    });
  };

  const handleToggle = async (row, kind, resource) => {
    const key = cellKey(row, kind, resource.id);
    if (isPending(key)) return;

    markPending(key, true);
    try {
      const existing = ruleIndex.get(key);
      if (existing) {
        // Desmarcar → DELETE
        await onDeleteRule(existing.id);
      } else {
        // Marcar → CREATE
        const conditionJson = JSON.stringify({
          questionId: row.questionId,
          answer: row.optionValue,
        });
        const payload = {
          ruleName: `Pregunta ${row.questionIdx} — ${row.optionText} → ${kind === 'svc' ? 'servicio' : 'profesional'} ${resource.id}`,
          conditionJson,
          [kind === 'svc' ? 'resolvedServiceId' : 'resolvedProfessionalId']: resource.id,
          priority: 100,
        };
        await onAddRule(payload);
      }
      onAfterChange?.();
    } finally {
      markPending(key, false);
    }
  };

  // Empty state: no hay preguntas con opciones
  if (rows.length === 0) {
    return (
      <InlineEmptyState
        icon="⇄"
        title="Agregá primero una pregunta con opciones"
        description="El routing usa las opciones que la clienta elige para filtrar qué servicios y qué profesionales puede ver. Volvé al tab Preguntas y agregá al menos una pregunta de tipo Lista de opciones."
      />
    );
  }

  // Tooltip de primer uso (visible siempre — Laura lo necesita para entender la lógica)
  const tooltipStyle = {
    padding: '0.875rem 1rem',
    background: 'var(--color-info-bg)',
    border: '1px solid var(--color-info-border)',
    borderRadius: 'var(--radius-sm)',
    color: 'var(--color-text)',
    fontSize: 'var(--text-sm)',
    lineHeight: 1.5,
    marginBottom: '1.5rem',
  };

  const tableWrapperStyle = {
    overflowX: 'auto',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-md)',
    marginBottom: '2rem',
  };

  const tableStyle = {
    width: '100%',
    borderCollapse: 'collapse',
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text)',
  };

  const thBaseStyle = {
    padding: '0.75rem 0.875rem',
    textAlign: 'left',
    fontSize: 'var(--text-xs)',
    fontWeight: 600,
    color: 'var(--color-text-secondary)',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
    background: 'var(--color-surface-raised)',
    borderBottom: '1px solid var(--color-border)',
    position: 'sticky',
    top: 0,
    whiteSpace: 'nowrap',
  };

  const tdBaseStyle = {
    padding: '0.625rem 0.875rem',
    borderBottom: '1px solid var(--color-border)',
    verticalAlign: 'middle',
  };

  const renderTable = (kind, resources, kindLabel) => {
    const activeResources = resources.filter((r) => r.isActive !== false);
    if (activeResources.length === 0) {
      return (
        <p
          style={{
            padding: '1rem',
            background: 'var(--color-surface-raised)',
            border: '1px solid var(--color-border)',
            borderRadius: 'var(--radius-sm)',
            color: 'var(--color-text-secondary)',
            fontSize: 'var(--text-sm)',
            marginBottom: '2rem',
          }}
        >
          No tenés {kindLabel.toLowerCase()} activos. Agregá al menos uno desde el panel de {kindLabel.toLowerCase()} para configurar routing.
        </p>
      );
    }

    return (
      <>
        <h3
          style={{
            fontSize: 'var(--text-base)',
            fontWeight: 600,
            color: 'var(--color-text)',
            marginTop: 0,
            marginBottom: '0.75rem',
          }}
        >
          {kindLabel} disponibles según respuesta
        </h3>
        <div style={tableWrapperStyle}>
          <table style={tableStyle}>
            <thead>
              <tr>
                <th style={{ ...thBaseStyle, minWidth: '220px', position: 'sticky', left: 0, zIndex: 2 }}>
                  Respuesta de la clienta
                </th>
                {activeResources.map((res) => (
                  <th key={res.id} style={thBaseStyle}>
                    {/* Resource name: services tienen 'name', professionals 'fullName' o 'name' */}
                    {res.name || res.fullName || `#${res.id}`}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={`${row.questionId}-${row.optionId}`}>
                  <td
                    style={{
                      ...tdBaseStyle,
                      position: 'sticky',
                      left: 0,
                      background: 'var(--color-bg)',
                      zIndex: 1,
                      minWidth: '220px',
                    }}
                  >
                    <div style={{
                      fontSize: 'var(--text-xs)',
                      color: 'var(--color-text-tertiary)',
                      textTransform: 'uppercase',
                      letterSpacing: '0.3px',
                      marginBottom: '2px',
                    }}>
                      Pregunta {row.questionIdx}
                    </div>
                    <div style={{ fontWeight: 500 }}>
                      {row.optionText}
                    </div>
                  </td>
                  {activeResources.map((res) => {
                    const key = cellKey(row, kind, res.id);
                    const checked = ruleIndex.has(key);
                    const pending = isPending(key);
                    return (
                      <td key={res.id} style={{ ...tdBaseStyle, textAlign: 'center' }}>
                        <label
                          aria-label={`Habilitar ${res.name || res.fullName} para la respuesta ${row.optionText} de la pregunta ${row.questionIdx}`}
                          style={{
                            display: 'inline-flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            cursor: pending ? 'wait' : 'pointer',
                            minWidth: '44px',
                            minHeight: '44px',
                            opacity: pending ? 0.5 : 1,
                          }}
                        >
                          <input
                            type="checkbox"
                            checked={checked}
                            disabled={pending}
                            onChange={() => handleToggle(row, kind, res)}
                            style={{
                              width: '20px',
                              height: '20px',
                              cursor: pending ? 'wait' : 'pointer',
                              accentColor: 'var(--color-primary)',
                            }}
                          />
                        </label>
                      </td>
                    );
                  })}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </>
    );
  };

  return (
    <div>
      <div role="note" style={tooltipStyle}>
        <strong style={{ color: 'var(--color-text)', display: 'block', marginBottom: '0.25rem' }}>
          ¿Qué pasa según cada respuesta?
        </strong>
        Marcá qué servicios y qué profesionales aparecen cuando la clienta elige cada respuesta.
        Por ejemplo: si elige <em>"Primera vez"</em>, podés mostrar solo el servicio <em>"Consulta inicial"</em> con tus profesionales senior.
        Si dejás todas las casillas vacías para una respuesta, la clienta va a ver todos tus servicios y profesionales.
      </div>

      {renderTable('svc', services, 'Servicios')}
      {renderTable('pro', professionals, 'Profesionales')}
    </div>
  );
};

export default RoutingMatrix;
