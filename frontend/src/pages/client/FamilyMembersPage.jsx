import React, { useEffect, useState } from 'react';
import { useFamilyContext } from '../../state/FamilyContext';
import { useAuth } from '../../state/AuthContext';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import './FamilyMembersPage.css';

// ─────────────────────────────────────────────────────────────────
// HELPERS
// ─────────────────────────────────────────────────────────────────

const EMPTY_FORM = {
  name: '',
  surname: '',
  email: '',
  // C03-14 (2026-04-25): minor flag + parental sworn declaration.
  // The flag is only persisted server-side when isMinor=true; otherwise ignored.
  isMinor: false,
  parentalConsentAcknowledged: false,
};

// C03-14 (2026-04-25): legal text shown in the blocking modal. Version MUST be in sync
// with FamilyMemberTutorConsent.CURRENT_CONSENT_TEXT_VERSION (backend). Bumping the
// version forces fresh acknowledgement on subsequent minor additions.
const PARENTAL_CONSENT_TEXT_VERSION = 1;
const PARENTAL_CONSENT_TEXT =
  'Declaro bajo juramento ser el padre, madre o tutor legal de este menor de edad y ' +
  'autorizo a VINDA a tratar sus datos personales con la finalidad de gestionar sus turnos, ' +
  'conforme al Art. 7 de la Ley 25.326 de Protección de Datos Personales.';

/** Formatea un ISO date-time a fecha legible. */
const formatDate = (iso) => {
  if (!iso) return '—';
  try {
    return new Date(iso).toLocaleDateString('es-AR', {
      day: '2-digit', month: '2-digit', year: 'numeric',
    });
  } catch {
    return iso;
  }
};

const STATUS_CONFIG = {
  PENDING:  { label: ' Pendiente', className: 'fm-ir-badge fm-ir-badge--pending'  },
  ACCEPTED: { label: ' Aceptado',  className: 'fm-ir-badge fm-ir-badge--accepted' },
  REJECTED: { label: ' Rechazado', className: 'fm-ir-badge fm-ir-badge--rejected' },
  REVOKED:  { label: ' Revocado',  className: 'fm-ir-badge fm-ir-badge--revoked'  },
};

// ─────────────────────────────────────────────────────────────────
// COMPONENT
// ─────────────────────────────────────────────────────────────────

