/**
 * BookingFormPreview — preview interactivo del formulario como lo vería el cliente.
 *
 * Propósito UX (psicología Laura):
 *   - Laura se "pone en el rol de su clienta" — responde el formulario y ve qué pasaría.
 *   - Confirma su mental model sobre el routing antes de activar el formulario.
 *   - Detecta gaps: "ah, si elige X no hay ningún servicio habilitado" → vuelve a Routing tab.
 *
 * Funcionalidad:
 *   - Renderiza cada pregunta con su input apropiado (radio / checkboxes / text / yes-no).
 *   - Al responder cada pregunta SINGLE_CHOICE o MULTI_CHOICE, calcula los filtros derivados:
 *     * resolvedServiceIds = unión de servicios habilitados por cada answer
 *     * resolvedProfessionalIds = idem profesionales
 *   - Si en alguna pregunta NO hay ninguna rule matching → significa "sin filtro" (todos visibles).
 *   - Muestra panel lateral / inferior con: "Servicios visibles" + "Profesionales visibles".
 *
 * EJE 17 — Flujo Laura V1.0 (2026-05-22).
 *
 * Props:
 *   questions       FormQuestionDTO.Response[]
 *   routingRules    RoutingRuleDTO.Response[]
 *   services        Array<{id, name, isActive}>
 *   professionals   Array<{id, fullName, isActive}>
 */
import React, { useState, useMemo } from 'react';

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

// Replica controlada de tipos (ver QuestionForm.jsx / OptionEditor.jsx).
const TYPES_WITH_OPTIONS = new Set(['SINGLE_CHOICE', 'MULTI_CHOICE']);

