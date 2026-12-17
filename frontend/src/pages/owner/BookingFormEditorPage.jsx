/**
 * BookingFormEditorPage — REWRITE EJE 17 wizard visual (2026-05-22).
 *
 * Originalmente (LF-8 2026-04-28) era un editor JSON Schema raw textarea.
 * Ahora (Flujo Laura V1.0): wizard visual con clics como vista por defecto +
 * "Modo avanzado (JSON)" como toggle backward-compat para owners tech-savvy.
 *
 * Arquitectura (3 tabs + toggle):
 *   ├── Tab "Preguntas"
 *   │   ├── QuestionList — lista preguntas con expand/collapse + Subir/Bajar/Editar/Eliminar
 *   │   ├── OptionEditor (inline expandido por pregunta) — gestor de opciones
 *   │   └── QuestionForm (modal) — crear/editar pregunta
 *   ├── Tab "Routing"
 *   │   └── RoutingMatrix — tabla 2D opciones × (servicios + profesionales)
 *   └── Tab "Preview"
 *       └── BookingFormPreview — simulador rol cliente con cálculo de filtros derivados
 *
 *   + Toggle "Ver código JSON (modo avanzado)" — esconde wizard y muestra editor JSON raw legacy.
 *     Wizard y JSON son 2 modelos de datos paralelos del backend (entities vs schemaJson) —
 *     el owner elige cuál usar; NO se sincronizan auto. Documentado en hint del toggle.
 *
 * Backward compat (M-14 contract change completeness):
 *   - schemaJson legacy sigue funcionando para BookingFormStep (frontend cliente).
 *   - Empresas existentes con form solo-JSON: el wizard muestra "vacío" en tabs (porque no
 *     hay entities questions/options), el owner ve el JSON en Modo avanzado o lo migra al wizard.
 *   - validateSchema y CRUD form (create/update/delete/activate/deactivate) siguen igual.
 *
 * XSS: questionText / optionText son texto plano; renderizado via React (auto-escape).
 *
 * EJE 17 — Flujo Laura V1.0 (2026-05-22).
 */
import React, { useState, useEffect, useCallback } from 'react';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import ErrorMessage from '../../components/ui/ErrorMessage';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { useAuth } from '../../state/AuthContext';
import { ownerBookingFormsAPI } from '../../api/ownerBookingFormsAPI';
import * as serviceAPI from '../../services/api/serviceAPI';
import { getCompanyProfessionals } from '../../services/api/professionalManagementAPI';
import QuestionForm from '../../components/owner/BookingFormWizard/QuestionForm';
import QuestionList from '../../components/owner/BookingFormWizard/QuestionList';
import RoutingMatrix from '../../components/owner/BookingFormWizard/RoutingMatrix';
import BookingFormPreview from '../../components/owner/BookingFormWizard/BookingFormPreview';
import './BookingFormEditorPage.css';

// [UX-LOCK] Schema legacy default — sin tocar para preservar backward compat con
// frontend cliente (BookingFormStep) que consume schemaJson. Modo avanzado JSON V1.0.
const DEFAULT_SCHEMA = `{
  "$schema": "http://json-schema.org/draft-07/schema#",
  "type": "object",
  "properties": {
    "motivo_consulta": {
      "type": "string",
      "title": "¿Cuál es el motivo de tu consulta?",
      "enum": ["primera_vez", "seguimiento", "urgencia"]
    }
  },
  "required": ["motivo_consulta"]
}`;

const FormBadge = ({ isEnabled }) =>
  isEnabled
    ? <span className="bfe-badge bfe-badge--active">Activo</span>
    : <span className="bfe-badge bfe-badge--inactive">Inactivo</span>;

// Wizard tabs (orden importante por flujo Laura: Preguntas → Routing → Preview)
const WIZARD_TABS = [
  { id: 'questions', label: 'Preguntas' },
  { id: 'routing',   label: 'Routing' },
  { id: 'preview',   label: 'Preview' },
];