const FamilyMembersPage = () => {
  const {
    familyMembers,
    loading,
    loadFamilyMembers,
    addFamilyMember,
    editFamilyMember,
    removeFamilyMember,
    // Fase 3
    incomingRequests,
    loadingIncoming,
    loadIncomingRequests,
    acceptRequest,
    rejectRequest,
    revokeAccess,
    modifyAccess,
  } = useFamilyContext();

  const { user } = useAuth();

  const [showForm, setShowForm]               = useState(false);
  const [editingId, setEditingId]             = useState(null);
  const [editingMember, setEditingMember]     = useState(null);
  const [formData, setFormData]               = useState(EMPTY_FORM);
  // 'no_account' | 'with_account' — solo aplica en modo creación
  const [createMode, setCreateMode]           = useState('no_account');
  const [formErrors, setFormErrors]           = useState({});
  const [submitting, setSubmitting]           = useState(false);
  const [confirmDelete, setConfirmDelete]     = useState(null);
  const [confirmRevoke, setConfirmRevoke]     = useState(null);
  const [actionLoading, setActionLoading]     = useState(null); // tutorRelationId en proceso

  // ── Modal de aceptación con opciones ──
  const [acceptModal, setAcceptModal]         = useState(null); // { tutorRelationId, req }
  const [acceptOptions, setAcceptOptions]     = useState({ allowManagement: true, privateMode: false });

  // ── Modal de modificación de acceso ──
  const [modifyModal, setModifyModal]         = useState(null); // { tutorRelationId, req }
  const [modifyOptions, setModifyOptions]     = useState({ allowManagement: true, privateMode: false });

  // ── C03-14: Modal de consentimiento parental para menores ──
  // Bloquea el submit hasta que el tutor acepte la declaración jurada.
  // pendingPayload se guarda mientras el modal está abierto; se envía sólo si confirma.
  const [parentalConsentModal, setParentalConsentModal] = useState(false);
  const [parentalConsentChecked, setParentalConsentChecked] = useState(false);
  const [pendingPayload, setPendingPayload] = useState(null);

  useEffect(() => {
    loadFamilyMembers();
    loadIncomingRequests();
  }, [loadFamilyMembers, loadIncomingRequests]);

  // ─── Handlers del formulario ───

  const handleOpenCreate = () => {
    setEditingId(null);
    setEditingMember(null);
    setFormData(EMPTY_FORM);
    setFormErrors({});
    setCreateMode('no_account');
    setShowForm(true);
  };

  const handleOpenEdit = (member) => {
    setEditingId(member.id);
    setEditingMember(member);
    setFormData({
      name:    member.name || '',
      surname: member.surname || '',
      email:   member.email || '',
    });
    setFormErrors({});
    setShowForm(true);
  };

  const handleChange = (e) => {
    const { name, value, type, checked } = e.target;
    setFormData((prev) => ({
      ...prev,
      [name]: type === 'checkbox' ? checked : value,
    }));
    // Limpiar error del campo al editar
    if (formErrors[name]) {
      setFormErrors((prev) => ({ ...prev, [name]: null }));
    }
  };

  // Detectar tipo de familiar en modo edición
  const editingHasLinkedAccount = editingMember?.hasLinkedAccount === true;
  const editingIsAccepted       = editingMember?.status === 'ACCEPTED' || editingMember?.status === 'DIRECT';
  const isLinkedAccepted        = editingId && editingHasLinkedAccount && editingIsAccepted;
  const isLinkedPending         = editingId && editingHasLinkedAccount && editingMember?.status === 'PENDING';

  /** Valida el formulario. Devuelve objeto de errores (vacío si todo OK). */
  const validateForm = () => {
    const errors = {};

    if (!editingId) {
      // ── Creación ──────────────────────────────────────────────────
      if (createMode === 'no_account') {
        if (!formData.name.trim())    errors.name    = 'El nombre es obligatorio.';
        if (!formData.surname.trim()) errors.surname = 'El apellido es obligatorio.';
        // Email opcional, pero si se ingresa no puede ser el propio
        const emailVal = formData.email.trim().toLowerCase();
        if (emailVal && emailVal === user?.email?.trim().toLowerCase()) {
          errors.email = 'No podés registrarte como tu propio familiar.';
        }
      } else {
        // with_account: solo email, obligatorio
        if (!formData.email.trim()) {
          errors.email = 'El email es obligatorio para vincular una cuenta VINDA.';
        } else if (formData.email.trim().toLowerCase() === user?.email?.trim().toLowerCase()) {
          errors.email = 'No podés registrarte como tu propio familiar.';
        }
      }
    } else {
      // ── Edición ───────────────────────────────────────────────────
      if (!isLinkedAccepted && !isLinkedPending) {
        if (!formData.name.trim())    errors.name    = 'El nombre es obligatorio.';
        if (!formData.surname.trim()) errors.surname = 'El apellido es obligatorio.';
      }
      const emailVal = formData.email.trim().toLowerCase();
      if (emailVal && emailVal === user?.email?.trim().toLowerCase()) {
        errors.email = 'No podés registrarte como tu propio familiar.';
      }
    }

    return errors;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();

    const errors = validateForm();
    if (Object.keys(errors).length > 0) {
      setFormErrors(errors);
      return;
    }

    let payload;

    if (!editingId) {
      // ── Creación ──────────────────────────────────────────────────
      if (createMode === 'no_account') {
        payload = {
          name:    formData.name.trim(),
          surname: formData.surname.trim(),
          email:   formData.email.trim() || null,
          // C03-14: only forward isMinor when explicitly checked. Backend validates
          // parentalConsentAcknowledged when isMinor=true and rejects with 422 if missing.
          isMinor: !!formData.isMinor,
          parentalConsentAcknowledged: !!formData.parentalConsentAcknowledged,
        };
      } else {
        // with_account: solo email; nombre/apellido vienen de la cuenta al aceptar.
        // Modo with_account NO permite agregar menores — el menor con cuenta propia
        // confirma o rechaza desde su perfil (no requiere consentimiento parental aquí).
        payload = { email: formData.email.trim() };
      }
    } else if (isLinkedAccepted || isLinkedPending) {
      // Edición de cuenta vinculada: el backend solo acepta cambios mínimos
      payload = {};
    } else {
      // Edición de familiar directo
      payload = {
        name:    formData.name.trim() || null,
        surname: formData.surname.trim() || null,
        email:   formData.email.trim() || null,
      };
    }

    // C03-14: blocking parental-consent gate for minors. Pause the submit, open the
    // modal, store the payload — only continue when the user acknowledges the sworn
    // declaration. Edits do not re-trigger the gate (the consent was already given on
    // creation; flipping isMinor on an existing FamilyMember is not currently exposed).
    if (!editingId && createMode === 'no_account' && formData.isMinor && !formData.parentalConsentAcknowledged) {
      setPendingPayload(payload);
      setParentalConsentChecked(false);
      setParentalConsentModal(true);
      return; // do NOT submit yet
    }

    await submitPayload(payload);
  };

  /**
   * Persist the family-member payload — extracted so the parental-consent modal can
   * complete the submission AFTER the tutor acknowledges the sworn declaration.
   * C03-14 (2026-04-25).
   */
  const submitPayload = async (payload) => {
    setSubmitting(true);
    try {
      if (editingId) {
        await editFamilyMember(editingId, payload);
      } else {
        await addFamilyMember(payload);
        if (payload.email) loadIncomingRequests();
      }

      setShowForm(false);
      setFormData(EMPTY_FORM);
      setFormErrors({});
      setEditingId(null);
      setEditingMember(null);
      setPendingPayload(null);
      setParentalConsentModal(false);
      setParentalConsentChecked(false);
    } catch (err) {
      const msg = err?.message || 'Error al guardar familiar';
      if (msg.toLowerCase().includes('propio familiar') || msg.toLowerCase().includes('registrarte')) {
        setFormErrors((prev) => ({ ...prev, email: msg }));
      } else {
        showToast(msg, 'error');
      }
    } finally {
      setSubmitting(false);
    }
  };

  /** C03-14: tutor confirmed parental consent — re-attempt the original submission. */
  const handleConfirmParentalConsent = async () => {
    if (!parentalConsentChecked || !pendingPayload) return;
    const stamped = { ...pendingPayload, parentalConsentAcknowledged: true };
    // Persist the acknowledgement back into the form so the next render reflects it
    // and a re-submit (e.g. on validation error) does not re-open the modal.
    setFormData((prev) => ({ ...prev, parentalConsentAcknowledged: true }));
    await submitPayload(stamped);
  };

  const handleDelete = async (id) => {
    try {
      await removeFamilyMember(id);
      setConfirmDelete(null);
    } catch (err) {
      showToast(err?.message || 'Error al eliminar familiar', 'error');
    }
  };

  // ─── Handlers de solicitudes entrantes (Fase 3) ───

  /** Abre el modal de aceptación con opciones para una solicitud PENDING. */
  const handleOpenAcceptModal = (req) => {
    setAcceptOptions({ allowManagement: req.isDependent ?? true, privateMode: false });
    setAcceptModal({ tutorRelationId: req.tutorRelationId, req });
  };

  /** Confirma la aceptación con las opciones seleccionadas. */
  const handleConfirmAccept = async () => {
    if (!acceptModal) return;
    setActionLoading(acceptModal.tutorRelationId);
    try {
      await acceptRequest(acceptModal.tutorRelationId, acceptOptions);
      setAcceptModal(null);
    } catch (err) {
      showToast(err?.message || 'Error al aceptar la solicitud', 'error');
    } finally {
      setActionLoading(null);
    }
  };

  const handleReject = async (tutorRelationId) => {
    setActionLoading(tutorRelationId);
    try {
      await rejectRequest(tutorRelationId);
    } catch (err) {
      showToast(err?.message || 'Error al rechazar la solicitud', 'error');
    } finally {
      setActionLoading(null);
    }
  };

  const handleRevoke = async (tutorRelationId) => {
    setActionLoading(tutorRelationId);
    try {
      await revokeAccess(tutorRelationId);
      setConfirmRevoke(null);
    } catch (err) {
      showToast(err?.message || 'Error al revocar el acceso', 'error');
    } finally {
      setActionLoading(null);
    }
  };

  /** Abre el modal para modificar el nivel de acceso de un tutor ACCEPTED. */
  const handleOpenModifyModal = (req) => {
    setModifyOptions({
      allowManagement: req.grantedManagement ?? req.isDependent ?? false,
      privateMode: req.isPrivate ?? false,
    });
    setModifyModal({ tutorRelationId: req.tutorRelationId, req });
  };

  /** Confirma la modificación de acceso. */
  const handleConfirmModify = async () => {
    if (!modifyModal) return;
    setActionLoading(modifyModal.tutorRelationId);
    try {
      await modifyAccess(modifyModal.tutorRelationId, modifyOptions);
      setModifyModal(null);
    } catch (err) {
      showToast(err?.message || 'Error al modificar el acceso', 'error');
    } finally {
      setActionLoading(null);
    }
  };

  const pendingRequests   = incomingRequests.filter((r) => r.status === 'PENDING');
  const acceptedRequests  = incomingRequests.filter((r) => r.status === 'ACCEPTED');
  const otherRequests     = incomingRequests.filter((r) => r.status !== 'PENDING' && r.status !== 'ACCEPTED');

  /** Etiqueta legible del modo de acceso actual de un vínculo ACCEPTED. */
  const accessModeLabel = (req) => {
    if (req.isPrivate)          return ' Modo privado';
    if (req.grantedManagement)  return ' Gestión completa';
    return ' Solo lectura';
  };

  // ─────────────────────────────────────────────────────────────────
  // RENDER
  // ─────────────────────────────────────────────────────────────────

  return (
    <div className="fm-page">

      {/* ══════════════════════════════════════════════════
          SECCIÓN: Solicitudes pendientes y otras
          Solo se muestra si hay solicitudes PENDING u otras (historial).
      ══════════════════════════════════════════════════ */}
      {!loadingIncoming && (pendingRequests.length > 0 || otherRequests.length > 0) && (
        <section className="fm-incoming">
          <div className="fm-incoming__header">
            <h2 className="fm-incoming__title">
               Solicitudes de tutela
              {pendingRequests.length > 0 && (
                <span className="fm-incoming__badge">{pendingRequests.length}</span>
              )}
            </h2>
            <p className="fm-incoming__subtitle">
              Otros usuarios de VINDA te registraron como familiar. Decidí qué nivel de
              acceso querés otorgar o rechazá la solicitud.
            </p>
          </div>

          <div className="fm-ir-list">
            {[...pendingRequests, ...otherRequests].map((req) => {
              const statusInfo = STATUS_CONFIG[req.status] ?? { label: req.status, className: '' };
              const isLoading  = actionLoading === req.tutorRelationId;

              return (
                <div
                  key={req.tutorRelationId}
                  className={`fm-ir-card fm-ir-card--${req.status.toLowerCase()}`}
                >
                  {/* Estado */}
                  <span className={statusInfo.className}>{statusInfo.label}</span>

                  {/* Datos del tutor */}
                  <div className="fm-ir-card__info">
                    <p className="fm-ir-card__tutor">
                      <strong>{req.tutorName ?? '—'}</strong>
                      {req.tutorEmail && (
                        <span className="fm-ir-card__email"> · {req.tutorEmail}</span>
                      )}
                    </p>
                    <p className="fm-ir-card__meta">
                      Solicitud de tutela
                      {req.isDependent
                        ? ' ·  Pide gestión completa (reservar y cancelar turnos)'
                        : ' ·  Solo visualización del calendario'}
                    </p>
                    <p className="fm-ir-card__date">
                      Solicitud enviada el {formatDate(req.requestedAt)}
                      {req.respondedAt && ` · Respondida el ${formatDate(req.respondedAt)}`}
                    </p>
                  </div>

                  {/* Acciones */}
                  <div className="fm-ir-card__actions">
                    {req.status === 'PENDING' && (
                      <>
                        <button
                          className="fm-btn fm-btn--success"
                          disabled={isLoading}
                          onClick={() => handleOpenAcceptModal(req)}
                        >
                           Aceptar...
                        </button>
                        <button
                          className="fm-btn fm-btn--danger"
                          disabled={isLoading}
                          onClick={() => handleReject(req.tutorRelationId)}
                        >
                          {isLoading ? '...' : ' Rechazar'}
                        </button>
                      </>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* ══════════════════════════════════════════════════
          SECCIÓN: Mis familiares (como tutor)
      ══════════════════════════════════════════════════ */}
      <div className="fm-header">
        <div>
          <h1 className="fm-title"> Mis Familiares</h1>
          <p className="fm-subtitle">
            Gestioná los familiares para quienes podés reservar turnos.
            Podés registrar hasta <strong>10 familiares</strong>.
          </p>
        </div>
        <button className="fm-btn fm-btn--primary" onClick={handleOpenCreate}>
          + Agregar familiar
        </button>
      </div>

      {/* ── Info box ── */}
      <div className="fm-info-box">
        <span className="fm-info-icon">ℹ</span>
        <span>
          Podés registrar hasta <strong>10 familiares</strong> y reservar turnos a su nombre.
          Los strikes por cancelaciones tardías se registran al familiar que asiste, no a vos.
          <br />
          <strong> Si el familiar tiene cuenta en VINDA:</strong> recibirá una solicitud de
          confirmación y podrá elegir qué acceso otorgarte.
        </span>
      </div>

      {/* ── Lista ── */}
      {loading ? (
        <div className="fm-loading"><LoadingSpinnerBlock minHeight="200px" /></div>
      ) : familyMembers.length === 0 ? (
        <div className="fm-empty">
          <p className="fm-empty__icon"></p>
          <p className="fm-empty__text">No tenés familiares registrados.</p>
          <p className="fm-empty__hint">
            Hacé clic en <strong>"+ Agregar familiar"</strong> para empezar.
          </p>
        </div>
      ) : (
        <div className="fm-grid">
          {familyMembers.map((member) => (
            <div key={member.id} className="fm-card">
              <div className="fm-card__header">
                <span className="fm-card__name">
                  {member.fullName && member.fullName.trim()
                    ? member.fullName
                    : member.email || 'Sin nombre'}
                </span>
                <div className="fm-card__badges">
                  {member.hasLinkedAccount ? (
                    <span className="fm-badge fm-badge--linked-account">Familiar con cuenta VINDA</span>
                  ) : (
                    <span className="fm-badge fm-badge--no-account">Familiar sin cuenta VINDA</span>
                  )}
                  {member.status === 'PENDING' ? (
                    <span className="fm-badge fm-badge--pending"> Pendiente</span>
                  ) : member.isDependent ? (
                    <span className="fm-badge fm-badge--dependent"> Gestión completa</span>
                  ) : member.isPrivate ? (
                    <span className="fm-badge fm-badge--private"> Modo privado</span>
                  ) : (
                    <span className="fm-badge fm-badge--view-only"> Solo lectura</span>
                  )}
                </div>
              </div>

              {member.status === 'PENDING' && (
                <div className="fm-card__pending-notice">
                   Esperando que <strong>{member.email}</strong> acepte tu solicitud.
                  El vínculo estará activo cuando confirme.
                </div>
              )}

              <div className="fm-card__body">
                {member.email && (
                  <div className="fm-card__row">
                    <span className="fm-card__label">Email</span>
                    <span>{member.email}</span>
                  </div>
                )}
              </div>

              <div className="fm-card__actions">
                <button
                  className="fm-btn fm-btn--ghost"
                  onClick={() => handleOpenEdit(member)}
                >
                  Editar
                </button>
                <button
                  className="fm-btn fm-btn--danger"
                  onClick={() => setConfirmDelete(member.id)}
                >
                  Eliminar
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* ══════════════════════════════════════════════════
          SECCIÓN: Quién me tutela (vínculos ACCEPTED activos)
          ══════════════════════════════════════════════════ */}
      {!loadingIncoming && acceptedRequests.length > 0 && (
        <section className="fm-tutors-section">
          <div className="fm-incoming__header">
            <h2 className="fm-incoming__title"> Quién me tutela</h2>
            <p className="fm-incoming__subtitle">
              Estas personas tienen acceso a tu calendario en VINDA.
              Podés modificar su nivel de acceso o revocar el vínculo en cualquier momento.
            </p>
          </div>

          <div className="fm-ir-list">
            {acceptedRequests.map((req) => {
              const isLoading = actionLoading === req.tutorRelationId;
              return (
                <div key={req.tutorRelationId} className="fm-ir-card fm-ir-card--accepted">
                  <div className="fm-ir-card__top-row">
                    <span className="fm-ir-badge fm-ir-badge--accepted"> Activo</span>
                    <span className="fm-access-mode-badge">{accessModeLabel(req)}</span>
                  </div>

                  <div className="fm-ir-card__info">
                    <p className="fm-ir-card__tutor">
                      <strong>{req.tutorName ?? '—'}</strong>
                      {req.tutorEmail && (
                        <span className="fm-ir-card__email"> · {req.tutorEmail}</span>
                      )}
                    </p>
                    <p className="fm-ir-card__date">
                      Vínculo aceptado el {formatDate(req.respondedAt)}
                    </p>
                  </div>

                  <div className="fm-ir-card__actions">
                    <button
                      className="fm-btn fm-btn--secondary"
                      disabled={isLoading}
                      onClick={() => handleOpenModifyModal(req)}
                    >
                       Modificar acceso
                    </button>
                    <button
                      className="fm-btn fm-btn--danger"
                      disabled={isLoading}
                      onClick={() => setConfirmRevoke(req.tutorRelationId)}
                    >
                       Revocar
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* ── Modal: Formulario crear/editar ── */}
      {showForm && (
        <div className="fm-modal-overlay" onClick={() => setShowForm(false)}>
          <div className="fm-modal" onClick={(e) => e.stopPropagation()}>
            <div className="fm-modal__header">
              <h2>{editingId ? 'Editar familiar' : 'Agregar familiar'}</h2>
              <button className="fm-modal__close" onClick={() => setShowForm(false)}>
                ×
              </button>
            </div>

            <form className="fm-form" onSubmit={handleSubmit} noValidate>

              {/* ── MODO CREACIÓN: selector de tipo ─────────────────────── */}
              {!editingId && (
                <div className="fm-mode-selector">
                  <button
                    type="button"
                    className={`fm-mode-btn${createMode === 'no_account' ? ' fm-mode-btn--active' : ''}`}
                    onClick={() => { setCreateMode('no_account'); setFormData(EMPTY_FORM); setFormErrors({}); }}
                  >
                     Familiar sin cuenta VINDA
                  </button>
                  <button
                    type="button"
                    className={`fm-mode-btn${createMode === 'with_account' ? ' fm-mode-btn--active' : ''}`}
                    onClick={() => { setCreateMode('with_account'); setFormData(EMPTY_FORM); setFormErrors({}); }}
                  >
                     Familiar con cuenta VINDA
                  </button>
                </div>
              )}

              {/* ── CREACIÓN "Sin cuenta": nombre + apellido + email opcional ── */}
              {!editingId && createMode === 'no_account' && (
                <>
                  <div className="fm-form__row">
                    <div className="fm-form__group">
                      <label>Nombre *</label>
                      <input
                        type="text"
                        name="name"
                        value={formData.name}
                        onChange={handleChange}
                        maxLength={100}
                        placeholder="Nombre"
                        autoFocus
                        className={formErrors.name ? 'fm-input--error' : ''}
                      />
                      {formErrors.name && <small className="fm-form__error">{formErrors.name}</small>}
                    </div>
                    <div className="fm-form__group">
                      <label>Apellido *</label>
                      <input
                        type="text"
                        name="surname"
                        value={formData.surname}
                        onChange={handleChange}
                        maxLength={100}
                        placeholder="Apellido"
                        className={formErrors.surname ? 'fm-input--error' : ''}
                      />
                      {formErrors.surname && <small className="fm-form__error">{formErrors.surname}</small>}
                    </div>
                  </div>
                  <div className="fm-form__group">
                    <label>Email <span className="fm-form__label-hint">(opcional)</span></label>
                    <input
                      type="email"
                      name="email"
                      value={formData.email}
                      onChange={handleChange}
                      placeholder="email@ejemplo.com"
                      className={formErrors.email ? 'fm-input--error' : ''}
                    />
                    {formErrors.email
                      ? <small className="fm-form__error">{formErrors.email}</small>
                      : <small className="fm-form__hint">Solo para contacto interno. No genera solicitud VINDA.</small>
                    }
                  </div>
                  {/* C03-14 (2026-04-25): minor flag — when checked, the parental-consent
                      modal blocks submit until the tutor acknowledges the sworn declaration. */}
                  <div className="fm-form__group">
                    <label className="fm-form__checkbox-label">
                      <input
                        type="checkbox"
                        name="isMinor"
                        checked={!!formData.isMinor}
                        onChange={handleChange}
                      />
                      <span>Este familiar es <strong>menor de edad</strong></span>
                    </label>
                    {formData.isMinor && (
                      <small className="fm-form__hint">
                        Al guardar, te pediremos confirmar bajo declaración jurada que sos
                        padre/madre o tutor legal del menor (Ley 25.326 Art. 7).
                      </small>
                    )}
                  </div>
                </>
              )}

              {/* ── CREACIÓN "Con cuenta VINDA": solo email ────────────── */}
              {!editingId && createMode === 'with_account' && (
                <div className="fm-form__group">
                  <label>Email *</label>
                  <input
                    type="email"
                    name="email"
                    value={formData.email}
                    onChange={handleChange}
                    placeholder="email@ejemplo.com"
                    autoFocus
                    className={formErrors.email ? 'fm-input--error' : ''}
                  />
                  {formErrors.email
                    ? <small className="fm-form__error">{formErrors.email}</small>
                    : <small className="fm-form__hint">
                        Se enviará una solicitud al familiar para que acepte o rechace el vínculo.
                        Su nombre se mostrará desde su cuenta una vez que acepte.
                      </small>
                  }
                </div>
              )}

              {/* ── EDICIÓN: familiar con cuenta vinculada (acepto o pendiente) ── */}
              {editingId && editingHasLinkedAccount && (
                <>
                  <div className="fm-form__linked-notice">
                     Este familiar tiene una cuenta VINDA vinculada
                    {isLinkedAccepted ? ' y el vínculo está activo.' : ' (solicitud pendiente de aceptación).'}
                    {' '}No hay datos editables por el momento.
                  </div>
                  <div className="fm-form__group">
                    <label>Email</label>
                    <input
                      type="email"
                      name="email"
                      value={formData.email}
                      disabled
                      className="fm-input--readonly"
                    />
                    <small className="fm-form__hint">El email no puede modificarse mientras haya una cuenta vinculada.</small>
                  </div>
                </>
              )}

              {/* ── EDICIÓN: familiar directo (sin cuenta) ─────────────── */}
              {editingId && !editingHasLinkedAccount && (
                <>
                  <div className="fm-form__row">
                    <div className="fm-form__group">
                      <label>Nombre *</label>
                      <input
                        type="text"
                        name="name"
                        value={formData.name}
                        onChange={handleChange}
                        maxLength={100}
                        placeholder="Nombre"
                        className={formErrors.name ? 'fm-input--error' : ''}
                      />
                      {formErrors.name && <small className="fm-form__error">{formErrors.name}</small>}
                    </div>
                    <div className="fm-form__group">
                      <label>Apellido *</label>
                      <input
                        type="text"
                        name="surname"
                        value={formData.surname}
                        onChange={handleChange}
                        maxLength={100}
                        placeholder="Apellido"
                        className={formErrors.surname ? 'fm-input--error' : ''}
                      />
                      {formErrors.surname && <small className="fm-form__error">{formErrors.surname}</small>}
                    </div>
                  </div>
                  <div className="fm-form__group">
                    <label>Email <span className="fm-form__label-hint">(opcional)</span></label>
                    <input
                      type="email"
                      name="email"
                      value={formData.email}
                      onChange={handleChange}
                      placeholder="email@ejemplo.com"
                      className={formErrors.email ? 'fm-input--error' : ''}
                    />
                    {formErrors.email
                      ? <small className="fm-form__error">{formErrors.email}</small>
                      : <small className="fm-form__hint">
                          Si el email tiene cuenta en VINDA, se enviará una solicitud de confirmación.
                        </small>
                    }
                  </div>
                </>
              )}

              <div className="fm-form__actions">
                <button
                  type="button"
                  className="fm-btn fm-btn--ghost"
                  onClick={() => setShowForm(false)}
                >
                  Cancelar
                </button>
                <button
                  type="submit"
                  className="fm-btn fm-btn--primary"
                  disabled={submitting}
                >
                  {submitting ? 'Guardando...' : editingId ? 'Guardar cambios' : 'Agregar familiar'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ── Modal: Confirmar eliminación ── */}
      {confirmDelete && (
        <div className="fm-modal-overlay" onClick={() => setConfirmDelete(null)}>
          <div className="fm-modal fm-modal--small" onClick={(e) => e.stopPropagation()}>
            <div className="fm-modal__header">
              <h2> Eliminar familiar</h2>
            </div>
            <p className="fm-confirm__text">
              ¿Estás seguro de que querés eliminar este familiar?
              Los turnos ya reservados no se verán afectados.
            </p>
            <div className="fm-form__actions">
              <button className="fm-btn fm-btn--ghost" onClick={() => setConfirmDelete(null)}>
                Cancelar
              </button>
              <button className="fm-btn fm-btn--danger" onClick={() => handleDelete(confirmDelete)}>
                Sí, eliminar
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: Aceptar solicitud con opciones de acceso ── */}
      {acceptModal && (
        <div className="fm-modal-overlay" onClick={() => setAcceptModal(null)}>
          <div className="fm-modal" onClick={(e) => e.stopPropagation()}>
            <div className="fm-modal__header">
              <h2> Aceptar solicitud de {acceptModal.req.tutorName ?? 'este usuario'}</h2>
              <button className="fm-modal__close" onClick={() => setAcceptModal(null)}>×</button>
            </div>

            <p className="fm-confirm__text">
              Elegí qué nivel de acceso querés otorgarle a su calendario:
            </p>

            <div className="fm-access-options">
              {/* Opción A: Gestión completa */}
              <label className={`fm-access-option ${!acceptOptions.privateMode && acceptOptions.allowManagement ? 'fm-access-option--selected' : ''}`}>
                <input
                  type="radio"
                  name="accessMode"
                  checked={!acceptOptions.privateMode && acceptOptions.allowManagement}
                  onChange={() => setAcceptOptions({ allowManagement: true, privateMode: false })}
                />
                <div className="fm-access-option__content">
                  <span className="fm-access-option__icon"></span>
                  <div>
                    <strong>Gestión completa</strong>
                    <p>Puede ver tu calendario con todos los detalles y reservar / cancelar turnos a tu nombre.</p>
                  </div>
                </div>
              </label>

              {/* Opción C: Solo lectura */}
              <label className={`fm-access-option ${!acceptOptions.privateMode && !acceptOptions.allowManagement ? 'fm-access-option--selected' : ''}`}>
                <input
                  type="radio"
                  name="accessMode"
                  checked={!acceptOptions.privateMode && !acceptOptions.allowManagement}
                  onChange={() => setAcceptOptions({ allowManagement: false, privateMode: false })}
                />
                <div className="fm-access-option__content">
                  <span className="fm-access-option__icon"></span>
                  <div>
                    <strong>Solo lectura</strong>
                    <p>Puede ver tu calendario completo (servicio, profesional, horarios) pero NO puede reservar ni cancelar.</p>
                  </div>
                </div>
              </label>

              {/* Opción D: Modo privado */}
              <label className={`fm-access-option ${acceptOptions.privateMode ? 'fm-access-option--selected' : ''}`}>
                <input
                  type="radio"
                  name="accessMode"
                  checked={acceptOptions.privateMode}
                  onChange={() => setAcceptOptions({ allowManagement: false, privateMode: true })}
                />
                <div className="fm-access-option__content">
                  <span className="fm-access-option__icon"></span>
                  <div>
                    <strong>Modo privado</strong>
                    <p>Solo ve que tenés turnos (horarios ocupados / libres), pero NO ve el servicio, profesional ni detalles. Sin posibilidad de gestionar.</p>
                  </div>
                </div>
              </label>
            </div>

            <div className="fm-form__actions">
              <button className="fm-btn fm-btn--ghost" onClick={() => setAcceptModal(null)}>
                Cancelar
              </button>
              <button
                className="fm-btn fm-btn--success"
                disabled={actionLoading === acceptModal.tutorRelationId}
                onClick={handleConfirmAccept}
              >
                {actionLoading === acceptModal.tutorRelationId ? 'Aceptando...' : 'Confirmar aceptación'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: Modificar nivel de acceso de un tutor activo ── */}
      {modifyModal && (
        <div className="fm-modal-overlay" onClick={() => setModifyModal(null)}>
          <div className="fm-modal" onClick={(e) => e.stopPropagation()}>
            <div className="fm-modal__header">
              <h2> Modificar acceso de {modifyModal.req.tutorName ?? 'este tutor'}</h2>
              <button className="fm-modal__close" onClick={() => setModifyModal(null)}>×</button>
            </div>

            <p className="fm-confirm__text">
              Cambiá el nivel de acceso que tiene este tutor a tu calendario.
              El cambio se aplica de forma inmediata.
            </p>

            <div className="fm-access-options">
              {/* Gestión completa */}
              <label className={`fm-access-option ${!modifyOptions.privateMode && modifyOptions.allowManagement ? 'fm-access-option--selected' : ''}`}>
                <input
                  type="radio"
                  name="modifyAccessMode"
                  checked={!modifyOptions.privateMode && modifyOptions.allowManagement}
                  onChange={() => setModifyOptions({ allowManagement: true, privateMode: false })}
                />
                <div className="fm-access-option__content">
                  <span className="fm-access-option__icon"></span>
                  <div>
                    <strong>Gestión completa</strong>
                    <p>Ve todo y puede reservar / cancelar turnos a tu nombre.</p>
                  </div>
                </div>
              </label>

              {/* Solo lectura */}
              <label className={`fm-access-option ${!modifyOptions.privateMode && !modifyOptions.allowManagement ? 'fm-access-option--selected' : ''}`}>
                <input
                  type="radio"
                  name="modifyAccessMode"
                  checked={!modifyOptions.privateMode && !modifyOptions.allowManagement}
                  onChange={() => setModifyOptions({ allowManagement: false, privateMode: false })}
                />
                <div className="fm-access-option__content">
                  <span className="fm-access-option__icon"></span>
                  <div>
                    <strong>Solo lectura</strong>
                    <p>Ve los detalles completos pero no puede actuar sobre tu calendario.</p>
                  </div>
                </div>
              </label>

              {/* Modo privado */}
              <label className={`fm-access-option ${modifyOptions.privateMode ? 'fm-access-option--selected' : ''}`}>
                <input
                  type="radio"
                  name="modifyAccessMode"
                  checked={modifyOptions.privateMode}
                  onChange={() => setModifyOptions({ allowManagement: false, privateMode: true })}
                />
                <div className="fm-access-option__content">
                  <span className="fm-access-option__icon"></span>
                  <div>
                    <strong>Modo privado</strong>
                    <p>Solo ve horarios ocupados / libres, sin detalles. Sin gestión.</p>
                  </div>
                </div>
              </label>
            </div>

            <div className="fm-form__actions">
              <button className="fm-btn fm-btn--ghost" onClick={() => setModifyModal(null)}>
                Cancelar
              </button>
              <button
                className="fm-btn fm-btn--primary"
                disabled={actionLoading === modifyModal.tutorRelationId}
                onClick={handleConfirmModify}
              >
                {actionLoading === modifyModal.tutorRelationId ? 'Guardando...' : 'Guardar cambios'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: Consentimiento parental (C03-14, Ley 25.326 Art. 7) ── */}
      {/* Blocking modal: el tutor NO puede continuar sin marcar el checkbox.
          Al confirmar, se incluye parentalConsentAcknowledged=true en el payload y el backend
          persiste un FamilyMemberTutorConsent con timestamp server-side. */}
      {parentalConsentModal && (
        <div
          className="fm-modal-overlay"
          role="dialog"
          aria-modal="true"
          aria-labelledby="parental-consent-title"
        >
          <div className="fm-modal" onClick={(e) => e.stopPropagation()}>
            <div className="fm-modal__header">
              <h2 id="parental-consent-title">
                Consentimiento parental requerido
              </h2>
            </div>

            <p className="fm-confirm__text">
              Estás registrando a un menor de edad. La Ley 25.326 (Art. 7) exige el
              consentimiento del padre, madre o tutor legal para tratar sus datos.
            </p>

            <div
              className="fm-form__group"
              style={{
                background: 'rgba(255,255,255,0.04)',
                padding: '12px',
                borderRadius: '8px',
                fontSize: '0.875rem',
              }}
            >
              {PARENTAL_CONSENT_TEXT}
              <br />
              <small style={{ opacity: 0.7 }}>
                (Texto v{PARENTAL_CONSENT_TEXT_VERSION} — registro auditable de
                consentimiento.)
              </small>
            </div>

            <div className="fm-form__group" style={{ marginTop: '12px' }}>
              <label className="fm-form__checkbox-label">
                <input
                  type="checkbox"
                  checked={parentalConsentChecked}
                  onChange={(e) => setParentalConsentChecked(e.target.checked)}
                />
                <span>
                  <strong>Acepto bajo declaración jurada</strong> ser el padre, madre o
                  tutor legal del menor y autorizo el tratamiento de sus datos por VINDA.
                </span>
              </label>
            </div>

            <div className="fm-form__actions">
              <button
                type="button"
                className="fm-btn fm-btn--ghost"
                onClick={() => {
                  setParentalConsentModal(false);
                  setPendingPayload(null);
                  setParentalConsentChecked(false);
                }}
                disabled={submitting}
              >
                Cancelar
              </button>
              <button
                type="button"
                className="fm-btn fm-btn--primary"
                onClick={handleConfirmParentalConsent}
                disabled={!parentalConsentChecked || submitting}
                aria-disabled={!parentalConsentChecked || submitting}
              >
                {submitting ? 'Guardando...' : 'Acepto y guardar'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* ── Modal: Confirmar revocación ── */}
      {confirmRevoke && (
        <div className="fm-modal-overlay" onClick={() => setConfirmRevoke(null)}>
          <div className="fm-modal fm-modal--small" onClick={(e) => e.stopPropagation()}>
            <div className="fm-modal__header">
              <h2> Revocar acceso</h2>
            </div>
            <p className="fm-confirm__text">
              ¿Estás seguro de que querés revocar el acceso de este tutor?
              No podrá reservar ni ver tu calendario hasta que vuelvas a aceptar.
            </p>
            <div className="fm-form__actions">
              <button className="fm-btn fm-btn--ghost" onClick={() => setConfirmRevoke(null)}>
                Cancelar
              </button>
              <button
                className="fm-btn fm-btn--danger"
                disabled={actionLoading === confirmRevoke}
                onClick={() => handleRevoke(confirmRevoke)}
              >
                {actionLoading === confirmRevoke ? 'Revocando...' : 'Sí, revocar'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default FamilyMembersPage;