const parseSimpleCondition = (conditionJson) => {
  if (!conditionJson) return null;
  try {
    const obj = typeof conditionJson === 'string' ? JSON.parse(conditionJson) : conditionJson;
    if (obj.questionId != null && obj.answer != null) {
      return { questionId: Number(obj.questionId), answer: String(obj.answer) };
    }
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

const BookingFormPreview = ({
  questions = [],
  routingRules = [],
  services = [],
  professionals = [],
}) => {
  // Respuestas del simulador. Map<questionId, value | value[]>
  const [answers, setAnswers] = useState({});

  // Empty state si no hay preguntas todavía
  if (questions.length === 0) {
    return (
      <InlineEmptyState
        icon="◐"
        title="Todavía no hay nada que previsualizar"
        description="Volvé al tab Preguntas y agregá al menos una. Acá vas a poder probar el formulario como lo va a ver tu clienta."
      />
    );
  }

  const handleSingleChoice = (questionId, optionValue) => {
    setAnswers((prev) => ({ ...prev, [questionId]: optionValue }));
  };

  const handleMultiChoice = (questionId, optionValue, checked) => {
    setAnswers((prev) => {
      const current = Array.isArray(prev[questionId]) ? prev[questionId] : [];
      if (checked) {
        return { ...prev, [questionId]: [...new Set([...current, optionValue])] };
      } else {
        return { ...prev, [questionId]: current.filter((v) => v !== optionValue) };
      }
    });
  };

  const handleText = (questionId, value) => {
    setAnswers((prev) => ({ ...prev, [questionId]: value }));
  };

  const handleBoolean = (questionId, value) => {
    setAnswers((prev) => ({ ...prev, [questionId]: value }));
  };

  // Calcula resolved services / professionals según rules + respuestas actuales
  const resolved = useMemo(() => {
    // Para cada respuesta dada, buscar rules que matchean.
    // Rules sin match → no contribuyen.
    // Si NO hay respuestas todavía O no hay ninguna rule que matchea → no hay filtro → todos visibles.
    const matchedRuleIds = new Set();
    const matchedServiceIds = new Set();
    const matchedProfessionalIds = new Set();
    let anyRouted = false;

    routingRules.forEach((rule) => {
      const cond = parseSimpleCondition(rule.conditionJson);
      if (!cond) return;
      const answer = answers[cond.questionId];
      let matches = false;
      if (typeof answer === 'string') {
        matches = answer === cond.answer;
      } else if (Array.isArray(answer)) {
        matches = answer.includes(cond.answer);
      }
      if (matches) {
        matchedRuleIds.add(rule.id);
        if (rule.resolvedServiceId != null) {
          matchedServiceIds.add(rule.resolvedServiceId);
          anyRouted = true;
        }
        if (rule.resolvedProfessionalId != null) {
          matchedProfessionalIds.add(rule.resolvedProfessionalId);
          anyRouted = true;
        }
      }
    });

    const activeServices = services.filter((s) => s.isActive !== false);
    const activeProfessionals = professionals.filter((p) => p.isActive !== false);

    // Si NO hubo ningún match → mostrar todos.
    // Si HUBO al menos 1 match para servicios → filtrar al subset matched.
    // Idem profesionales independientemente.
    const visibleServices = matchedServiceIds.size > 0
      ? activeServices.filter((s) => matchedServiceIds.has(s.id))
      : activeServices;
    const visibleProfessionals = matchedProfessionalIds.size > 0
      ? activeProfessionals.filter((p) => matchedProfessionalIds.has(p.id))
      : activeProfessionals;

    return {
      anyRouted,
      visibleServices,
      visibleProfessionals,
      totalServices: activeServices.length,
      totalProfessionals: activeProfessionals.length,
      matchedRuleIds: Array.from(matchedRuleIds),
    };
  }, [answers, routingRules, services, professionals]);

  const renderInput = (q) => {
    const labelStyle = {
      display: 'flex',
      alignItems: 'center',
      gap: '0.5rem',
      padding: '0.625rem 0.875rem',
      border: '1px solid var(--color-border)',
      borderRadius: 'var(--radius-sm)',
      cursor: 'pointer',
      transition: 'all var(--transition-fast)',
      minHeight: 'var(--min-touch-target)',
      color: 'var(--color-text)',
      fontSize: 'var(--text-sm)',
    };

    if (q.questionType === 'SINGLE_CHOICE') {
      return (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
          {(q.options || []).map((opt) => {
            const isSelected = answers[q.id] === opt.optionValue;
            return (
              <label
                key={opt.id}
                style={{
                  ...labelStyle,
                  background: isSelected ? 'var(--color-primary-light)' : 'transparent',
                  borderColor: isSelected ? 'var(--color-primary)' : 'var(--color-border)',
                }}
              >
                <input
                  type="radio"
                  name={`q-${q.id}`}
                  checked={isSelected}
                  onChange={() => handleSingleChoice(q.id, opt.optionValue)}
                  style={{ width: '18px', height: '18px', accentColor: 'var(--color-primary)' }}
                />
                <span>{opt.optionText}</span>
              </label>
            );
          })}
        </div>
      );
    }

    if (q.questionType === 'MULTI_CHOICE') {
      const selected = Array.isArray(answers[q.id]) ? answers[q.id] : [];
      return (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
          {(q.options || []).map((opt) => {
            const isSelected = selected.includes(opt.optionValue);
            return (
              <label
                key={opt.id}
                style={{
                  ...labelStyle,
                  background: isSelected ? 'var(--color-primary-light)' : 'transparent',
                  borderColor: isSelected ? 'var(--color-primary)' : 'var(--color-border)',
                }}
              >
                <input
                  type="checkbox"
                  checked={isSelected}
                  onChange={(e) => handleMultiChoice(q.id, opt.optionValue, e.target.checked)}
                  style={{ width: '18px', height: '18px', accentColor: 'var(--color-primary)' }}
                />
                <span>{opt.optionText}</span>
              </label>
            );
          })}
        </div>
      );
    }

    if (q.questionType === 'TEXT') {
      return (
        <input
          type="text"
          value={answers[q.id] || ''}
          onChange={(e) => handleText(q.id, e.target.value)}
          placeholder="Tu respuesta…"
          style={{
            width: '100%',
            padding: '0.75rem 1rem',
            border: '1px solid var(--color-border)',
            borderRadius: 'var(--radius-sm)',
            fontSize: 'var(--text-base)',
            fontFamily: 'inherit',
            backgroundColor: 'var(--color-surface)',
            color: 'var(--color-text)',
            boxSizing: 'border-box',
            minHeight: 'var(--min-touch-target)',
          }}
        />
      );
    }

    if (q.questionType === 'BOOLEAN') {
      const val = answers[q.id];
      return (
        <div style={{ display: 'flex', gap: '0.5rem' }}>
          {[
            { value: 'true', label: 'Sí' },
            { value: 'false', label: 'No' },
          ].map((opt) => {
            const isSelected = val === opt.value;
            return (
              <label
                key={opt.value}
                style={{
                  ...labelStyle,
                  flex: 1,
                  justifyContent: 'center',
                  background: isSelected ? 'var(--color-primary-light)' : 'transparent',
                  borderColor: isSelected ? 'var(--color-primary)' : 'var(--color-border)',
                }}
              >
                <input
                  type="radio"
                  name={`q-${q.id}`}
                  checked={isSelected}
                  onChange={() => handleBoolean(q.id, opt.value)}
                  style={{ width: '18px', height: '18px', accentColor: 'var(--color-primary)' }}
                />
                <span style={{ fontWeight: 500 }}>{opt.label}</span>
              </label>
            );
          })}
        </div>
      );
    }

    return <p style={{ color: 'var(--color-text-secondary)' }}>Tipo de pregunta no soportado: {q.questionType}</p>;
  };

  const summaryCardStyle = {
    background: 'var(--color-surface-raised)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-md)',
    padding: '1.25rem 1.5rem',
    marginTop: '1.5rem',
  };

  const chipStyle = {
    display: 'inline-block',
    padding: '4px 12px',
    margin: '4px',
    background: 'var(--color-surface)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-full)',
    fontSize: 'var(--text-xs)',
    color: 'var(--color-text)',
  };

  return (
    <div>
      <p
        style={{
          color: 'var(--color-text-secondary)',
          fontSize: 'var(--text-sm)',
          marginTop: 0,
          marginBottom: '1.5rem',
        }}
      >
        Probá tu formulario como lo va a ver tu clienta. A medida que respondas, vas a ver qué servicios y profesionales le quedan disponibles.
      </p>

      {/* Lista de preguntas como las vería el cliente */}
      <div style={{ display: 'flex', flexDirection: 'column', gap: '1.5rem' }}>
        {questions.map((q, idx) => (
          <div
            key={q.id}
            style={{
              background: 'var(--color-surface)',
              border: '1px solid var(--color-border)',
              borderRadius: 'var(--radius-md)',
              padding: '1.25rem 1.5rem',
            }}
          >
            <div
              style={{
                fontSize: 'var(--text-xs)',
                color: 'var(--color-text-tertiary)',
                textTransform: 'uppercase',
                letterSpacing: '0.5px',
                marginBottom: '0.5rem',
              }}
            >
              Pregunta {idx + 1} {q.isRequired && <span style={{ color: 'var(--color-error)' }}>*</span>}
            </div>
            <div
              style={{
                fontSize: 'var(--text-base)',
                fontWeight: 600,
                color: 'var(--color-text)',
                marginBottom: '0.875rem',
                lineHeight: 1.4,
              }}
            >
              {q.questionText}
            </div>
            {renderInput(q)}
          </div>
        ))}
      </div>

      {/* Panel de resultado del routing */}
      <div style={summaryCardStyle}>
        <h3
          style={{
            margin: '0 0 0.75rem 0',
            fontSize: 'var(--text-base)',
            fontWeight: 600,
            color: 'var(--color-text)',
          }}
        >
          Qué va a ver tu clienta según sus respuestas
        </h3>

        {!resolved.anyRouted && Object.keys(answers).length === 0 && (
          <p style={{ fontSize: 'var(--text-sm)', color: 'var(--color-text-secondary)', margin: 0 }}>
            Respondé las preguntas de arriba para ver el filtrado.
          </p>
        )}

        {(Object.keys(answers).length > 0 || resolved.anyRouted) && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
            {/* Servicios */}
            <div>
              <div
                style={{
                  fontSize: 'var(--text-xs)',
                  fontWeight: 600,
                  color: 'var(--color-text-secondary)',
                  textTransform: 'uppercase',
                  letterSpacing: '0.5px',
                  marginBottom: '0.5rem',
                }}
              >
                Servicios ({resolved.visibleServices.length} de {resolved.totalServices})
              </div>
              {resolved.visibleServices.length === 0 ? (
                <p style={{
                  fontSize: 'var(--text-sm)',
                  color: 'var(--color-warning)',
                  margin: 0,
                  fontStyle: 'italic',
                }}>
                  Ningún servicio queda disponible con estas respuestas. La clienta no podrá continuar.
                </p>
              ) : (
                <div style={{ margin: '-4px' }}>
                  {resolved.visibleServices.map((s) => (
                    <span key={s.id} style={chipStyle}>{s.name}</span>
                  ))}
                </div>
              )}
            </div>

            {/* Profesionales */}
            <div>
              <div
                style={{
                  fontSize: 'var(--text-xs)',
                  fontWeight: 600,
                  color: 'var(--color-text-secondary)',
                  textTransform: 'uppercase',
                  letterSpacing: '0.5px',
                  marginBottom: '0.5rem',
                }}
              >
                Profesionales ({resolved.visibleProfessionals.length} de {resolved.totalProfessionals})
              </div>
              {resolved.visibleProfessionals.length === 0 ? (
                <p style={{
                  fontSize: 'var(--text-sm)',
                  color: 'var(--color-warning)',
                  margin: 0,
                  fontStyle: 'italic',
                }}>
                  Ningún profesional queda disponible con estas respuestas.
                </p>
              ) : (
                <div style={{ margin: '-4px' }}>
                  {resolved.visibleProfessionals.map((p) => (
                    <span key={p.id} style={chipStyle}>{p.fullName || p.name || `#${p.id}`}</span>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {Object.keys(answers).length > 0 && (
          <button
            type="button"
            onClick={() => setAnswers({})}
            style={{
              marginTop: '1rem',
              background: 'transparent',
              border: '1px solid var(--color-border)',
              borderRadius: 'var(--radius-sm)',
              color: 'var(--color-text-secondary)',
              cursor: 'pointer',
              padding: '0.5rem 1rem',
              fontSize: 'var(--text-xs)',
              fontFamily: 'inherit',
              fontWeight: 500,
              textTransform: 'uppercase',
              letterSpacing: '0.5px',
              minHeight: '36px',
            }}
          >
            Limpiar respuestas
          </button>
        )}
      </div>
    </div>
  );
};

export default BookingFormPreview;