export const BookingFormEditorPage = () => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;

  // ── Forms list (lista de formularios) ─────────────────────────────────────
  const [forms, setForms] = useState([]);
  const [loadingForms, setLoadingForms] = useState(true);
  const [formsLoadError, setFormsLoadError] = useState(false);

  // ── Editor state (form metadata) ──────────────────────────────────────────
  const [editingForm, setEditingForm] = useState(null);
  const [formName, setFormName] = useState('');
  const [skipIfHasHistory, setSkipIfHasHistory] = useState(true);
  const [isEnabled, setIsEnabled] = useState(false);
  const [savingForm, setSavingForm] = useState(false);
  const [showEditor, setShowEditor] = useState(false);

  // ── Wizard state (questions, options, routing rules) ──────────────────────
  const [wizardTab, setWizardTab] = useState('questions');
  const [questions, setQuestions] = useState([]);
  const [routingRules, setRoutingRules] = useState([]);
  const [services, setServices] = useState([]);
  const [professionals, setProfessionals] = useState([]);
  const [loadingWizard, setLoadingWizard] = useState(false);
  const [wizardLoadError, setWizardLoadError] = useState(false);

  // ── QuestionForm modal state ──────────────────────────────────────────────
  const [showQuestionForm, setShowQuestionForm] = useState(false);
  const [editingQuestion, setEditingQuestion] = useState(null);

  // ── Modo avanzado (JSON raw legacy) ───────────────────────────────────────
  const [advancedMode, setAdvancedMode] = useState(false);
  const [schemaJson, setSchemaJson] = useState(DEFAULT_SCHEMA);
  const [validating, setValidating] = useState(false);
  const [validationErrors, setValidationErrors] = useState([]);

  // ── Carga inicial de forms ────────────────────────────────────────────────
  const loadForms = useCallback(async () => {
    setLoadingForms(true);
    setFormsLoadError(false);
    try {
      const data = await ownerBookingFormsAPI.listForms();
      setForms(Array.isArray(data) ? data : (data?.content ?? []));
    } catch {
      setFormsLoadError(true);
      showToast('Error al cargar los formularios', 'error');
    } finally {
      setLoadingForms(false);
    }
  }, []);

  useEffect(() => {
    loadForms();
  }, [loadForms]);

  // ── Carga del wizard data (questions + rules + services + professionals) ──
  const loadWizardData = useCallback(async (formId) => {
    if (!formId) return;
    setLoadingWizard(true);
    setWizardLoadError(false);
    try {
      // Cargamos en paralelo — services y professionals son globales por company,
      // questions y routingRules dependen del formId.
      const [questionsData, rulesData, servicesData, professionalsData] = await Promise.all([
        ownerBookingFormsAPI.listQuestions(formId),
        ownerBookingFormsAPI.listRoutingRules(formId),
        serviceAPI.getServices().catch(() => []),
        companyId ? getCompanyProfessionals(companyId).catch(() => []) : Promise.resolve([]),
      ]);

      setQuestions(Array.isArray(questionsData) ? questionsData : (questionsData?.content ?? []));
      setRoutingRules(Array.isArray(rulesData) ? rulesData : (rulesData?.content ?? []));
      setServices(Array.isArray(servicesData) ? servicesData : (servicesData?.content ?? []));
      setProfessionals(Array.isArray(professionalsData) ? professionalsData : (professionalsData?.content ?? []));
    } catch {
      setWizardLoadError(true);
      showToast('Error al cargar los datos del wizard', 'error');
    } finally {
      setLoadingWizard(false);
    }
  }, [companyId]);

  // ── Open create / edit ────────────────────────────────────────────────────
  const openCreate = () => {
    setEditingForm(null);
    setFormName('');
    setSkipIfHasHistory(true);
    setIsEnabled(false);
    setSchemaJson(DEFAULT_SCHEMA);
    setValidationErrors([]);
    setQuestions([]);
    setRoutingRules([]);
    setWizardTab('questions');
    setAdvancedMode(false);
    setShowEditor(true);
  };

  const openEdit = (form) => {
    setEditingForm(form);
    setFormName(form.name ?? '');
    setSkipIfHasHistory(form.skipIfHasHistory ?? true);
    setIsEnabled(form.isEnabled ?? false);
    setSchemaJson(form.schemaJson ? formatJson(form.schemaJson) : DEFAULT_SCHEMA);
    setValidationErrors([]);
    setWizardTab('questions');
    setAdvancedMode(false);
    setShowEditor(true);
    // Cargar wizard data tras abrir
    loadWizardData(form.id);
  };

  const closeEditor = () => {
    setShowEditor(false);
    setEditingForm(null);
    setValidationErrors([]);
  };

  /** Formatea JSON string para display en textarea. Fallback al raw si falla parse. */
  const formatJson = (raw) => {
    try {
      return JSON.stringify(JSON.parse(raw), null, 2);
    } catch {
      return raw;
    }
  };

  // ── Save form metadata (name, isEnabled, skipIfHasHistory) ────────────────
  const handleSaveFormMeta = async () => {
    if (!formName.trim()) {
      showToast('El nombre del formulario es obligatorio', 'error');
      return;
    }

    setSavingForm(true);
    try {
      const payload = {
        name: formName.trim(),
        schemaJson: schemaJson.trim() || DEFAULT_SCHEMA,
        isEnabled,
        skipIfHasHistory,
      };

      if (editingForm) {
        await ownerBookingFormsAPI.updateForm(editingForm.id, payload);
        showToast('Formulario actualizado', 'success');
      } else {
        const created = await ownerBookingFormsAPI.createForm(payload);
        setEditingForm(created);
        showToast('Formulario creado — ahora podés agregar preguntas', 'success');
        // Tras crear, cargar wizard data del nuevo form (id viene del backend)
        if (created?.id) {
          loadWizardData(created.id);
        }
      }
      await loadForms();
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al guardar el formulario';
      showToast(msg, 'error');
    } finally {
      setSavingForm(false);
    }
  };

  // ── Validate JSON (modo avanzado) ─────────────────────────────────────────
  const handleValidateSchema = async () => {
    if (!schemaJson.trim()) {
      setValidationErrors(['El schema no puede estar vacío']);
      return;
    }
    setValidating(true);
    setValidationErrors([]);
    try {
      const result = await ownerBookingFormsAPI.validateSchema(schemaJson);
      const errors = result?.errors ?? result ?? [];
      if (errors.length === 0) {
        showToast('Schema JSON válido', 'success');
      } else {
        setValidationErrors(errors);
      }
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al validar el schema', 'error');
    } finally {
      setValidating(false);
    }
  };

  // ── Activate / Deactivate / Delete form ───────────────────────────────────
  const handleActivate = async (formId) => {
    try {
      await ownerBookingFormsAPI.activateForm(formId);
      showToast('Formulario activado — los clientes verán este form antes de elegir turno', 'success');
      await loadForms();
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al activar el formulario', 'error');
    }
  };

  const handleDeactivate = async (formId) => {
    const ok = await showConfirm('¿Desactivar el formulario? Los clientes no verán ningún form hasta que actives uno.');
    if (!ok) return;
    try {
      await ownerBookingFormsAPI.deactivateForm(formId);
      showToast('Formulario desactivado', 'success');
      await loadForms();
    } catch (err) {
      showToast(err?.response?.data?.message ?? 'Error al desactivar el formulario', 'error');
    }
  };

  const handleDelete = async (formId, formNameStr) => {
    const ok = await showConfirm(`¿Eliminar el formulario "${formNameStr}"? Esta acción no se puede deshacer. Si hay respuestas guardadas, no se puede eliminar.`);
    if (!ok) return;
    try {
      await ownerBookingFormsAPI.deleteForm(formId);
      showToast('Formulario eliminado', 'success');
      await loadForms();
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al eliminar el formulario';
      showToast(msg, 'error');
    }
  };

  // ── Wizard: Question CRUD handlers ────────────────────────────────────────
  const handleOpenAddQuestion = () => {
    setEditingQuestion(null);
    setShowQuestionForm(true);
  };

  const handleOpenEditQuestion = (q) => {
    setEditingQuestion(q);
    setShowQuestionForm(true);
  };

  const handleSaveQuestion = async (payload) => {
    if (!editingForm?.id) {
      showToast('Guardá primero los datos del formulario antes de agregar preguntas', 'error');
      return;
    }
    try {
      if (editingQuestion) {
        await ownerBookingFormsAPI.updateQuestion(editingForm.id, editingQuestion.id, payload);
        showToast('Pregunta actualizada', 'success');
      } else {
        // Auto-asignar displayOrder al final si no se especificó
        const finalPayload = {
          ...payload,
          displayOrder: payload.displayOrder || (questions.length + 1),
        };
        await ownerBookingFormsAPI.addQuestion(editingForm.id, finalPayload);
        showToast('Pregunta agregada', 'success');
      }
      setShowQuestionForm(false);
      setEditingQuestion(null);
      await loadWizardData(editingForm.id);
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al guardar la pregunta';
      showToast(msg, 'error');
      throw err; // Re-throw para que QuestionForm muestre estado de error
    }
  };

  const handleDeleteQuestion = async (q) => {
    const ok = await showConfirm(`¿Borrar la pregunta "${q.questionText}"? Las respuestas de clientas que ya la respondieron se mantienen, pero ya no se va a mostrar a clientas nuevas.`);
    if (!ok) return;
    try {
      await ownerBookingFormsAPI.deleteQuestion(editingForm.id, q.id);
      showToast('Pregunta eliminada', 'success');
      await loadWizardData(editingForm.id);
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al eliminar la pregunta';
      showToast(msg, 'error');
    }
  };

  // Reordenar via Subir/Bajar — swap displayOrder con vecino y enviar UPDATE de ambas.
  // R-46: el backend NO tiene endpoint de reorder bulk; usamos 2 UPDATEs secuenciales.
  // EC-20 acepta duplicados de displayOrder en V1.0; el orden ASC + id ASC resuelve empates.
  const handleMoveQuestion = async (q, currentIdx, direction) => {
    const swapIdx = currentIdx + direction;
    if (swapIdx < 0 || swapIdx >= questions.length) return;
    const other = questions[swapIdx];
    try {
      // Swap displayOrder values
      const qNewOrder = other.displayOrder;
      const otherNewOrder = q.displayOrder;
      // Si los displayOrder son iguales (ambos =1 por default), forzamos diferenciación
      // usando idx-based reasoning
      const qPayload = {
        questionText: q.questionText,
        questionType: q.questionType,
        displayOrder: direction < 0 ? swapIdx + 1 : swapIdx + 1,
        isRequired: q.isRequired,
        conditionJson: q.conditionJson,
      };
      const otherPayload = {
        questionText: other.questionText,
        questionType: other.questionType,
        displayOrder: direction < 0 ? currentIdx + 1 : currentIdx + 1,
        isRequired: other.isRequired,
        conditionJson: other.conditionJson,
      };
      await Promise.all([
        ownerBookingFormsAPI.updateQuestion(editingForm.id, q.id, qPayload),
        ownerBookingFormsAPI.updateQuestion(editingForm.id, other.id, otherPayload),
      ]);
      await loadWizardData(editingForm.id);
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al reordenar preguntas';
      showToast(msg, 'error');
    }
  };

  const handleMoveUp = (q, idx) => handleMoveQuestion(q, idx, -1);
  const handleMoveDown = (q, idx) => handleMoveQuestion(q, idx, 1);

  // ── Wizard: Option CRUD handlers ──────────────────────────────────────────
  const handleAddOption = async (questionId, payload) => {
    try {
      await ownerBookingFormsAPI.addOption(editingForm.id, questionId, payload);
      showToast('Opción agregada', 'success');
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al agregar opción';
      showToast(msg, 'error');
      throw err;
    }
  };

  const handleUpdateOption = async (questionId, optionId, payload) => {
    try {
      await ownerBookingFormsAPI.updateOption(editingForm.id, questionId, optionId, payload);
      showToast('Opción actualizada', 'success');
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al actualizar opción';
      showToast(msg, 'error');
      throw err;
    }
  };

  const handleDeleteOption = async (questionId, optionId) => {
    const ok = await showConfirm('¿Borrar esta opción? Las reglas de routing asociadas también se quitan.');
    if (!ok) return;
    try {
      await ownerBookingFormsAPI.deleteOption(editingForm.id, questionId, optionId);
      showToast('Opción eliminada', 'success');
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al eliminar opción';
      showToast(msg, 'error');
    }
  };

  // Refresh wizard data tras mutación de opciones (callback de OptionEditor)
  const handleAfterOptionChange = useCallback(() => {
    if (editingForm?.id) loadWizardData(editingForm.id);
  }, [editingForm?.id, loadWizardData]);

  // ── Wizard: Routing Rule handlers ─────────────────────────────────────────
  const handleAddRule = async (payload) => {
    try {
      await ownerBookingFormsAPI.addRoutingRule(editingForm.id, payload);
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al agregar regla de routing';
      showToast(msg, 'error');
      throw err;
    }
  };

  const handleDeleteRule = async (ruleId) => {
    try {
      await ownerBookingFormsAPI.deleteRoutingRule(editingForm.id, ruleId);
    } catch (err) {
      const msg = err?.response?.data?.message ?? 'Error al eliminar regla de routing';
      showToast(msg, 'error');
      throw err;
    }
  };

  const handleAfterRuleChange = useCallback(() => {
    if (editingForm?.id) loadWizardData(editingForm.id);
  }, [editingForm?.id, loadWizardData]);

  // ── Renders ───────────────────────────────────────────────────────────────

  if (loadingForms) return <LoadingSpinner />;

  if (formsLoadError) {
    return (
      <div className="bfe-page">
        <ErrorMessage message="No pudimos cargar los formularios. Intentá de nuevo." onRetry={loadForms} />
      </div>
    );
  }

  return (
    <div className="bfe-page">
      <div className="bfe-header">
        <div>
          <h1 className="bfe-title">Formulario pre-turno</h1>
          <p className="bfe-subtitle">
            Pedile información a tu clienta antes de que elija su turno.
            Sus respuestas filtran qué servicios y qué profesionales puede ver.
          </p>
        </div>
        <Button onClick={openCreate} variant="primary" disabled={showEditor}>
          + Nuevo formulario
        </Button>
      </div>

      {/* Editor panel (inline, not modal) */}
      {showEditor && (
        <Card className="bfe-editor-card">
          <div className="bfe-editor-header">
            <h2 className="bfe-editor-title">
              {editingForm ? `Editar formulario: ${editingForm.name}` : 'Nuevo formulario'}
            </h2>
            <button className="bfe-close-btn" onClick={closeEditor} aria-label="Cerrar editor">
              ×
            </button>
          </div>

          {/* Form metadata: name, options */}
          <div className="bfe-meta-section">
            {/* Form name */}
            <div className="bfe-field">
              <label htmlFor="bfe-name" className="bfe-label">Nombre del formulario *</label>
              <input
                id="bfe-name"
                type="text"
                className="bfe-input"
                value={formName}
                onChange={(e) => setFormName(e.target.value)}
                placeholder="Ej: Anamnesis inicial"
                maxLength={100}
              />
            </div>

            {/* Skip if has history */}
            <div className="bfe-field bfe-field--checkbox">
              <label className="bfe-checkbox-label">
                <input
                  type="checkbox"
                  checked={skipIfHasHistory}
                  onChange={(e) => setSkipIfHasHistory(e.target.checked)}
                />
                <span>Omitir si la clienta ya tiene turnos previos</span>
              </label>
              <p className="bfe-hint">
                Si está activado, las clientas que ya conocés no ven el formulario.
                Útil para formularios de primera consulta como anamnesis.
              </p>
            </div>

            {/* Activate on save */}
            <div className="bfe-field bfe-field--checkbox">
              <label className="bfe-checkbox-label">
                <input
                  type="checkbox"
                  checked={isEnabled}
                  onChange={(e) => setIsEnabled(e.target.checked)}
                />
                <span>Activar al guardar</span>
              </label>
              <p className="bfe-hint">
                Solo puede haber un formulario activo por negocio.
                Si activás este, el anterior se desactiva automáticamente.
              </p>
            </div>

            <div className="bfe-editor-actions bfe-meta-actions">
              <Button onClick={closeEditor} variant="secondary" disabled={savingForm}>
                Cancelar
              </Button>
              <Button onClick={handleSaveFormMeta} variant="primary" disabled={savingForm}>
                {savingForm ? 'Guardando…' : (editingForm ? 'Guardar datos del formulario' : 'Crear formulario y empezar a editar')}
              </Button>
            </div>
          </div>

          {/* Wizard solo disponible si el form YA fue creado (necesitamos id) */}
          {editingForm?.id && (
            <>
              {/* Wizard tabs */}
              <div className="bfe-wizard-tabs" role="tablist">
                {WIZARD_TABS.map((tab) => (
                  <button
                    key={tab.id}
                    type="button"
                    role="tab"
                    aria-selected={wizardTab === tab.id}
                    onClick={() => setWizardTab(tab.id)}
                    className={`bfe-wizard-tab ${wizardTab === tab.id ? 'bfe-wizard-tab--active' : ''}`}
                  >
                    {tab.label}
                  </button>
                ))}
                <div className="bfe-wizard-tabs-spacer" />
                <label className="bfe-advanced-toggle">
                  <input
                    type="checkbox"
                    checked={advancedMode}
                    onChange={(e) => setAdvancedMode(e.target.checked)}
                  />
                  <span>Ver código JSON (modo avanzado)</span>
                </label>
              </div>

              {/* Wizard content o JSON raw según advancedMode */}
              {advancedMode ? (
                /* ── Modo avanzado: editor JSON raw legacy ── */
                <div className="bfe-advanced-panel">
                  <p className="bfe-advanced-warning">
                    Modo avanzado: editás el schema JSON directamente. Tené en cuenta que
                    el wizard visual (preguntas, opciones, routing) y el JSON son
                    representaciones independientes — modificá uno O el otro, no los dos
                    en paralelo para el mismo formulario.
                  </p>
                  <div className="bfe-field">
                    <div className="bfe-schema-header">
                      <label htmlFor="bfe-schema" className="bfe-label">Schema JSON (draft-07)</label>
                      <Button
                        onClick={handleValidateSchema}
                        variant="secondary"
                        size="sm"
                        disabled={validating}
                      >
                        {validating ? 'Validando…' : 'Validar schema'}
                      </Button>
                    </div>
                    {/* [UX-LOCK] Raw JSON editor preservado para owners tech-savvy + backward compat */}
                    <textarea
                      id="bfe-schema"
                      className="bfe-schema-textarea"
                      value={schemaJson}
                      onChange={(e) => {
                        setSchemaJson(e.target.value);
                        setValidationErrors([]);
                      }}
                      rows={18}
                      spellCheck={false}
                      placeholder={DEFAULT_SCHEMA}
                    />
                    {validationErrors.length > 0 && (
                      <ul className="bfe-validation-errors" role="alert">
                        {validationErrors.map((err, i) => (
                          <li key={i} className="bfe-validation-error">{err}</li>
                        ))}
                      </ul>
                    )}
                    <p className="bfe-hint">
                      Definí las preguntas usando JSON Schema estándar (draft-07).
                      Usá &quot;enum&quot; para opciones de selección. Documentación:{' '}
                      <a href="https://json-schema.org/understanding-json-schema/" target="_blank" rel="noopener noreferrer">
                        json-schema.org
                      </a>
                    </p>
                    <div className="bfe-editor-actions">
                      <Button onClick={handleSaveFormMeta} variant="primary" disabled={savingForm}>
                        {savingForm ? 'Guardando…' : 'Guardar schema JSON'}
                      </Button>
                    </div>
                  </div>
                </div>
              ) : (
                /* ── Modo wizard visual ── */
                <div className="bfe-wizard-content">
                  {loadingWizard ? (
                    <LoadingSpinner />
                  ) : wizardLoadError ? (
                    <ErrorMessage
                      message="No pudimos cargar las preguntas o el routing. Intentá de nuevo."
                      onRetry={() => loadWizardData(editingForm.id)}
                    />
                  ) : (
                    <>
                      {wizardTab === 'questions' && (
                        <div>
                          <div className="bfe-wizard-tab-header">
                            <div>
                              <h3 className="bfe-wizard-section-title">Las preguntas que tu clienta va a responder</h3>
                              <p className="bfe-wizard-section-desc">
                                Agregá preguntas para conocer mejor a tu clienta antes de que reserve.
                                Sus respuestas pueden filtrar qué servicios y qué profesionales aparecen disponibles.
                              </p>
                            </div>
                            {questions.length > 0 && (
                              <Button onClick={handleOpenAddQuestion} variant="primary">
                                + Agregar pregunta
                              </Button>
                            )}
                          </div>
                          <QuestionList
                            questions={questions}
                            onEdit={handleOpenEditQuestion}
                            onDelete={handleDeleteQuestion}
                            onMoveUp={handleMoveUp}
                            onMoveDown={handleMoveDown}
                            onAddOption={handleAddOption}
                            onUpdateOption={handleUpdateOption}
                            onDeleteOption={handleDeleteOption}
                            onAfterChange={handleAfterOptionChange}
                            onAddFirst={handleOpenAddQuestion}
                          />
                        </div>
                      )}

                      {wizardTab === 'routing' && (
                        <div>
                          <div className="bfe-wizard-tab-header">
                            <div>
                              <h3 className="bfe-wizard-section-title">¿Qué pasa según cada respuesta?</h3>
                              <p className="bfe-wizard-section-desc">
                                Marcá qué servicios y profesionales aparecen disponibles cuando la clienta elige cada respuesta.
                              </p>
                            </div>
                          </div>
                          <RoutingMatrix
                            questions={questions}
                            routingRules={routingRules}
                            services={services}
                            professionals={professionals}
                            onAddRule={handleAddRule}
                            onDeleteRule={handleDeleteRule}
                            onAfterChange={handleAfterRuleChange}
                          />
                        </div>
                      )}

                      {wizardTab === 'preview' && (
                        <div>
                          <div className="bfe-wizard-tab-header">
                            <div>
                              <h3 className="bfe-wizard-section-title">Probá tu formulario como lo verá tu clienta</h3>
                              <p className="bfe-wizard-section-desc">
                                Respondé las preguntas y mirá cómo se filtran los servicios y profesionales.
                                Sirve para confirmar que el routing funciona como esperabas.
                              </p>
                            </div>
                          </div>
                          <BookingFormPreview
                            questions={questions}
                            routingRules={routingRules}
                            services={services}
                            professionals={professionals}
                          />
                        </div>
                      )}
                    </>
                  )}
                </div>
              )}
            </>
          )}

          {/* QuestionForm modal — fuera del wizard panel, sobre el editor entero */}
          <QuestionForm
            isOpen={showQuestionForm}
            initialData={editingQuestion}
            onSave={handleSaveQuestion}
            onCancel={() => { setShowQuestionForm(false); setEditingQuestion(null); }}
          />
        </Card>
      )}

      {/* Forms list */}
      {forms.length === 0 && !showEditor ? (
        <Card className="bfe-empty">
          <p className="bfe-empty-text">
            Todavía no tenés ningún formulario. Creá uno para recolectar información de tus clientas antes del turno.
          </p>
        </Card>
      ) : (
        <div className="bfe-forms-list">
          {forms.map((form) => (
            <Card key={form.id} className="bfe-form-card">
              <div className="bfe-form-card-header">
                <div className="bfe-form-card-title-row">
                  <h3 className="bfe-form-name">{form.name}</h3>
                  <FormBadge isEnabled={form.isEnabled} />
                </div>
                <p className="bfe-form-meta">
                  {form.skipIfHasHistory
                    ? 'Omitir para clientas con historial'
                    : 'Mostrar a todas las clientas'}
                </p>
              </div>

              <div className="bfe-form-card-actions">
                <Button
                  onClick={() => openEdit(form)}
                  variant="secondary"
                  size="sm"
                  disabled={showEditor}
                >
                  Editar
                </Button>
                {form.isEnabled ? (
                  <Button
                    onClick={() => handleDeactivate(form.id)}
                    variant="secondary"
                    size="sm"
                  >
                    Desactivar
                  </Button>
                ) : (
                  <Button
                    onClick={() => handleActivate(form.id)}
                    variant="primary"
                    size="sm"
                  >
                    Activar
                  </Button>
                )}
                <Button
                  onClick={() => handleDelete(form.id, form.name)}
                  variant="danger"
                  size="sm"
                >
                  Eliminar
                </Button>
              </div>
            </Card>
          ))}
        </div>
      )}
    </div>
  );
};

export default BookingFormEditorPage;
