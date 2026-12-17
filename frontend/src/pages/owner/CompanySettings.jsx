import React, { useEffect, useState, useCallback } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { companyWallOwnerAPI } from '../../services/api/companyWallOwnerAPI';
import { bookingConfigAPI } from '../../services/api/bookingConfigAPI';
import { strikeAPI } from '../../services/api/strikeAPI';
import { closureAPI, defaultBranchAPI, visibilityAPI, paymentDeadlineAPI, manualConfirmAPI, coordinatorVerifyAPI } from '../../services/api/companySettingsAPI';
import CoordinatorWhatsappVerifyModal from '../../components/company-settings/CoordinatorWhatsappVerifyModal';
// ErrorMessage para estados de error en tabs con fetch (EJE 10 V1.0 Laura)
import ErrorMessage from '../../components/ui/ErrorMessage';
import { companyConfigurationAPI } from '../../services/api/companyConfigurationAPI';
import { dynamicSlotsAPI } from '../../services/api/dynamicSlotsAPI';
import { professionalStatsToggleAPI } from '../../services/api/ownerClientsAPI';
import { briefingConfigAPI } from '../../services/api/briefingConfigAPI';
import { ownerAPI } from '../../services/api/ownerAPI';
import { publicCompaniesAPI } from '../../services/api/publicCompaniesAPI';
import HolidayConfigSettings from '../../components/settings/HolidayConfigSettings';
import ReminderConfigSettings from '../../components/settings/ReminderConfigSettings';
import { MercadoPagoConnect } from '../../components/settings/MercadoPagoConnect';
import { PaypalConnect } from '../../components/settings/PaypalConnect';
import OwnerAbsencesPanel from '../../components/owner/OwnerAbsencesPanel';
import { getCompanyRatings } from '../../services/api/ratingAPI';
import { getAssignments, toggleScheduleOnly, getScheduleOnlyEmployees } from '../../services/api/employeeScheduleAPI';
import { ProfessionalMpOAuthPanel } from '../../components/settings/ProfessionalMpOAuthPanel';
import { ProfessionalPaypalPanel } from '../../components/settings/ProfessionalPaypalPanel';
import { MarketplaceSplitToggle } from '../../components/settings/MarketplaceSplitToggle';
import { getCompanyProfessionals } from '../../services/api/professionalManagementAPI';
import { showToast } from '../../utils/showToast';
import { useAuth } from '../../state/AuthContext';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
// C import removed — all colors now use CSS design tokens via var(--color-*)
import './CompanySettings.css';

const TABS = [
  { id: 'profile',       label: 'Perfil público' },
  { id: 'configuration', label: 'Configuración' },
  { id: 'closure',       label: 'Cierre temporal' },
  { id: 'messages',      label: 'Mensajes' },
  { id: 'booking',       label: 'Reservas' },
  // EJE 10 (V1.0 Laura — 2026-05-22): tab para activar modo confirmación manual.
  // Ubicado contiguo a 'booking' porque conceptualmente es una variante del flujo de reserva.
  // Tab id en kebab-case por consistencia con 'dynamic-slots'.
  { id: 'manual-confirm', label: 'Confirmación manual' },
  { id: 'cancellations', label: 'Cancelaciones' },
  { id: 'absences',      label: 'Ausencias' },
  { id: 'ratings',       label: 'Calificaciones' },
  { id: 'employees',     label: 'Horarios de trabajo' },
  { id: 'reminders',     label: 'Recordatorios' },
  { id: 'holidays',      label: 'Feriados' },
  { id: 'dynamic-slots',  label: 'Slots dinámicos' },
  // [UX-LOCK] Tab id must stay 'integrations' — MP OAuth callback redirects to ?tab=integrations
  { id: 'integrations',   label: 'Cómo cobro' },
  { id: 'briefing',       label: 'Briefing matutino' },
];

// ── componentes pequeños ──────────────────────────────────────────────────────

const SectionTitle = ({ children }) => (
  <div className="cs-section-title">{children}</div>
);

const Field = ({ label, hint, children }) => (
  <div className="cs-field">
    <label className="cs-field__label">{label}</label>
    {hint && <span className="cs-field__hint">{hint}</span>}
    {children}
  </div>
);

const Toggle = ({ value, onChange }) => (
  <div
    onClick={() => onChange(!value)}
    className={`cs-toggle ${value ? 'cs-toggle--on' : 'cs-toggle--off'}`}
  >
    <div className={`cs-toggle__thumb ${value ? 'cs-toggle__thumb--on' : 'cs-toggle__thumb--off'}`} />
  </div>
);

const SaveBtn = ({ saving, onClick, label = 'Guardar cambios' }) => (
  <button onClick={onClick} disabled={saving} className="cs-btn-primary">
    {saving ? 'Guardando…' : label}
  </button>
);

// ── Tab: Perfil público ───────────────────────────────────────────────────────

const ProfileTab = ({ company }) => {
  const [form, setForm] = useState({
    description: company?.description || '',
    profilePictureUrl: company?.profilePictureUrl || '',
    coverPictureUrl: company?.coverPictureUrl || '',
    websiteUrl: company?.websiteUrl || '',
    phone: company?.phone || '',
    contactEmail: company?.contactEmail || '',
  });
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (company) {
      setForm({
        description:       company.description       || '',
        profilePictureUrl: company.profilePictureUrl || '',
        coverPictureUrl:   company.coverPictureUrl   || '',
        websiteUrl:        company.websiteUrl        || '',
        phone:             company.phone             || '',
        contactEmail:      company.contactEmail      || '',
      });
    }
  }, [company?.id]);

  const handleSave = async () => {
    setSaving(true);
    try {
      await companyWallOwnerAPI.updateProfile(company.id, form);
      showToast('Perfil guardado', 'success');
    } catch {
      showToast('No se pudo guardar el perfil. Revisá los campos e intentá de nuevo.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const f = (key) => ({
    value: form[key],
    onChange: (e) => setForm(p => ({ ...p, [key]: e.target.value })),
    className: 'cs-input',
  });

  return (
    <div className="cs-col cs-col--sm">
      <SectionTitle>Identidad visual</SectionTitle>
      <Field label="Logo / foto de perfil" hint="URL de imagen cuadrada (recomendado 400×400 px)">
        <input type="url" placeholder="https://…" {...f('profilePictureUrl')} />
        {form.profilePictureUrl && (
          <img src={form.profilePictureUrl} alt="preview"
            className="cs-avatar-preview"
            onError={e => { e.currentTarget.style.display = 'none'; }} />
        )}
      </Field>
      <Field label="Foto de portada" hint="URL de imagen horizontal (recomendado 1200×300 px)">
        <input type="url" placeholder="https://…" {...f('coverPictureUrl')} />
        {form.coverPictureUrl && (
          <img src={form.coverPictureUrl} alt="portada preview"
            className="cs-cover-preview"
            onError={e => { e.currentTarget.style.display = 'none'; }} />
        )}
      </Field>

      <hr className="cs-divider" />
      <SectionTitle>Descripción y contacto</SectionTitle>

      <Field label="Descripción pública">
        <textarea rows={4} placeholder="Contá de qué se trata tu empresa…" {...f('description')}
          className="cs-input cs-textarea" />
      </Field>

      {[
        { key: 'websiteUrl',   label: 'Sitio web',     placeholder: 'https://miempresa.com',  type: 'url'   },
        { key: 'phone',        label: 'Teléfono',      placeholder: '+54 9 11 1234-5678',     type: 'tel'   },
        { key: 'contactEmail', label: 'Email público', placeholder: 'contacto@miempresa.com', type: 'email' },
      ].map(({ key, label, placeholder, type }) => (
        <Field key={key} label={label}>
          <input type={type} placeholder={placeholder} {...f(key)} />
        </Field>
      ))}

      <SaveBtn saving={saving} onClick={handleSave} />
    </div>
  );
};

// ── Tab: Mensajes ─────────────────────────────────────────────────────────────

const MessagesTab = ({ companyId }) => {
  const [branches, setBranches]         = useState([]);
  const [defaultBranchId, setDefaultBranchId] = useState(null);
  const [saving, setSaving]             = useState(false);
  const [loadError, setLoadError]       = useState(null);

  const [chatConfig, setChatConfig] = useState(null);
  const [savingChat, setSavingChat] = useState(false);

  useEffect(() => {
    Promise.all([
      ownerAPI.getBranches().catch(() => []),
      defaultBranchAPI.get(companyId).catch(() => ({ branchId: null })),
      ownerAPI.getChatConfig().catch(() => null),
    ]).then(([branchList, current, config]) => {
      const list = Array.isArray(branchList) ? branchList : [];
      setBranches(list);
      setDefaultBranchId(current?.branchId ?? null);
      if (config) setChatConfig(config);
    }).catch(() => setLoadError('No se pudo cargar la configuración de mensajes'));
  }, [companyId]);

  const handleSave = async () => {
    setSaving(true);
    try {
      await defaultBranchAPI.update(companyId, defaultBranchId);
      showToast(
        defaultBranchId
          ? 'Sucursal predeterminada guardada correctamente.'
          : 'Se quitó la preferencia: el cliente elegirá la sucursal.',
        'success'
      );
    } catch {
      showToast('No se pudo guardar la sucursal predeterminada. Intentá de nuevo.', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleChatConfigSave = async () => {
    if (!chatConfig) return;
    setSavingChat(true);
    try {
      const updated = await ownerAPI.updateChatConfig(chatConfig);
      setChatConfig(updated);
      showToast('Configuración de chat guardada.', 'success');
    } catch {
      showToast('No se pudo guardar la configuración de chat. Intentá de nuevo.', 'error');
    } finally {
      setSavingChat(false);
    }
  };

  const toggleChat = (field) => setChatConfig(prev => ({ ...prev, [field]: !prev[field] }));

  if (loadError) return <div className="cs-error-text">{loadError}</div>;

  return (
    <div>
      <SectionTitle>Sucursal predeterminada para mensajes</SectionTitle>
      <p className="cs-description">
        Cuando un cliente hace clic en " Contactar" en el muro público de tu empresa, el chat se
        abre directamente con esta sucursal. Si dejás en blanco, el cliente deberá elegir la sucursal manualmente.
      </p>

      {branches.length === 0 ? (
        <p className="cs-muted">
          Todavía no tenés sucursales registradas. Creá al menos una para poder configurar esta opción.
        </p>
      ) : (
        <>
          <div className="cs-col cs-col--sm">
            <label className="cs-radio-label">
              <input type="radio" name="defaultBranch" value="" checked={defaultBranchId === null} onChange={() => setDefaultBranchId(null)} />
              <span className="cs-radio-text">Sin preferencia (cliente elige)</span>
            </label>
            {branches.map(b => (
              <label key={b.id} className="cs-radio-label">
                <input type="radio" name="defaultBranch" value={b.id} checked={defaultBranchId === b.id} onChange={() => setDefaultBranchId(b.id)} />
                <div>
                  <span className="cs-radio-text">{b.name}</span>
                  {b.address && <span className="cs-unit">{b.address}</span>}
                </div>
              </label>
            ))}
          </div>

          <div className="cs-row cs-row--end">
            <SaveBtn saving={saving} onClick={handleSave} label="Guardar" />
          </div>
        </>
      )}

      {/* ── Configuración de chat ── */}
      {chatConfig && (
        <>
          <hr className="cs-divider" />
          <SectionTitle>Configuración de chat</SectionTitle>

          <div className="cs-col cs-col--sm">
            {[
              { field: 'chatEnabled',            title: 'Chat habilitado',                    sub: 'Si se desactiva, los clientes no podrán iniciar nuevas conversaciones.' },
              { field: 'professionalChatAccess', title: 'Profesionales pueden usar el chat',  sub: 'Los profesionales asignados a una sucursal podrán ver y responder los mensajes de clientes de esa sucursal.' },
              { field: 'anonymousMode',           title: 'Modo anónimo',                       sub: 'El cliente verá "Equipo de [sucursal]" en vez del nombre de quien responde. Podés cambiarlo en cualquier momento.' },
              { field: 'businessHoursOnly',       title: 'Solo en horario de atención',        sub: 'Fuera del horario configurado, el cliente verá un aviso con el horario de atención.' },
            ].map(({ field, title, sub }) => (
              <label key={field} className="cs-checkbox-label">
                <input type="checkbox" checked={chatConfig[field]} onChange={() => toggleChat(field)} />
                <div>
                  <span className="cs-checkbox-text">{title}</span>
                  <p className="cs-checkbox-sub">{sub}</p>
                </div>
              </label>
            ))}

            {chatConfig.businessHoursOnly && (
              <div className="cs-time-row">
                <div>
                  <label className="cs-time-label">Desde</label>
                  <input type="time" value={chatConfig.businessHoursStart || '09:00'} onChange={(e) => setChatConfig(prev => ({ ...prev, businessHoursStart: e.target.value }))} className="cs-input cs-input--sm" />
                </div>
                <div>
                  <label className="cs-time-label">Hasta</label>
                  <input type="time" value={chatConfig.businessHoursEnd || '18:00'} onChange={(e) => setChatConfig(prev => ({ ...prev, businessHoursEnd: e.target.value }))} className="cs-input cs-input--sm" />
                </div>
              </div>
            )}
          </div>

          <div className="cs-row cs-row--end">
            <SaveBtn saving={savingChat} onClick={handleChatConfigSave} label="Guardar chat" />
          </div>
        </>
      )}
    </div>
  );
};

// ── Tab: Cierre temporal ──────────────────────────────────────────────────────

const ClosureTab = ({ companyId }) => {
  const [status, setStatus] = useState(null);
  const [form, setForm] = useState({ isTemporarilyClosed: false, closureMessage: '', reopensAt: '' });
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    closureAPI.get(companyId)
      .then(data => {
        setStatus(data);
        setForm({
          isTemporarilyClosed: data.isTemporarilyClosed,
          closureMessage: data.closureMessage || '',
          reopensAt: data.reopensAt || '',
        });
      })
      .catch(() => showToast('Error cargando estado de cierre', 'error'));
  }, [companyId]);

  const handleSave = async () => {
    setSaving(true);
    try {
      const payload = {
        isTemporarilyClosed: form.isTemporarilyClosed,
        closureMessage: form.closureMessage || null,
        reopensAt: form.reopensAt || null,
      };
      const updated = await closureAPI.update(companyId, payload);
      setStatus(updated);
      showToast(
        form.isTemporarilyClosed
          ? 'Empresa marcada como cerrada. Los clientes verán el mensaje de cierre.'
          : 'Empresa reabierta. Los clientes pueden volver a reservar turnos.',
        'success'
      );
    } catch {
      showToast('Error guardando estado de cierre', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (!status) return <div className="cs-loading-center"><LoadingSpinnerBlock size="sm" minHeight="72px" padding="0.5rem" /></div>;

  return (
    <div className="cs-col">
      {/* Banner de estado actual */}
      {form.isTemporarilyClosed && (
        <div className="cs-closure-error-banner">
          <span className="cs-closure-error-banner__icon"></span>
          <div>
            <div className="cs-error-box__title">Empresa cerrada temporalmente</div>
            <div className="cs-closure-error-banner__text">
              Los clientes no pueden reservar nuevos turnos. Los turnos existentes no se ven afectados.
            </div>
          </div>
        </div>
      )}

      <SectionTitle>Estado de apertura</SectionTitle>

      {/* Toggle principal */}
      <div className="cs-toggle-row">
        <div>
          <div className="cs-toggle-row__title">
            {form.isTemporarilyClosed ? ' Empresa cerrada' : ' Empresa abierta'}
          </div>
          <div className="cs-toggle-row__sub">
            {form.isTemporarilyClosed
              ? 'No se aceptan nuevas reservas'
              : 'Los clientes pueden reservar normalmente'}
          </div>
        </div>
        <Toggle
          value={form.isTemporarilyClosed}
          onChange={v => setForm(p => ({ ...p, isTemporarilyClosed: v }))}
        />
      </div>

      {/* Campos de mensaje y reapertura (visibles cuando está cerrado) */}
      {form.isTemporarilyClosed && (
        <>
          <Field label="Mensaje para los clientes" hint="Se mostrará en el perfil público cuando alguien intente reservar. Máx. 500 caracteres.">
            <textarea
              value={form.closureMessage}
              onChange={e => setForm(p => ({ ...p, closureMessage: e.target.value }))}
              maxLength={500}
              rows={3}
              placeholder="Ej: Estamos de vacaciones del 1 al 15 de enero. ¡Volvemos pronto!"
              className="cs-input cs-textarea"
            />
            <span className="cs-char-count">
              {form.closureMessage.length}/500
            </span>
          </Field>

          <Field
            label="Fecha de reapertura"
            hint="El sistema reabrirá la empresa automáticamente en esta fecha. Dejá en blanco si no sabés la fecha."
          >
            <input
              type="date"
              value={form.reopensAt}
              onChange={e => setForm(p => ({ ...p, reopensAt: e.target.value }))}
              min={new Date().toISOString().split('T')[0]}
              className="cs-input"
            />
          </Field>
        </>
      )}

      <div className="cs-row cs-row--end">
        <SaveBtn saving={saving} onClick={handleSave} label={form.isTemporarilyClosed ? 'Cerrar empresa' : 'Guardar cambios'} />
      </div>
    </div>
  );
};

// ── Tab: Reservas ─────────────────────────────────────────────────────────────

const BookingTab = ({ companyId }) => {
  const [cfg, setCfg]     = useState(null);
  const [saving, setSaving] = useState(false);

  const load = useCallback(async () => {
    try {
      const res = await bookingConfigAPI.get(companyId);
      setCfg(res);
    } catch {
      showToast('Error cargando configuración de reservas', 'error');
    }
  }, [companyId]);

  useEffect(() => { load(); }, [load]);

  const handleSave = async () => {
    setSaving(true);
    try {
      await bookingConfigAPI.update(companyId, cfg);
      showToast('Configuración guardada', 'success');
    } catch {
      showToast('Error guardando configuración', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (!cfg) return <div className="cs-loading-center"><LoadingSpinnerBlock size="sm" minHeight="80px" padding="0.5rem" /></div>;

  return (
    <div className="cs-col">

      <SectionTitle>Ventana de reserva</SectionTitle>

      <Field
        label="Anticipación mínima"
        hint="Mínimo de horas de anticipación que un cliente necesita para reservar. Debajo de este umbral el turno se considera 'última hora'."
      >
        <div className="cs-row">
          <input
            type="number" min={0} max={168} value={cfg.minHoursBeforeBooking}
            onChange={e => setCfg(p => ({ ...p, minHoursBeforeBooking: parseInt(e.target.value) || 0 }))}
            className="cs-input cs-input--md"
          />
          <span className="cs-unit">horas</span>
        </div>
      </Field>

      <Field
        label="Ventana máxima de reserva"
        hint="Cuántos días hacia adelante puede reservar un cliente. Dejá vacío para sin límite."
      >
        <div className="cs-row">
          <input
            type="number" min={1} max={365}
            value={cfg.maxDaysBeforeBooking ?? ''}
            placeholder="Sin límite"
            onChange={e => {
              const v = e.target.value === '' ? null : parseInt(e.target.value);
              setCfg(p => ({ ...p, maxDaysBeforeBooking: v }));
            }}
            className="cs-input cs-input--md"
          />
          <span className="cs-unit">días</span>
        </div>
      </Field>

      <div className="cs-divider" />
      <SectionTitle>Turnos de última hora</SectionTitle>

      <div className="cs-inline-info">
        Un turno es de última hora cuando el cliente reserva con menos de <strong>{cfg.minHoursBeforeBooking}h</strong> de anticipación.
      </div>

      <div className="cs-toggle-pair">
        <div>
          <div className="cs-toggle-row__title">Permitir turnos de última hora</div>
          <div className="cs-toggle-row__sub">Los clientes pueden reservar dentro del umbral mínimo</div>
        </div>
        <Toggle value={cfg.allowEmergencyBooking} onChange={v => setCfg(p => ({ ...p, allowEmergencyBooking: v }))} />
      </div>

      {cfg.allowEmergencyBooking && (
        <>
          <Field label="Sobrecosto por última hora" hint="Monto fijo adicional. 0 = sin cargo extra.">
            <div className="cs-row">
              <span className="cs-unit">$</span>
              <input
                type="number" min={0} step={100} value={cfg.emergencySurcharge}
                onChange={e => setCfg(p => ({ ...p, emergencySurcharge: parseFloat(e.target.value) || 0 }))}
                className="cs-input cs-input--md"
              />
            </div>
          </Field>

          <div className="cs-toggle-pair">
            <div>
              <div className="cs-toggle-row__title">Aprobación automática</div>
              <div className="cs-toggle-row__sub">Si está apagado, tenés que aprobar manualmente cada turno de última hora</div>
            </div>
            <Toggle value={cfg.emergencyAutoApprove} onChange={v => setCfg(p => ({ ...p, emergencyAutoApprove: v }))} />
          </div>
        </>
      )}

      <div className="cs-divider" />
      <SectionTitle>Reservas duplicadas</SectionTitle>
      <div className="cs-toggle-pair">
        <div>
          <div className="cs-toggle-row__title">Permitir reserva duplicada del mismo turno</div>
          <div className="cs-toggle-row__sub">Si está activo, un mismo cliente puede sumarse más de una vez al mismo turno (ej. clase grupal con múltiples cupos por persona).</div>
        </div>
        <Toggle value={!!cfg.allowDuplicateBooking} onChange={v => setCfg(p => ({ ...p, allowDuplicateBooking: v }))} />
      </div>

      <SaveBtn saving={saving} onClick={handleSave} />
    </div>
  );
};

// ── Tab: Cancelaciones ────────────────────────────────────────────────────────

const CancellationsTab = () => {
  const [policy, setPolicy] = useState(null);
  const [saving, setSaving]  = useState(false);

  const load = useCallback(async () => {
    try {
      const res = await strikeAPI.getPolicy();
      setPolicy(res);
    } catch {
      showToast('Error cargando política de cancelaciones', 'error');
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  const handleSave = async () => {
    setSaving(true);
    try {
      await strikeAPI.updatePolicy({
        maxStrikes:            policy.maxStrikes,
        minHoursBeforeCancel:  policy.minHoursBeforeCancel,
        autoPendingApproval:   policy.autoPendingApproval,
        resetStrikesAfterDays:  policy.resetStrikesAfterDays,
        useBusinessDays:       policy.useBusinessDays ?? false,
        timezone:              policy.timezone || 'America/Argentina/Buenos_Aires',
        maxChangesBeforeStrike: policy.maxChangesBeforeStrike ?? null,
        absenceResponseHours:  policy.absenceResponseHours ?? 24,
        membershipCancellationCausesStrike: policy.membershipCancellationCausesStrike === true,
      });
      showToast('Política guardada', 'success');
    } catch {
      showToast('Error guardando política', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (!policy) return <div className="cs-loading-center"><LoadingSpinnerBlock size="sm" minHeight="80px" padding="0.5rem" /></div>;

  return (
    <div className="cs-col">

      <SectionTitle>Política de cancelaciones</SectionTitle>

      <Field
        label="Plazo mínimo para cancelar sin penalización"
        hint="Si el cliente cancela con menos de estas horas, recibe un strike."
      >
        <div className="cs-row">
          <input
            type="number" min={0} max={720}
            value={policy.minHoursBeforeCancel}
            onChange={e => setPolicy(p => ({ ...p, minHoursBeforeCancel: parseInt(e.target.value) || 0 }))}
            className="cs-input cs-input--md"
          />
          <span className="cs-unit">horas</span>
        </div>
      </Field>

      <div className="cs-toggle-pair">
        <div>
          <div className="cs-toggle-row__title">Usar días hábiles de la empresa</div>
          <div className="cs-toggle-row__sub">
            El plazo se mide en días con turnos generados, en lugar de horas corridas.
          </div>
        </div>
        <Toggle
          value={policy.useBusinessDays ?? false}
          onChange={v => setPolicy(p => ({ ...p, useBusinessDays: v }))}
        />
      </div>

      {policy.useBusinessDays && (
        <Field
          label="Zona horaria de la empresa"
          hint="Usada para determinar el inicio y fin de cada día hábil."
        >
          <select
            value={policy.timezone || 'America/Argentina/Buenos_Aires'}
            onChange={e => setPolicy(p => ({ ...p, timezone: e.target.value }))}
            className="cs-input"
          >
            <option value="America/Argentina/Buenos_Aires">Argentina (Buenos Aires)</option>
            <option value="America/Argentina/Cordoba">Argentina (Córdoba)</option>
            <option value="America/Argentina/Mendoza">Argentina (Mendoza)</option>
            <option value="America/Santiago">Chile (Santiago)</option>
            <option value="America/Montevideo">Uruguay (Montevideo)</option>
            <option value="America/Bogota">Colombia (Bogotá)</option>
            <option value="America/Lima">Perú (Lima)</option>
            <option value="America/Sao_Paulo">Brasil (São Paulo)</option>
            <option value="America/Mexico_City">México (Ciudad de México)</option>
          </select>
        </Field>
      )}

      <div className="cs-divider" />
      <SectionTitle>Sistema de penalizaciones</SectionTitle>

      <div className="cs-warning-info">
        Una penalización se asigna cuando un cliente cancela tarde, no se presenta, o supera el límite de cambios. Al llegar al límite,
        las nuevas reservas quedan en "pendiente de aprobación" hasta que el owner las revise.
      </div>

      <Field label="Máximo de penalizaciones permitidas">
        <div className="cs-row">
          <input
            type="number" min={1} max={20}
            value={policy.maxStrikes}
            onChange={e => setPolicy(p => ({ ...p, maxStrikes: parseInt(e.target.value) || 1 }))}
            className="cs-input cs-input--sm"
          />
          <span className="cs-unit">penalizaciones</span>
        </div>
      </Field>

      <div className="cs-toggle-pair">
        <div>
          <div className="cs-toggle-row__title">Auto-bloqueo al llegar al límite</div>
          <div className="cs-toggle-row__sub">
            Las nuevas reservas pasan a "pendiente de aprobación" automáticamente
          </div>
        </div>
        <Toggle
          value={policy.autoPendingApproval}
          onChange={v => setPolicy(p => ({ ...p, autoPendingApproval: v }))}
        />
      </div>

      <div className="cs-toggle-pair">
        <div>
          <div className="cs-toggle-row__title">Cancelación tardía con membresía genera penalización</div>
          <div className="cs-toggle-row__sub">
            Si está activo, cancelar fuera de plazo un turno pagado con créditos suma una penalización. Si está desactivado, solo pierde el crédito.
          </div>
        </div>
        <Toggle
          value={!!policy.membershipCancellationCausesStrike}
          onChange={v => setPolicy(p => ({ ...p, membershipCancellationCausesStrike: v }))}
        />
      </div>

      <Field
        label="Reseteo automático de penalizaciones"
        hint="Cada cuántos días se borran las penalizaciones. Dejá vacío para nunca resetear."
      >
        <div className="cs-row">
          <input
            type="number" min={1} max={365}
            value={policy.resetStrikesAfterDays ?? ''}
            placeholder="Nunca"
            onChange={e => {
              const v = e.target.value === '' ? null : parseInt(e.target.value);
              setPolicy(p => ({ ...p, resetStrikesAfterDays: v }));
            }}
            className="cs-input cs-input--md"
          />
          <span className="cs-unit">días</span>
        </div>
      </Field>

      <div className="cs-divider" />
      <SectionTitle>Modificaciones de turnos</SectionTitle>

      <Field
        label="Límite de cambios de horario por turno"
        hint="Si el cliente supera este límite, recibe un strike. Dejá vacío para no limitar."
      >
        <div className="cs-row">
          <input
            type="number" min={0} max={20}
            value={policy.maxChangesBeforeStrike ?? ''}
            placeholder="Sin límite"
            onChange={e => {
              const v = e.target.value === '' ? null : parseInt(e.target.value);
              setPolicy(p => ({ ...p, maxChangesBeforeStrike: v }));
            }}
            className="cs-input cs-input--md"
          />
          <span className="cs-unit">cambios</span>
        </div>
      </Field>

      <div className="cs-divider" />
      <SectionTitle>Ausencias de profesionales</SectionTitle>
      <Field
        label="Horas para responder a la notificación de ausencia"
        hint="Cuando un profesional registra una ausencia, los clientes con turnos afectados tienen esta cantidad de horas para reprogramar o cancelar. Pasado el plazo, el turno se cancela automáticamente sin penalidad."
      >
        <div className="cs-row">
          <input
            type="number" min={1} max={168}
            value={policy.absenceResponseHours ?? 24}
            onChange={e => setPolicy(p => ({ ...p, absenceResponseHours: parseInt(e.target.value) || 24 }))}
            className="cs-input cs-input--sm"
          />
          <span className="cs-unit">horas</span>
        </div>
      </Field>

      <SaveBtn saving={saving} onClick={handleSave} />
    </div>
  );
};

// ── Tab: Configuración general (preset del wizard) ────────────────────────────

const PROF_OPTIONS = [
  { value: 'NONE',        label: 'Sin profesionales (alquiler de espacios)',  hint: 'Los clientes reservan la sala directamente sin profesional asignado.' },
  { value: 'ZERO_OR_ONE', label: 'Profesional opcional',                      hint: 'Cada turno puede tener o no un profesional (ej. consultorio a veces con médico).' },
  { value: 'ONE',         label: 'Un profesional por turno (estándar)',        hint: 'Cada turno tiene exactamente un profesional asignado.' },
  { value: 'ONE_OR_MORE', label: 'Uno o más profesionales por turno',           hint: 'Cada turno tiene al menos un profesional (puede haber varios).' },
  { value: 'MULTIPLE',    label: 'Múltiples profesionales por turno',          hint: 'Cada turno requiere al menos 2 profesionales (colaboración, equipo).' },
  { value: 'ANY',         label: 'Cualquier cantidad de profesionales',        hint: 'Sin restricción en la cantidad de profesionales por turno.' },
];

const CLIENTS_OPTIONS = [
  { value: 'ONE',      label: 'Un cliente por turno' },
  { value: 'MULTIPLE', label: 'Múltiples clientes por turno (sesión grupal)' },
];

const BRANCH_OPTIONS = [
  { value: 'SINGLE',       label: 'Una sola sucursal' },
  { value: 'MULTIPLE',     label: 'Múltiples sucursales' },
  { value: 'VIRTUAL_ONLY', label: 'Solo atención virtual' },
  { value: 'MIX',          label: 'Presencial y virtual (mixto)' },
];

const ConfigurationTab = ({ companyId }) => {
  const [data, setData] = useState(null);
  const [loadError, setLoadError] = useState(false);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!companyId) return;
    setLoadError(false);
    companyConfigurationAPI.get(companyId)
      .then(setData)
      .catch(() => {
        setLoadError(true);
        showToast('Error cargando configuración', 'error');
      });
  }, [companyId]);

  const handleChange = (field, value) => setData(p => ({ ...p, [field]: value }));

  const handleSave = async () => {
    setSaving(true);
    try {
      const updated = await companyConfigurationAPI.update(companyId, {
        hasEmployees:              data.hasEmployees,
        branchType:                data.branchType,
        hasMultipleRooms:          data.hasMultipleRooms,
        professionalsPerAppointment: data.professionalsPerAppointment,
        clientsPerAppointment:     data.clientsPerAppointment,
      });
      setData(updated);
      showToast('Configuración guardada', 'success');
    } catch {
      showToast('Error guardando configuración', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (loadError) return (
    <div className="cs-empty">
      No se pudo cargar la configuración.{' '}
      <button
        onClick={() => { setLoadError(false); companyConfigurationAPI.get(companyId).then(setData).catch(() => setLoadError(true)); }}
        className="cs-retry-btn"
      >
        Reintentar
      </button>
    </div>
  );

  if (!data) return <div className="cs-loading-center"><LoadingSpinnerBlock size="sm" minHeight="80px" padding="0.5rem" /></div>;

  const selectedProf = PROF_OPTIONS.find(o => o.value === data.professionalsPerAppointment);

  return (
    <div className="cs-col">
      <SectionTitle>Modo de operación</SectionTitle>

      <Field
        label="Profesionales por turno"
        hint="Define cómo funciona el sistema de reservas para tus clientes."
      >
        <div className="cs-radio-options">
          {PROF_OPTIONS.map(opt => (
            <label
              key={opt.value}
              className={`cs-radio-card${data.professionalsPerAppointment === opt.value ? ' cs-radio-card--active' : ''}`}
            >
              <input
                type="radio"
                name="professionalsPerAppointment"
                value={opt.value}
                checked={data.professionalsPerAppointment === opt.value}
                onChange={() => handleChange('professionalsPerAppointment', opt.value)}
                className="cs-radio-card__input"
              />
              <div>
                <div className="cs-radio-card__label">{opt.label}</div>
                <div className="cs-radio-card__hint">{opt.hint}</div>
              </div>
            </label>
          ))}
        </div>
        {selectedProf && (
          <div className="cs-selection-info">
            Configuración actual: <strong>{selectedProf.label}</strong>
            {data.minProfessionalsRequired !== undefined && (
              <span className="cs-selection-info__note">
                (mínimo requerido: {data.minProfessionalsRequired})
              </span>
            )}
          </div>
        )}
      </Field>

      <div className="cs-divider" />
      <SectionTitle>Estructura de la empresa</SectionTitle>

      <Field label="Tipo de sucursal">
        <select
          value={data.branchType || ''}
          onChange={e => handleChange('branchType', e.target.value)}
          className="cs-input"
        >
          {BRANCH_OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
        </select>
      </Field>

      {data.branchType !== 'VIRTUAL_ONLY' && (
        <Field label="¿Tiene múltiples salas por sucursal?">
          <div className="cs-radio-group">
            {[{ v: true, l: 'Sí' }, { v: false, l: 'No' }].map(({ v, l }) => (
              <label key={String(v)} className="cs-radio-inline">
                <input
                  type="radio"
                  name="hasMultipleRooms"
                  checked={data.hasMultipleRooms === v}
                  onChange={() => handleChange('hasMultipleRooms', v)}
                />
                <span className="cs-radio-inline__text">{l}</span>
              </label>
            ))}
          </div>
        </Field>
      )}

      <Field label="Clientes por turno">
        <select
          value={data.clientsPerAppointment || ''}
          onChange={e => handleChange('clientsPerAppointment', e.target.value)}
          className="cs-input"
        >
          {CLIENTS_OPTIONS.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
        </select>
      </Field>

      <Field label="¿La empresa tiene empleados?">
        <div className="cs-radio-group">
          {[{ v: true, l: 'Sí' }, { v: false, l: 'No (soy autónomo)' }].map(({ v, l }) => (
            <label key={String(v)} className="cs-radio-inline">
              <input
                type="radio"
                name="hasEmployees"
                checked={data.hasEmployees === v}
                onChange={() => handleChange('hasEmployees', v)}
              />
              <span className="cs-radio-inline__text">{l}</span>
            </label>
          ))}
        </div>
      </Field>

      {data.ownerIsProfessional !== null && data.ownerIsProfessional !== undefined && (
        <>
          <div className="cs-divider" />
          <SectionTitle>Información de solo lectura</SectionTitle>
          <div className="cs-info-block">
            <strong>Tipo de cuenta:</strong> {data.ownerType === 'INDEPENDENT_ACTOR' ? 'Actor independiente' : 'Empresa'}
            &nbsp;&nbsp;•&nbsp;&nbsp;
            <strong>¿Sos profesional?</strong> {data.ownerIsProfessional ? 'Sí' : 'No'}
            <div className="cs-info-block__note">
              Estos valores no son editables después del registro.
            </div>
          </div>
        </>
      )}

      <SaveBtn saving={saving} onClick={handleSave} />

      <ProfessionalStatsToggle companyId={companyId} />
    </div>
  );
};

const ProfessionalStatsToggle = ({ companyId }) => {
  const [enabled, setEnabled] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!companyId) return;
    professionalStatsToggleAPI.get(companyId)
      .then(res => { setEnabled(res.enabled); setLoading(false); })
      .catch(() => setLoading(false));
  }, [companyId]);

  const toggle = async () => {
    setSaving(true);
    try {
      const res = await professionalStatsToggleAPI.update(companyId, !enabled);
      setEnabled(res.enabled);
      showToast(res.enabled ? 'Estadísticas de profesionales activadas' : 'Estadísticas desactivadas', 'success');
    } catch {
      showToast('Error al cambiar configuración', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (loading) return null;

  return (
    <>
      <hr className="cs-divider" />
      <div className="cs-stats-toggle-row">
        <div>
          <div className="cs-toggle-row__title">
            Estadísticas para profesionales
          </div>
          <div className="cs-toggle-row__sub">
            Permite que los profesionales vean sus propias estadísticas de turnos.
          </div>
        </div>
        <button
          onClick={toggle}
          disabled={saving}
          className={`cs-stats-toggle-btn${enabled ? ' cs-stats-toggle-btn--on' : ' cs-stats-toggle-btn--off'}`}
          style={{ opacity: saving ? 0.6 : 1 }}
        >
          {enabled ? 'Activado' : 'Desactivado'}
        </button>
      </div>
    </>
  );
};

// ── Tab: Horarios de trabajo ───────────────────────────────────────────────────

const WEEKDAY_LABELS = { MONDAY: 'Lun', TUESDAY: 'Mar', WEDNESDAY: 'Mié', THURSDAY: 'Jue', FRIDAY: 'Vie', SATURDAY: 'Sáb', SUNDAY: 'Dom' };
const WEEKDAY_ORDER = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

const EmployeesTab = ({ companyId }) => {
  const [assignments, setAssignments] = useState([]);
  const [scheduleEmployees, setScheduleEmployees] = useState([]);
  const [visibleInPublicSearch, setVisibleInPublicSearch] = useState(true);
  const [loading, setLoading] = useState(true);
  const [toggling, setToggling] = useState(null);
  const [visibilitySaving, setVisibilitySaving] = useState(false);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const [assigs, emps, visRes] = await Promise.all([
        getAssignments(companyId),
        getScheduleOnlyEmployees(companyId),
        visibilityAPI.get(companyId).catch(() => ({ visibleInPublicSearch: true })),
      ]);
      setAssignments(assigs);
      setScheduleEmployees(emps);
      setVisibleInPublicSearch(visRes?.visibleInPublicSearch !== false);
    } catch {
      showToast('Error cargando empleados', 'error');
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  const handleOpenToPublic = async () => {
    setVisibilitySaving(true);
    try {
      await visibilityAPI.update(companyId, true);
      setVisibleInPublicSearch(true);
      showToast('La empresa volverá a aparecer en la búsqueda. Los profesionales podrán recibir reservas.', 'success');
      await loadData();
    } catch {
      showToast('Error al actualizar visibilidad', 'error');
    } finally {
      setVisibilitySaving(false);
    }
  };

  useEffect(() => { loadData(); }, [loadData]);

  const handleToggle = async (profId, current) => {
    setToggling(profId);
    try {
      await toggleScheduleOnly(companyId, profId, !current);
      showToast(!current ? 'Profesional en modo solo horarios (sin reservas)' : 'Profesional restaurado a modo con reservas', 'success');
      await loadData();
    } catch (err) {
      const msg = err.response?.data?.message || err.message || 'Error al cambiar modo';
      showToast(msg, 'error');
    } finally {
      setToggling(null);
    }
  };

  if (loading) return <div className="cs-loading-center"><LoadingSpinnerBlock size="sm" minHeight="80px" padding="0.5rem" /></div>;

  return (
    <div className="cs-col">
      {!visibleInPublicSearch && (
        <div className="cs-visibility-banner">
          <p className="cs-visibility-banner__title">
            Tu empresa no aparece en la búsqueda pública (modo solo horarios de trabajo).
          </p>
          <p className="cs-visibility-banner__text">
            Para que los profesionales puedan recibir reservas de clientes, activá &quot;Mostrar empresa en búsqueda&quot;. La empresa volverá a estar visible para los clientes.
          </p>
          <button
            type="button"
            onClick={handleOpenToPublic}
            disabled={visibilitySaving}
            className="cs-visibility-banner__btn"
          >
            {visibilitySaving ? 'Guardando…' : 'Mostrar empresa en búsqueda'}
          </button>
        </div>
      )}
      <SectionTitle>Horarios de trabajo</SectionTitle>
      <p className="cs-section-desc">
        Marcá un profesional como &quot;Solo horarios (sin reservas)&quot; si solo necesita ver su grilla de trabajo y no recibe reservas de clientes.
      </p>

      {/* Lista de profesionales con toggle */}
      <div className="cs-assignments-list">
        {assignments.map(a => (
          <div key={a.assignmentId} className={`cs-assignment-card ${a.scheduleOnly ? 'cs-assignment-card--schedule-only' : 'cs-assignment-card--normal'}`}>
            <div>
              <div className="cs-assignment-card__name">{a.professionalName}</div>
              <div className="cs-assignment-card__role">
                {a.role} {a.scheduleOnly ? '· Solo horarios (sin reservas)' : '· Con reservas'}
              </div>
            </div>
            <button
              disabled={toggling === a.professionalId}
              onClick={() => handleToggle(a.professionalId, a.scheduleOnly)}
              className={`cs-schedule-toggle-btn ${a.scheduleOnly ? 'cs-schedule-toggle-btn--active' : 'cs-schedule-toggle-btn--warning'}`}
            >
              {a.scheduleOnly ? 'Activar reservas' : 'Solo horarios (sin reservas)'}
            </button>
          </div>
        ))}
        {assignments.length === 0 && (
          <div className="cs-assignments-empty">
            No hay profesionales asignados a esta empresa.
          </div>
        )}
      </div>

      {/* Vista consolidada: grilla empleado × día */}
      {(assignments.length > 0 || scheduleEmployees.length > 0) && (
        <>
          <SectionTitle>Vista consolidada — Quién trabaja cuándo</SectionTitle>
          <div className="cs-employees-table-wrap">
            <table className="cs-employees-table">
              <thead>
                <tr>
                  <th>Empleado</th>
                  {WEEKDAY_ORDER.map(d => (
                    <th key={d} className="cs-employees-table th--center">{WEEKDAY_LABELS[d]}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {assignments.map(a => {
                  const emp = scheduleEmployees.find(e => e.professionalId === a.professionalId);
                  const weekdays = emp?.scheduleSets?.length
                    ? [...new Set(emp.scheduleSets.flatMap(s => s.weekdays || []))]
                    : [];
                  return (
                    <tr key={a.assignmentId}>
                      <td>
                        <span className="cs-employee-name">{a.professionalName}</span>
                        <span className="cs-employee-badge">
                          {a.scheduleOnly ? '(solo horarios)' : '(con reservas)'}
                        </span>
                      </td>
                      {WEEKDAY_ORDER.map(d => (
                        <td key={d} className="cs-employees-table td--center">
                          {weekdays.includes(d) ? (
                            <span className="cs-day-badge">Sí</span>
                          ) : (
                            <span className="cs-day-empty">—</span>
                          )}
                        </td>
                      ))}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </>
      )}

      {/* Grilla de horarios de empleados solo horarios */}
      {scheduleEmployees.length > 0 && (
        <>
          <SectionTitle>Horarios de trabajo por empleado</SectionTitle>
          <div className="cs-schedule-list">
            {scheduleEmployees.map(emp => (
              <div key={emp.professionalId} className="cs-schedule-card">
                <div className="cs-schedule-card__name">{emp.professionalName}</div>
                {emp.scheduleSets.length === 0 ? (
                  <div className="cs-schedule-card__empty">Sin horarios asignados todavía.</div>
                ) : (
                  emp.scheduleSets.map(s => (
                    <div key={s.id} className="cs-schedule-set">
                      <div className="cs-schedule-set__title">
                        {s.name}
                        {s.validFrom && <span className="cs-schedule-set__date-note"> (desde {s.validFrom})</span>}
                        {s.validUntil && <span className="cs-schedule-set__date-note"> hasta {s.validUntil}</span>}
                      </div>
                      <div className="cs-schedule-set__days">
                        {s.weekdays.map(d => (
                          <span key={d} className="cs-schedule-set__day-tag">
                            {WEEKDAY_LABELS[d] || d}
                          </span>
                        ))}
                      </div>
                    </div>
                  ))
                )}
              </div>
            ))}
          </div>
        </>
      )}
    </div>
  );
};

// ── Tab: Calificaciones (panel del owner) ─────────────────────────────────────

const RatingsTab = ({ companyId }) => {
  const [ratings, setRatings] = useState([]);
  const [loading, setLoading] = useState(true);
  const [filterProf, setFilterProf] = useState('');

  useEffect(() => {
    if (!companyId) return;
    setLoading(true);
    getCompanyRatings(companyId)
      .then(setRatings)
      .catch(() => showToast('Error cargando calificaciones', 'error'))
      .finally(() => setLoading(false));
  }, [companyId]);

  if (loading) return <div className="cs-loading-center"><LoadingSpinnerBlock size="sm" minHeight="80px" padding="0.5rem" /></div>;

  const professionals = [...new Set(ratings.map(r => r.professionalName).filter(Boolean))];
  const filtered = filterProf ? ratings.filter(r => r.professionalName === filterProf) : ratings;

  const avgAll = filtered.length > 0
    ? (filtered.reduce((sum, r) => {
        let count = 0, total = 0;
        if (r.professionalRating) { total += r.professionalRating; count++; }
        if (r.branchRating) { total += r.branchRating; count++; }
        if (r.serviceRating) { total += r.serviceRating; count++; }
        return sum + (count > 0 ? total / count : 0);
      }, 0) / filtered.length).toFixed(1)
    : null;

  return (
    <div className="cs-col">
      <SectionTitle>Calificaciones de tu empresa</SectionTitle>

      {/* Resumen */}
      <div className="cs-stats-row">
        <div className="cs-stat-card">
          <div className="cs-stat-card__value">{avgAll ?? '–'}</div>
          <div className="cs-toggle-row__sub">Promedio general</div>
        </div>
        <div className="cs-stat-card">
          <div className="cs-stat-card__value">{ratings.length}</div>
          <div className="cs-toggle-row__sub">Total calificaciones</div>
        </div>
      </div>

      {/* Filtro por profesional */}
      {professionals.length > 1 && (
        <div>
          <label className="cs-filter-label">
            Filtrar por profesional
          </label>
          <select
            value={filterProf}
            onChange={e => setFilterProf(e.target.value)}
            className="cs-filter-select"
          >
            <option value="">Todos</option>
            {professionals.map(p => <option key={p} value={p}>{p}</option>)}
          </select>
        </div>
      )}

      {/* Lista de ratings */}
      {filtered.length === 0 ? (
        <div className="cs-empty">
          Todavía no hay calificaciones para mostrar.
        </div>
      ) : (
        <div className="cs-col cs-col--sm">
          {filtered.map(r => (
            <div key={r.id} className="cs-rating-card">
              <div className="cs-rating-card__header">
                <div className="cs-rating-card__stars">
                  {r.professionalRating != null && <span> {r.professionalRating}</span>}
                  {r.branchRating != null && <span> {r.branchRating}</span>}
                  {r.serviceRating != null && <span> {r.serviceRating}</span>}
                </div>
                <span className="cs-rating-card__date">
                  {r.createdAt ? new Date(r.createdAt).toLocaleDateString('es-AR', { day: 'numeric', month: 'short', year: 'numeric' }) : ''}
                </span>
              </div>
              <div className="cs-rating-card__meta">
                {r.professionalName && <span>Profesional: <strong>{r.professionalName}</strong></span>}
                {r.branchName && <span>Sucursal: {r.branchName}</span>}
                {r.serviceName && <span>Servicio: {r.serviceName}</span>}
                {r.clientName && <span>Cliente: {r.clientName}</span>}
              </div>
              {r.comment && (
                <p className="cs-rating-card__comment">
                  &quot;{r.comment}&quot;
                </p>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

// ── Tab: Confirmación manual (EJE 10 — V1.0 Laura — 2026-05-22) ──────────────
// Permite a Laura (owner) activar modo "reservas con confirmación manual" + configurar
// los 6 campos asociados. Toggle ON revela campos extras; toggle OFF los oculta sin perder
// data (PATCH semántico backend: campos null se ignoran).
//
// UX deliberada — psicología Laura (owner):
// - Configura UNA VEZ y se olvida. Sección expansible single-page, no wizard.
// - Default values en cada campo (placeholder "Andy", expiry 48h, account checked).
// - coordinatorWhatsapp es input-only (SECURITY R1: backend NO devuelve el número
//   guardado, ni siquiera al owner que lo cargó. Trade-off V1.0 documentado.)
// - Save copy: "Guardar configuración" (compromiso) > "Guardar" (genérico).
// - Validación inline E.164 antes de submit — evita ida-y-vuelta al backend para errores
//   de formato que se detectan client-side.

const ManualConfirmTab = ({ companyId }) => {
  // Estado: lo que vino del GET (sin coordinatorWhatsapp por SECURITY R1).
  const [cfg, setCfg] = useState(null);
  // Estado local SOLO para coordinatorWhatsapp — input-only, nunca prefilled del GET.
  // Si el owner deja vacío + submit: backend interpreta blank → conserva el actual
  // (PATCH semántico: applyManualConfirmConfig ignora campos null/undefined). Si quiere
  // REMOVER el WA, escribe en blanco; backend hace null. Si quiere CAMBIAR, escribe nuevo.
  const [coordinatorWhatsappInput, setCoordinatorWhatsappInput] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [saving, setSaving] = useState(false);
  // Error de validación inline para coordinatorWhatsapp (E.164).
  const [whatsappError, setWhatsappError] = useState(null);

  // Q-Coordinator-Verify 2026-05-29: candidatos OWNER+SUPERVISOR + selección + modal.
  const [candidates, setCandidates] = useState([]);
  const [candidatesLoading, setCandidatesLoading] = useState(false);
  // selectedUserId controlado: si cfg.coordinatorUserId existe, se preselecciona; sino null.
  const [selectedUserId, setSelectedUserId] = useState(null);
  // Modal abierto/cerrado.
  const [verifyModalOpen, setVerifyModalOpen] = useState(false);

  const load = useCallback(async () => {
    setError(null);
    setLoading(true);
    try {
      const res = await manualConfirmAPI.get(companyId);
      setCfg(res);
      // Q-Coordinator-Verify 2026-05-29: si backend ya conoce el coordinador atado,
      // preseleccionamos su userId en el dropdown.
      setSelectedUserId(res?.coordinatorUserId ?? null);
    } catch (err) {
      setError(err?.message || 'No pudimos cargar la configuración');
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  // Q-Coordinator-Verify 2026-05-29: fetch candidatos (OWNER + SUPERVISORS) para dropdown.
  // Cache-friendly: independiente del cfg → se carga 1 vez al mount.
  const loadCandidates = useCallback(async () => {
    setCandidatesLoading(true);
    try {
      const list = await coordinatorVerifyAPI.getCandidates(companyId);
      setCandidates(Array.isArray(list) ? list : []);
    } catch (err) {
      // Fail-soft: si falla, el dropdown queda vacío + el owner puede igual escribir libre.
      // Loggeamos pero no bloqueamos la pantalla por esto.
      console.warn('[CoordinatorVerify] No pudimos cargar candidatos:', err);
    } finally {
      setCandidatesLoading(false);
    }
  }, [companyId]);

  useEffect(() => {
    if (companyId) {
      load();
      loadCandidates();
    }
  }, [companyId, load, loadCandidates]);

  // Q-Coordinator-Verify 2026-05-29: handler del dropdown — autopopula nombre + WA del User.
  const handleCandidateChange = (userIdStr) => {
    const userId = userIdStr === '' ? null : Number(userIdStr);
    setSelectedUserId(userId);
    if (userId == null) return;
    const candidate = candidates.find((c) => c.userId === userId);
    if (candidate) {
      // Autopopula coordinatorName en el cfg local (PATCH al save).
      setCfg((p) => ({ ...p, coordinatorName: candidate.fullName || '' }));
      // Autopopula coordinatorWhatsapp en el input — solo si está vacío para no pisar lo que
      // el owner haya escrito a propósito antes de cambiar de candidato.
      if (candidate.phone && coordinatorWhatsappInput.trim() === '') {
        setCoordinatorWhatsappInput(candidate.phone);
        validateWhatsapp(candidate.phone);
      }
    }
  };

  // Q-Coordinator-Verify 2026-05-29: callback del modal cuando verify exitoso.
  // Refetch del cfg para que la UI muestre verified=true + hasCoordinatorWhatsapp=true.
  const handleVerified = (response) => {
    // El backend ya persistió todo — refetch para sincronizar UI.
    load();
    // Limpiar input para que el badge muestre el último valor verificado y el owner
    // no se confunda con el field aún editable.
    setCoordinatorWhatsappInput('');
  };

  // Validación E.164: + seguido de 7-15 dígitos. Backend valida con la misma regex
  // en Company @PrePersist; replicamos client-side para feedback inmediato.
  const validateWhatsapp = (val) => {
    if (!val || val.trim() === '') {
      setWhatsappError(null); // blank OK → backend lo interpreta como "no cambiar"
      return true;
    }
    if (!/^\+[0-9]{7,15}$/.test(val.trim())) {
      setWhatsappError('Formato inválido. Usá código de país: +5491112345678');
      return false;
    }
    setWhatsappError(null);
    return true;
  };

  const handleWhatsappChange = (val) => {
    setCoordinatorWhatsappInput(val);
    validateWhatsapp(val);
  };

  const handleSave = async () => {
    // Re-valida WhatsApp antes del submit (defense in depth).
    if (coordinatorWhatsappInput && !validateWhatsapp(coordinatorWhatsappInput)) {
      showToast('Revisá el formato del WhatsApp del coordinador/a antes de guardar', 'error');
      return;
    }

    // FIX-INT3 (E-05 2026-05-22): si el owner está DESACTIVANDO la confirmación manual
    // (toggle de true → false), advertir si hay reservas PENDING manuales sin resolver.
    // Sin este warning, el toggle deja "huérfanas" reservas en limbo: PENDING+manualPendingConfirm=true
    // pero la empresa ya no usa el modo manual → ni el scheduler ni el owner las procesan.
    // Solo se hace el check si el toggle pasó de true (guardado) → false (state actual).
    // El previousValue se infiere del cfg (que reflejaba el GET inicial / último save).
    // Edge case: si Andy está corriendo el endpoint /pending-manual y entra una reserva nueva
    // entre el check y el save, ese turno también queda huérfano — V1.0 acepta el race.
    const wasActive = cfg._previouslySavedActive === true || (cfg.manualConfirmationRequired === false && cfg._initialActive === true);
    // Approach defensivo más simple: ALWAYS chequeamos si el cfg actual va a desactivar.
    // El "estaba activo" se determina haciendo el fetch del count: si hay turnos pendientes,
    // entonces la empresa ESTÁ usando el modo manual (independiente del checkbox actual).
    if (cfg.manualConfirmationRequired === false) {
      try {
        const pendingList = await ownerAPI.getManualPendingAppointments();
        const count = Array.isArray(pendingList) ? pendingList.length : 0;
        if (count > 0) {
          // R-46: criollo + plural correcto + acción explícita "continuar/cancelar". Sin botón
          // "cancelar todas" en V1.0 (out of scope FIX-INT3 simplificado) — el owner puede
          // cancelarlas individualmente en la agenda. Mensaje aclarara que quedarán en limbo.
          const msg = count === 1
            ? 'Tenés 1 reserva pendiente manual sin resolver. Si desactivás ahora, esa reserva queda en limbo (PENDING sin scheduler). ¿Continuás?\n\nRecomendado: cancelala o confirmala primero desde la agenda.'
            : `Tenés ${count} reservas pendientes manuales sin resolver. Si desactivás ahora, esas reservas quedan en limbo (PENDING sin scheduler). ¿Continuás?\n\nRecomendado: cancelalas o confirmalas primero desde la agenda.`;
          const ok = window.confirm(msg);
          if (!ok) {
            return; // owner aborta el save — el toggle queda en false en UI pero no se persiste
          }
        }
      } catch (warnErr) {
        // Fail-soft: si el endpoint /pending-manual falla, NO bloqueamos el save (el owner
        // puede legítimamente querer desactivar mientras hay degradación de red). Loggeamos
        // pero seguimos con el save. Trade-off documentado: en V1.0 prefiero no bloquear
        // el flow del owner frente a errores transient.
        console.warn('[FIX-INT3] No pudimos chequear pendientes manuales pre-toggle:', warnErr);
      }
    }

    setSaving(true);
    try {
      // Body: enviar TODOS los campos del estado + coordinatorWhatsapp solo si
      // el owner escribió algo (sino undefined → backend lo ignora, no toca lo guardado).
      // CM2 (CEO 2026-05-23 voto B): si el owner activó checkbox "Sin expiración"
      // (cfg.pendingManualExpiryHours === null), enviamos disablePendingManualExpiry=true.
      // Sino mandamos el valor numérico. Distinción explícita vs PATCH semantics: backend
      // distingue tri-state via el flag separado.
      const isExpiryDisabled = cfg.pendingManualExpiryHours === null;
      const body = {
        manualConfirmationRequired: cfg.manualConfirmationRequired,
        // CEO 2026-05-29: requiresClientAccount eliminado del request. Backend mantiene
        // Company.requiresClientAccount=true defensive; el campo ya no se expone en el UI.
        postBookingMessage: cfg.postBookingMessage || '',
        bookingWelcomeMessage: cfg.bookingWelcomeMessage || '',
        coordinatorName: cfg.coordinatorName || '',
        // CM2: si disabled, NO mandamos el numero (mandamos el flag aparte). Si enabled, mandamos el numero.
        ...(isExpiryDisabled
          ? { disablePendingManualExpiry: true }
          : { pendingManualExpiryHours: cfg.pendingManualExpiryHours, disablePendingManualExpiry: false }),
        // Solo incluir coordinatorWhatsapp si el owner escribió algo en el input.
        // Backend trim+blank → null. Sin esta clave → backend NO toca el valor guardado.
        ...(coordinatorWhatsappInput.trim() !== '' && { coordinatorWhatsapp: coordinatorWhatsappInput.trim() }),
      };
      const updated = await manualConfirmAPI.update(companyId, body);
      setCfg(updated);
      setCoordinatorWhatsappInput(''); // limpia el input — el nuevo número NO vuelve por SECURITY R1
      showToast('Configuración guardada', 'success');
    } catch (err) {
      // Backend devuelve 400 con mensaje "coordinator_whatsapp debe ser formato E.164"
      // si la regex falla server-side (validación duplicada por defense-in-depth).
      showToast(err?.message || 'No pudimos guardar la configuración. Intentá de nuevo.', 'error');
    } finally {
      setSaving(false);
    }
  };

  // Loading state — patrón consistente con BookingTab / ClosureTab.
  if (loading) {
    return (
      <div className="cs-loading-center">
        <LoadingSpinnerBlock size="sm" minHeight="120px" padding="0.5rem" />
      </div>
    );
  }

  // Error state con retry — patrón ErrorMessage del design system.
  if (error) {
    return <ErrorMessage message={error} onRetry={load} />;
  }

  // Empty state implícito: cfg con defaults del backend (todos los campos en defaults).
  // No hace falta empty state visual separado — el form vacío + toggle OFF ES el estado inicial.

  return (
    <div className="cs-col">
      <SectionTitle>Reservas con confirmación manual</SectionTitle>

      <p className="cs-section-desc">
        Activá esta opción para que las reservas queden en espera hasta que vos o tu coordinador/a
        las confirme. Ideal para servicios donde necesitás coordinar pagos o detalles por WhatsApp
        antes de confirmar el turno.
      </p>

      {/* Toggle principal.
          Q-Coordinator-Verify 2026-05-29: bloqueado si el WA del coordinador NO está verificado.
          Razón: sin verify, el modo manual mandaría notificaciones a un número no confirmado.
          El owner DESACTIVAR siempre permitido (no requiere verify para apagar). */}
      <div className="cs-toggle-pair">
        <div>
          <div className="cs-toggle-row__title">Activar confirmación manual</div>
          <div className="cs-toggle-row__sub">
            {cfg.manualConfirmationRequired
              ? 'Cada nueva reserva queda pendiente hasta que la confirmes manualmente.'
              : (cfg.coordinatorWhatsappVerified
                  ? 'Las reservas se confirman automáticamente (modo estándar).'
                  : 'Verificá primero el WhatsApp del coordinador/a para poder activar este modo.')}
          </div>
        </div>
        <div
          // Usamos div+title para tooltip nativo en lugar de cambiar la API del Toggle.
          title={
            !cfg.coordinatorWhatsappVerified && !cfg.manualConfirmationRequired
              ? 'Verificá primero el WhatsApp del coordinador/a'
              : undefined
          }
          style={{
            opacity: !cfg.coordinatorWhatsappVerified && !cfg.manualConfirmationRequired ? 0.5 : 1,
            cursor: !cfg.coordinatorWhatsappVerified && !cfg.manualConfirmationRequired ? 'not-allowed' : 'default',
          }}
        >
          <Toggle
            value={cfg.manualConfirmationRequired}
            onChange={(v) => {
              // Si está intentando activar y no verificó → no permitir + toast claro.
              if (v && !cfg.coordinatorWhatsappVerified) {
                showToast('Verificá primero el WhatsApp del coordinador/a antes de activar.', 'error');
                return;
              }
              setCfg((p) => ({ ...p, manualConfirmationRequired: v }));
            }}
          />
        </div>
      </div>

      {/* Campos extras visibles cuando:
          - El toggle está ON (modo activo, owner puede editar todo), O
          - El toggle está OFF pero el WA NO está verificado todavía (el owner necesita
            ver el dropdown + botón Verify ANTES de poder activar — sin esto hay un
            deadlock UX: para activar precisa verify, para verificar precisa ver el botón).
          Q-Coordinator-Verify 2026-05-29 — gap detectado en R-phase y corregido en C.
          Si el owner desactiva el toggle y ya verified=true, los campos se OCULTAN para
          mantener la pantalla limpia (la config queda guardada, se ve al reactivar). */}
      {(cfg.manualConfirmationRequired || !cfg.coordinatorWhatsappVerified) && (
        <>
          <div className="cs-divider" />
          <SectionTitle>Datos del coordinador/a</SectionTitle>

          {/* Q-Coordinator-Verify 2026-05-29: dropdown OWNER+SUPERVISOR.
              Sin esto, el coordinator era texto libre y cualquiera podía poner cualquier
              nombre + número. Ahora elegís de la lista de gente real de tu empresa. */}
          <Field
            label="Elegí al coordinador/a"
            hint={
              candidatesLoading
                ? 'Cargando candidatos…'
                : candidates.length === 0
                  ? 'No hay candidatos disponibles. Sumá un SUPERVISOR desde "Mi equipo" para tener opciones.'
                  : 'Elegí entre vos (owner) y tus supervisores. El nombre y WhatsApp se autocompletan.'
            }
          >
            <select
              value={selectedUserId ?? ''}
              onChange={(e) => handleCandidateChange(e.target.value)}
              disabled={candidatesLoading}
              className="cs-input"
              aria-label="Selector de coordinador"
            >
              <option value="">— Elegí una persona —</option>
              {candidates.map((c) => (
                <option key={c.userId} value={c.userId}>
                  {c.fullName} ({c.role === 'OWNER' ? 'Dueño/a' : 'Supervisor/a'})
                </option>
              ))}
            </select>
          </Field>

          <Field
            label="Nombre del coordinador/a (override opcional)"
            hint="Por default usamos el nombre del usuario elegido. Cambialo solo si querés mostrar otro (ej: apodo)."
          >
            <input
              type="text"
              maxLength={100}
              placeholder="Ej: Andy"
              value={cfg.coordinatorName || ''}
              onChange={(e) => setCfg((p) => ({ ...p, coordinatorName: e.target.value }))}
              className="cs-input"
            />
          </Field>

          <Field
            label="WhatsApp del coordinador/a"
            hint={
              cfg.hasCoordinatorWhatsapp
                ? 'Tu número está guardado. Escribí uno nuevo para reemplazarlo, o dejá vacío para conservar el actual.'
                : 'Con código de país. Solo se usa internamente; no se muestra a clientes.'
            }
          >
            {/* FIX-UX3 (F3 LAURA-HIGH-01 2026-05-22): badge "✓ WhatsApp configurado" — trust signal
                contra el efecto "Laura cree que perdió su número" que produce SECURITY R1 (backend
                NO devuelve el número). El badge solo se renderiza si hasCoordinatorWhatsapp=true. */}
            {cfg.hasCoordinatorWhatsapp && (
              <div
                className="cs-wa-badge"
                role="status"
                aria-label="WhatsApp del coordinador configurado correctamente"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: '0.375rem',
                  padding: '0.25rem 0.5rem',
                  marginBottom: '0.5rem',
                  background: 'var(--color-success-bg, #f0fdf4)',
                  color: 'var(--color-success, #15803d)',
                  borderRadius: 'var(--radius-sm)',
                  fontSize: 'var(--text-xs)',
                  fontWeight: 'var(--font-medium)',
                }}
              >
                <span aria-hidden="true">✓</span>
                <span>WhatsApp configurado</span>
              </div>
            )}
            <input
              type="tel"
              maxLength={20}
              placeholder={cfg.hasCoordinatorWhatsapp ? 'Escribí uno nuevo para reemplazar' : '+5491112345678'}
              value={coordinatorWhatsappInput}
              onChange={(e) => handleWhatsappChange(e.target.value)}
              className="cs-input"
              aria-invalid={whatsappError ? 'true' : 'false'}
              aria-describedby={whatsappError ? 'wa-error' : undefined}
            />
            {whatsappError && (
              <span id="wa-error" className="cs-field__hint" style={{ color: 'var(--color-error)' }}>
                {whatsappError}
              </span>
            )}

            {/* Q-Coordinator-Verify 2026-05-29: badge verify + botón Verificar.
                - Badge "✓ Verificado" si cfg.coordinatorWhatsappVerified=true (estado server).
                - Badge amarillo "Pendiente de verificar" si tiene número pero no verified.
                - Botón abre modal que manda OTP a Meta y persiste verify=true al confirmar. */}
            <div style={{ marginTop: '0.75rem', display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
              {cfg.coordinatorWhatsappVerified ? (
                <div
                  role="status"
                  aria-label="WhatsApp verificado"
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '0.375rem',
                    padding: '0.25rem 0.5rem',
                    background: 'var(--color-success-bg, #f0fdf4)',
                    color: 'var(--color-success, #15803d)',
                    borderRadius: 'var(--radius-sm)',
                    fontSize: 'var(--text-xs)',
                    fontWeight: 'var(--font-medium)',
                    alignSelf: 'flex-start',
                  }}
                >
                  <span aria-hidden="true">✓</span>
                  <span>WhatsApp verificado por código</span>
                </div>
              ) : (cfg.hasCoordinatorWhatsapp || coordinatorWhatsappInput.trim() !== '') && (
                <div
                  role="status"
                  aria-label="WhatsApp pendiente de verificar"
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '0.375rem',
                    padding: '0.25rem 0.5rem',
                    background: 'var(--color-warning-bg, #fefce8)',
                    color: 'var(--color-warning, #b45309)',
                    borderRadius: 'var(--radius-sm)',
                    fontSize: 'var(--text-xs)',
                    fontWeight: 'var(--font-medium)',
                    alignSelf: 'flex-start',
                  }}
                >
                  <span aria-hidden="true">⚠</span>
                  <span>Pendiente de verificar</span>
                </div>
              )}

              <button
                type="button"
                className="cs-input"
                onClick={() => {
                  // Pre-checks antes de abrir el modal — feedback inmediato si falta data.
                  if (!selectedUserId) {
                    showToast('Elegí primero un coordinador del dropdown', 'error');
                    return;
                  }
                  // Si tiene input WA, validar formato antes de mandar al backend.
                  if (coordinatorWhatsappInput && !validateWhatsapp(coordinatorWhatsappInput)) {
                    showToast('Revisá el formato del WhatsApp antes de verificar', 'error');
                    return;
                  }
                  setVerifyModalOpen(true);
                }}
                disabled={!selectedUserId}
                style={{
                  alignSelf: 'flex-start',
                  cursor: !selectedUserId ? 'not-allowed' : 'pointer',
                  background: 'var(--color-primary)',
                  color: 'var(--color-on-primary, white)',
                  border: 'none',
                  padding: '0.5rem 1rem',
                  borderRadius: 'var(--radius-sm)',
                  fontWeight: 'var(--font-medium)',
                  opacity: !selectedUserId ? 0.5 : 1,
                }}
              >
                {cfg.coordinatorWhatsappVerified ? 'Re-verificar WhatsApp' : 'Verificar WhatsApp'}
              </button>
            </div>
          </Field>
        </>
      )}

      {/* Bloques avanzados (mensajes al cliente + horas expiración) — solo visibles
          cuando el toggle está ON. Si está OFF, esta sección queda oculta hasta que
          el owner active el modo (después de verificar, claro). */}
      {cfg.manualConfirmationRequired && (
        <>
          <div className="cs-divider" />
          <SectionTitle>Mensajes al cliente</SectionTitle>

          <Field
            label="Mensaje post-reserva"
            hint="Aparece después de que el cliente reserva. Explicá los próximos pasos (ej: cuándo lo van a contactar)."
          >
            <textarea
              maxLength={2000}
              rows={4}
              placeholder="Ej: ¡Gracias por reservar! En las próximas 24 horas hábiles, Andy se va a contactar por WhatsApp para confirmar tu turno y coordinar el pago."
              value={cfg.postBookingMessage || ''}
              onChange={(e) => setCfg((p) => ({ ...p, postBookingMessage: e.target.value }))}
              className="cs-input cs-textarea"
            />
            <span className="cs-char-count">{(cfg.postBookingMessage || '').length}/2000</span>
          </Field>

          <Field
            label="Mensaje de bienvenida"
            hint="Aparece al inicio del flujo de reserva. Si lo dejás vacío, se usa la descripción pública de la empresa."
          >
            <textarea
              maxLength={1000}
              rows={3}
              placeholder="Ej: Hola, somos el equipo de Laura García. Acá podés reservar tu primera consulta."
              value={cfg.bookingWelcomeMessage || ''}
              onChange={(e) => setCfg((p) => ({ ...p, bookingWelcomeMessage: e.target.value }))}
              className="cs-input cs-textarea"
            />
            <span className="cs-char-count">{(cfg.bookingWelcomeMessage || '').length}/1000</span>
          </Field>

          <div className="cs-divider" />
          <SectionTitle>Configuración avanzada</SectionTitle>

          {/* CM2 (CEO 2026-05-23 voto B): input + checkbox "Sin expiración".
              Cuando el checkbox está ON, el input se deshabilita en gris y se envía null al
              backend → el scheduler skipea esta empresa. Use case: Laura activa modo manual
              con reservas mid-flight y no quiere que el timeout las cancele. El owner asume
              la responsabilidad de cancelar manualmente las que no atiende.
              UX-LOCK: hint warning criollo voseo cuando checkbox ON — Andy no quiere
              olvidarse de cancelar manualmente. */}
          <Field
            label="Horas para expiración automática"
            hint="Si nadie confirma la reserva en este tiempo, se cancela y se libera el horario. Default 48 horas."
          >
            <div className="cs-row">
              <input
                type="number"
                min={1}
                max={720}
                disabled={cfg.pendingManualExpiryHours === null}
                value={cfg.pendingManualExpiryHours ?? 48}
                onChange={(e) =>
                  setCfg((p) => ({ ...p, pendingManualExpiryHours: parseInt(e.target.value, 10) || 48 }))
                }
                className="cs-input cs-input--md"
                aria-describedby={cfg.pendingManualExpiryHours === null ? 'expiry-disabled-hint' : undefined}
                style={cfg.pendingManualExpiryHours === null ? {
                  background: 'var(--color-bg-muted, #f3f4f6)',
                  color: 'var(--color-text-muted, #9ca3af)',
                  cursor: 'not-allowed',
                } : undefined}
              />
              <span className="cs-unit" style={cfg.pendingManualExpiryHours === null ? {
                color: 'var(--color-text-muted, #9ca3af)',
              } : undefined}>horas</span>
            </div>
            <label
              style={{
                display: 'flex',
                alignItems: 'flex-start',
                gap: '0.5rem',
                marginTop: '0.75rem',
                fontSize: 'var(--text-sm)',
                cursor: 'pointer',
              }}
            >
              <input
                type="checkbox"
                checked={cfg.pendingManualExpiryHours === null}
                onChange={(e) => {
                  // Toggle ON → null (sin expiración). Toggle OFF → restaurar 48 (default).
                  // R-46: usamos null literal, no 0 ni "" — el backend distingue null = explicit opt-out.
                  setCfg((p) => ({
                    ...p,
                    pendingManualExpiryHours: e.target.checked ? null : 48,
                  }));
                }}
                style={{ marginTop: '0.2rem', cursor: 'pointer' }}
                aria-label="Sin expiración automática"
              />
              <span>
                Sin expiración automática (mantener pendientes hasta que vos las gestiones)
              </span>
            </label>
            {cfg.pendingManualExpiryHours === null && (
              <span
                id="expiry-disabled-hint"
                role="alert"
                style={{
                  display: 'block',
                  marginTop: '0.5rem',
                  fontSize: 'var(--text-xs)',
                  color: 'var(--color-warning, #b45309)',
                  background: 'var(--color-warning-bg, #fef3c7)',
                  padding: '0.5rem 0.75rem',
                  borderRadius: 'var(--radius-sm)',
                  lineHeight: '1.4',
                }}
              >
                Acordate de cancelar manualmente las que no vayas a atender — sino quedan ocupando slots.
              </span>
            )}
          </Field>
          {/* CEO 2026-05-29: toggle "Requerir cuenta de cliente" eliminado.
              Decisión: "siempre requerirán cuenta". El modo invitado (cuenta ghost V1.1)
              quedó descartado y no debe exponerse al owner como opción configurable.
              Backend Company.requiresClientAccount queda como campo legacy con default=true
              defensive (Builder.Default), pero ya no se lee ni se setea desde este UI. */}
        </>
      )}

      <SaveBtn saving={saving} onClick={handleSave} label="Guardar configuración" />

      {/* Q-Coordinator-Verify 2026-05-29: modal de verificación WA OTP.
          Solo se renderiza si el owner clickó "Verificar WhatsApp" → estado verifyModalOpen.
          El modal maneja su propio loading/error; nosotros le pasamos las claves de contexto
          (companyId, selectedUserId, phoneOverride si el owner escribió uno nuevo).
          onVerified refetcha el cfg → la UI muestra badge "✓ Verificado" + permite activar toggle. */}
      <CoordinatorWhatsappVerifyModal
        isOpen={verifyModalOpen}
        onClose={() => setVerifyModalOpen(false)}
        onVerified={handleVerified}
        companyId={companyId}
        selectedUserId={selectedUserId}
        phoneOverride={coordinatorWhatsappInput.trim() || null}
        candidateName={
          candidates.find((c) => c.userId === selectedUserId)?.fullName || ''
        }
      />
    </div>
  );
};

// ── Página principal ──────────────────────────────────────────────────────────

// ── Dynamic Slots Tab ─────────────────────────────────────────────────────
const DynamicSlotsTab = ({ companyId }) => {
  const [assignments, setAssignments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [configs, setConfigs] = useState({});
  const [preview, setPreview] = useState(null);
  const [bufferInput, setBufferInput] = useState({});
  const [saving, setSaving] = useState({});

  useEffect(() => {
    getAssignments(companyId)
      .then(data => setAssignments(data.filter(a => !a.scheduleOnly)))
      .catch(() => showToast('Error cargando profesionales', 'error'))
      .finally(() => setLoading(false));
  }, [companyId]);

  const loadConfig = async (profId) => {
    try {
      const cfg = await dynamicSlotsAPI.getConfig(profId);
      setConfigs(prev => ({ ...prev, [profId]: cfg }));
      setBufferInput(prev => ({
        ...prev,
        [profId]: cfg.bufferMinutesBetweenAppointments || 0,
      }));
    } catch { /* */ }
  };

  const assignmentIds = assignments.map(a => a.professionalId).join(',');
  useEffect(() => {
    assignments.forEach(a => loadConfig(a.professionalId));
  }, [assignmentIds]);

  const handlePreview = async (profId) => {
    try {
      const prev = await dynamicSlotsAPI.previewEnable(profId);
      setPreview({ profId, ...prev });
    } catch (e) {
      showToast(e.message || 'Error obteniendo preview', 'error');
    }
  };

  const handleEnable = async (profId) => {
    setSaving(s => ({ ...s, [profId]: true }));
    try {
      const cfg = await dynamicSlotsAPI.enable(profId, bufferInput[profId] || 0);
      setConfigs(prev => ({ ...prev, [profId]: cfg }));
      setPreview(null);
      showToast('Slots dinámicos activados', 'success');
    } catch (e) {
      showToast(e.message || 'Error activando', 'error');
    } finally {
      setSaving(s => ({ ...s, [profId]: false }));
    }
  };

  const handleDisable = async (profId) => {
    setSaving(s => ({ ...s, [profId]: true }));
    try {
      const cfg = await dynamicSlotsAPI.disable(profId);
      setConfigs(prev => ({ ...prev, [profId]: cfg }));
      showToast('Slots dinámicos desactivados', 'success');
    } catch (e) {
      showToast(e.message || 'Error desactivando', 'error');
    } finally {
      setSaving(s => ({ ...s, [profId]: false }));
    }
  };

  const handleUpdateBuffer = async (profId) => {
    setSaving(s => ({ ...s, [profId]: true }));
    try {
      const cfg = await dynamicSlotsAPI.updateBuffer(profId, bufferInput[profId]);
      setConfigs(prev => ({ ...prev, [profId]: cfg }));
      showToast('Buffer actualizado', 'success');
    } catch (e) {
      showToast(e.message || 'Ocurrió un error', 'error');
    } finally {
      setSaving(s => ({ ...s, [profId]: false }));
    }
  };

  if (loading) return <div className="cs-loading-center"><LoadingSpinnerBlock minHeight="160px" /></div>;
  if (!assignments.length) return <p className="cs-muted cs-muted--pad">No hay profesionales asignados.</p>;

  return (
    <div>
      <SectionTitle>Slots dinámicos por profesional</SectionTitle>
      <p className="cs-section-desc cs-section-desc--mb">
        Activar slots dinámicos permite que los horarios se calculen en tiempo real según
        la duración de cada servicio. Ideal cuando un profesional ofrece servicios de
        distinta duración (ej: corte 30min, tintura 1h30). Los turnos se acomodan
        consecutivamente sin huecos.
      </p>

      {assignments.map(a => {
        const cfg = configs[a.professionalId];
        const isEnabled = cfg?.isDynamicSlots;
        const isSaving = saving[a.professionalId];

        return (
          <div key={a.professionalId} className="cs-dynslot-card">
            <div className="cs-dynslot-card__header">
              <span className="cs-dynslot-card__name">{a.professionalName}</span>
              <span className={`cs-dynslot-badge ${isEnabled ? 'cs-dynslot-badge--active' : 'cs-dynslot-badge--inactive'}`}>
                {isEnabled ? 'ACTIVO' : 'INACTIVO'}
              </span>
            </div>

            {isEnabled && (
              <div className="cs-dynslot-buffer-row">
                <label className="cs-dynslot-buffer-label">Buffer (min):</label>
                <input
                  type="number" min="0" max="60"
                  value={bufferInput[a.professionalId] ?? 0}
                  onChange={e => setBufferInput(prev => ({ ...prev, [a.professionalId]: parseInt(e.target.value) || 0 }))}
                  className="cs-dynslot-buffer-input"
                />
                <button
                  onClick={() => handleUpdateBuffer(a.professionalId)}
                  disabled={isSaving}
                  className="cs-dynslot-btn cs-dynslot-btn--save"
                >
                  Guardar
                </button>
              </div>
            )}

            {!isEnabled && (
              <button
                onClick={() => handlePreview(a.professionalId)}
                disabled={isSaving}
                className="cs-dynslot-btn cs-dynslot-btn--enable"
              >
                Activar slots dinámicos
              </button>
            )}

            {isEnabled && (
              <button
                onClick={() => handleDisable(a.professionalId)}
                disabled={isSaving}
                className="cs-dynslot-btn cs-dynslot-btn--disable"
              >
                Desactivar
              </button>
            )}

            {preview && preview.profId === a.professionalId && !isEnabled && (
              <div className="cs-dynslot-preview">
                <p className="cs-dynslot-preview__title">
                  Confirmación requerida
                </p>
                <p className="cs-dynslot-preview__msg">
                  {preview.message}
                </p>
                <div className="cs-dynslot-buffer-row">
                  <label className="cs-dynslot-buffer-label">Buffer entre turnos (min):</label>
                  <input
                    type="number" min="0" max="60"
                    value={bufferInput[a.professionalId] ?? 0}
                    onChange={e => setBufferInput(prev => ({ ...prev, [a.professionalId]: parseInt(e.target.value) || 0 }))}
                    className="cs-dynslot-buffer-input"
                  />
                </div>
                <div className="cs-dynslot-preview__actions">
                  <button
                    onClick={() => handleEnable(a.professionalId)}
                    disabled={isSaving}
                    className="cs-dynslot-btn cs-dynslot-btn--confirm"
                  >
                    {isSaving ? 'Activando...' : 'Confirmar activación'}
                  </button>
                  <button
                    onClick={() => setPreview(null)}
                    className="cs-dynslot-btn cs-dynslot-btn--cancel"
                  >
                    Cancelar
                  </button>
                </div>
              </div>
            )}

            {cfg?.dynamicSlotsActivatedAt && (
              <p className="cs-dynslot-timestamp">
                Activado: {new Date(cfg.dynamicSlotsActivatedAt).toLocaleString('es-AR')}
              </p>
            )}
          </div>
        );
      })}
    </div>
  );
};

// ── Sub-componente: PaymentDeadlineSettings (LF-2 2026-04-28) ─────────────────
// Configura el cobro del saldo restante N horas antes del turno
// y la política de cancelación si el cliente no paga a tiempo.

const CANCELLATION_POLICY_OPTIONS = [
  {
    value: 'AUTO_CANCEL',
    label: 'Cancelación automática',
    description: 'El turno se cancela solo y el cliente recibe un email.',
  },
  {
    value: 'ALERT_OWNER',
    label: 'Alerta al negocio',
    description: 'El turno queda en espera y vos decidís si cancelar o no.',
  },
  {
    value: 'STRIKE_SYSTEM',
    label: 'Cancelación + strike',
    description: 'Se cancela y se aplica un strike al cliente por no pagar.',
  },
  {
    value: 'CUSTOM',
    label: 'Sin acción automática',
    description: 'Solo registramos el vencimiento; ninguna acción automática.',
  },
];

const PaymentDeadlineSettings = ({ companyId }) => {
  const [form, setForm] = useState({
    preChargeHoursBeforeAppointment: '',
    cancellationPolicyOnUnpaid: 'AUTO_CANCEL',
  });
  const [enabled, setEnabled] = useState(false);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!companyId) return;
    paymentDeadlineAPI.get(companyId)
      .then(data => {
        const hours = data?.preChargeHoursBeforeAppointment;
        setEnabled(hours != null);
        setForm({
          preChargeHoursBeforeAppointment: hours ?? 48,
          cancellationPolicyOnUnpaid: data?.cancellationPolicyOnUnpaid ?? 'AUTO_CANCEL',
        });
      })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [companyId]);

  const handleSave = async () => {
    // R-46 (CEO directive 2026-05-08): minimum 48 hours — validate client-side before
    // hitting the backend to give immediate feedback without a round-trip.
    if (enabled) {
      const hours = parseInt(form.preChargeHoursBeforeAppointment, 10);
      if (!hours || hours < 48) {
        showToast('El cobro restante debe configurarse al menos 48 horas antes del turno', 'error');
        return;
      }
    }
    setSaving(true);
    try {
      const body = {
        // If disabled, send null to turn off the feature for this company
        preChargeHoursBeforeAppointment: enabled
          ? parseInt(form.preChargeHoursBeforeAppointment, 10)
          : null,
        cancellationPolicyOnUnpaid: enabled
          ? form.cancellationPolicyOnUnpaid
          : null,
      };
      await paymentDeadlineAPI.update(companyId, body);
      showToast('Configuración de cobro guardada', 'success');
    } catch {
      showToast('Error al guardar. Intentá de nuevo.', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <LoadingSpinnerBlock minHeight="120px" />;

  return (
    <div style={{ marginTop: '24px' }}>
      <div className="cs-integrations-header">
        Cobro del saldo restante (LF-2)
      </div>
      <div className="cs-integrations-note" style={{ marginBottom: '16px' }}>
        Generá automáticamente un link de pago para el saldo restante del turno antes de que se realice.
        Si el cliente no paga a tiempo, elegí qué querés que pase.
      </div>

      {/* Enable toggle */}
      <div style={{ display: 'flex', alignItems: 'center', gap: '12px', marginBottom: '20px' }}>
        <Toggle value={enabled} onChange={setEnabled} />
        <span style={{ fontSize: '14px', color: 'var(--color-text-secondary)' }}>
          {enabled ? 'Habilitado' : 'Deshabilitado'}
        </span>
      </div>

      {enabled && (
        <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
          {/* Hours before appointment */}
          <Field
            label="Horas antes del turno para generar el link de cobro"
            hint="Por ejemplo, 48 = el cliente recibe el link 48 horas antes del turno."
          >
            {/* R-46: min 48hs per CEO directive 2026-05-08 */}
            <input
              type="number"
              min="48"
              max="720"
              value={form.preChargeHoursBeforeAppointment}
              onChange={e => setForm(f => ({ ...f, preChargeHoursBeforeAppointment: e.target.value }))}
              className="cs-input"
              style={{ width: '120px' }}
            />
          </Field>

          {/* Cancellation policy */}
          <Field
            label="Política si el cliente no paga a tiempo"
            hint="Qué hace VINDA cuando vence el plazo de pago del saldo."
          >
            <div style={{ display: 'flex', flexDirection: 'column', gap: '10px', marginTop: '8px' }}>
              {CANCELLATION_POLICY_OPTIONS.map(opt => (
                <label
                  key={opt.value}
                  style={{
                    display: 'flex',
                    alignItems: 'flex-start',
                    gap: '10px',
                    cursor: 'pointer',
                    padding: '10px 14px',
                    border: `2px solid ${form.cancellationPolicyOnUnpaid === opt.value ? 'var(--color-primary)' : 'var(--color-border)'}`,
                    borderRadius: '8px',
                    background: form.cancellationPolicyOnUnpaid === opt.value ? 'var(--color-primary-light)' : 'transparent',
                    transition: 'border-color 0.15s, background 0.15s',
                  }}
                >
                  <input
                    type="radio"
                    name="cancellationPolicyOnUnpaid"
                    value={opt.value}
                    checked={form.cancellationPolicyOnUnpaid === opt.value}
                    onChange={() => setForm(f => ({ ...f, cancellationPolicyOnUnpaid: opt.value }))}
                    style={{ marginTop: '2px', accentColor: 'var(--color-primary)' }}
                  />
                  <div>
                    <div style={{ fontWeight: '600', fontSize: '14px' }}>{opt.label}</div>
                    <div style={{ fontSize: '13px', color: 'var(--color-text-secondary)', marginTop: '2px' }}>{opt.description}</div>
                  </div>
                </label>
              ))}
            </div>
          </Field>
        </div>
      )}

      <button
        onClick={handleSave}
        disabled={saving || (enabled && (!form.preChargeHoursBeforeAppointment || parseInt(form.preChargeHoursBeforeAppointment, 10) < 48))}
        className="cs-btn cs-btn--primary"
        style={{ marginTop: '20px' }}
      >
        {saving ? 'Guardando...' : 'Guardar configuración'}
      </button>
    </div>
  );
};

// ── Tab: Cómo cobro (MercadoPago + PayPal + split profesionales + cobro restante) ──
// E1: tab renombrada a "Cómo cobro" (UX-LOCK: id 'integrations' se mantiene para callback MP OAuth)
// E2: banner informativo al tope diferenciando cobro a clientes vs suscripción VINDA
// E3: 3 bloques verticales claros (pesos / dólares / split profesionales)

const IntegrationsTab = ({ companyId }) => {
  // LF-6 (2026-04-28): load professionals to show per-professional MP OAuth panel
  const [professionals, setProfessionals] = useState([]);

  useEffect(() => {
    if (!companyId) return;
    getCompanyProfessionals(companyId)
      .then((data) => {
        // Backend returns array of ProfessionalListItemDTO { id, fullName, ... }
        setProfessionals(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        // Non-critical: panel renders with empty list and shows empty-state message
      });
  }, [companyId]);

  return (
    <div className="cs-how-to-charge">

      {/* E2 — Callout aclaratorio: las cuentas MP/PayPal son SOLO para cobrar a clientes.
           La mensualidad de VINDA se cobra desde la tarjeta en /owner/billing#metodo-de-pago.
           Cierra feedback CEO 2026-05-14: owner se puede confundir y pensar que conectar MP/PayPal
           acá también autoriza el cobro de su suscripción — no es así.
           R-46: fix H-1 del R-phase mini-ciclo MEJORA-1 — ruta corregida a /owner/billing (la
           ruta registrada en App.jsx); /facturacion no existe y llevaba a 404. */}
      <div
        className="cs-info-banner cs-info-banner--clarification"
        role="note"
        aria-label="Aclaración sobre el uso de estas cuentas de cobro"
      >
        <span className="cs-info-banner__icon" aria-hidden="true">ℹ</span>
        <span>
          <strong>Estas cuentas son SOLO para que tus clientes te paguen a vos.</strong>{' '}
          La mensualidad de VINDA se cobra desde la tarjeta que asocies en{' '}
          <a href="/owner/billing#metodo-de-pago" className="cs-info-banner__link">
            Facturación → Método de pago
          </a>
          .
        </span>
      </div>

      {/* Bloque 1: Pagos en pesos (Argentina) — MercadoPago */}
      <section className="cs-payment-block">
        <h3 className="cs-payment-block__title">💵 Pagos en pesos (Argentina)</h3>
        <p className="cs-payment-block__desc">
          Cobrá a tus clientes locales en pesos vía MercadoPago. Los pagos van directo a tu cuenta MP.
        </p>
        {/* MercadoPagoConnect handles own title internally — gap noted, not removing (scope constraint E3) */}
        <MercadoPagoConnect />
      </section>

      <hr className="cs-payment-divider" />

      {/* Bloque 2: Pagos en dólares (internacional) — PayPal */}
      <section className="cs-payment-block">
        <h3 className="cs-payment-block__title">💸 Pagos en dólares (internacional)</h3>
        <p className="cs-payment-block__desc">
          Cobrá a tus clientes del exterior en dólares vía PayPal. Necesitás cuenta PayPal Business.
        </p>
        {/* Q2=A voto 7 (CEO 2026-05-12): nota explicativa sobre Webhook ID para que el owner
            entienda qué es antes de abrir el formulario. El Webhook ID es obligatorio en LIVE. */}
        <p className="cs-payment-block__note">
          Si vas a cobrar en modo real (LIVE), necesitás configurar también un Webhook ID en tu panel de PayPal Developer.
          El Webhook ID es la dirección que PayPal usa para avisarle a VINDA cuando un cliente te paga.
          Sin él, los pagos no quedan registrados automáticamente.
        </p>
        {/* PaypalConnect created by Bloque D frontend — import-only, not modified */}
        <PaypalConnect />
      </section>

      <hr className="cs-payment-divider" />

      {/* Bloque 3: Reparto a profesionales (split MP + PayPal) — LF-7 modelo Laura 2026-05-16 */}
      {/* Bajo modelo Laura: la seña va SIEMPRE al dueño + el resto va al profesional asignado.
          Para que esto funcione, el dueño activa el toggle global de la empresa Y carga las credenciales
          de cada profesional. Si trabaja solo, no toca esta sección. */}
      <section className="cs-payment-block">
        <h3 className="cs-payment-block__title">👥 Reparto a profesionales (split)</h3>
        <p className="cs-payment-block__desc">
          Cuando activás el reparto, la seña va a tu cuenta y el resto del pago va a la cuenta
          del profesional asignado al turno. Si vos atendés tu propio turno, todo va a tu cuenta.
        </p>
        <p className="cs-payment-block__solo-note">
          Si trabajás solo, dejá el reparto apagado.
        </p>
        {companyId && <MarketplaceSplitToggle companyId={companyId} />}
        {companyId && (
          <ProfessionalMpOAuthPanel
            companyId={companyId}
            professionals={professionals}
          />
        )}
        {companyId && (
          <ProfessionalPaypalPanel
            companyId={companyId}
            professionals={professionals}
          />
        )}
      </section>

      <hr className="cs-payment-divider" />

      {/* LF-2 (2026-04-28): remaining payment deadline & cancellation policy */}
      {companyId && <PaymentDeadlineSettings companyId={companyId} />}
    </div>
  );
};

// ── Tab: Briefing matutino (F2-4) ─────────────────────────────────────────────

const BriefingTab = ({ companyId }) => {
  const [form, setForm] = useState({ briefingHour: 7, briefingMinute: 30 });
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!companyId) return;
    briefingConfigAPI.get(companyId)
      .then(data => setForm({ briefingHour: data.briefingHour ?? 7, briefingMinute: data.briefingMinute ?? 30 }))
      .catch(() => {})
      .finally(() => setLoading(false));
  }, [companyId]);

  const handleSave = async () => {
    setSaving(true);
    try {
      await briefingConfigAPI.update(companyId, form);
      showToast('Horario de briefing guardado', 'success');
    } catch {
      showToast('No se pudo guardar el horario. Revisá los campos.', 'error');
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <LoadingSpinnerBlock minHeight="160px" />;

  const hourOptions = [5, 6, 7, 8, 9, 10, 11];

  return (
    <div className="cs-col cs-narrow">
      <SectionTitle>Briefing matutino para profesionales</SectionTitle>

      <div className="cs-briefing-desc">
        Cada mañana, los profesionales reciben un resumen de su agenda del día (turnos, clientes, notas).
        Elegí la hora de envío. El profesional puede activar el envío por email desde sus preferencias.
      </div>

      <Field label="Hora de envío" hint="Horario en que los profesionales reciben el briefing (zona horaria del servidor)">
        <div className="cs-row">
          <select
            value={form.briefingHour}
            onChange={e => setForm(p => ({ ...p, briefingHour: Number(e.target.value) }))}
            className="cs-input cs-input--sm"
          >
            {hourOptions.map(h => (
              <option key={h} value={h}>{String(h).padStart(2, '0')}</option>
            ))}
          </select>

          <span className="cs-briefing-time-sep">:</span>

          <select
            value={form.briefingMinute}
            onChange={e => setForm(p => ({ ...p, briefingMinute: Number(e.target.value) }))}
            className="cs-input cs-input--sm"
          >
            <option value={0}>00</option>
            <option value={30}>30</option>
          </select>
        </div>
        <div className="cs-briefing-time-note">
          Hora actual configurada: {String(form.briefingHour).padStart(2, '0')}:{String(form.briefingMinute).padStart(2, '0')} hs
        </div>
      </Field>

      <SaveBtn saving={saving} onClick={handleSave} />
    </div>
  );
};

// ── Componente principal ──────────────────────────────────────────────────────

const CompanySettings = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { currentCompany } = useAuth();
  const [company, setCompany] = useState(null);
  const [loading, setLoading] = useState(true);
  const [activeTab, setActiveTab] = useState('profile');

  useEffect(() => {
    const tabFromUrl = searchParams.get('tab');
    if (tabFromUrl && TABS.some((t) => t.id === tabFromUrl)) {
      setActiveTab(tabFromUrl);
    }
  }, [searchParams]);

  useEffect(() => {
    const companyId = currentCompany?.companyId;
    if (!companyId) {
      setLoading(false);
      return;
    }
    // Usamos el endpoint público que ya existe y devuelve todos los campos de perfil
    publicCompaniesAPI.getById(companyId)
      .then(setCompany)
      .catch(() => showToast('Error cargando datos de la empresa', 'error'))
      .finally(() => setLoading(false));
  }, [currentCompany]);

  if (loading) {
    return (
      <div className="cs-page-loading">
        <LoadingSpinnerBlock minHeight="280px" />
      </div>
    );
  }

  const companyId = company?.id;

  return (
    <div className="cs-page">

      {/* Header */}
      <div className="cs-header">
        <div className="cs-header__inner">
          <div className="cs-header__top">
            <button onClick={() => navigate(-1)} className="cs-header__back">←</button>
            <div>
              <h1 className="cs-header__title">Configuración</h1>
              {company?.name && <div className="cs-header__company">{company.name}</div>}
            </div>
          </div>

          {/* Tabs */}
          <div className="cs-tabs">
            {TABS.map(tab => (
              <button
                key={tab.id}
                onClick={() => setActiveTab(tab.id)}
                className={`cs-tab ${activeTab === tab.id ? 'cs-tab--active' : ''}`}
              >
                {tab.label}
              </button>
            ))}
          </div>
        </div>
      </div>

      {/* Contenido */}
      <div className="cs-content">
        <div className="cs-panel">
          {activeTab === 'profile'        && <ProfileTab company={company} />}
          {activeTab === 'configuration'  && companyId && <ConfigurationTab companyId={companyId} />}
          {activeTab === 'closure'        && companyId && <ClosureTab companyId={companyId} />}
          {activeTab === 'messages'       && companyId && <MessagesTab companyId={companyId} />}
          {activeTab === 'booking'        && companyId && <BookingTab companyId={companyId} />}
          {/* EJE 10 (V1.0 Laura — 2026-05-22): tab manual-confirm, owner-side */}
          {activeTab === 'manual-confirm' && companyId && <ManualConfirmTab companyId={companyId} />}
          {activeTab === 'cancellations'  && <CancellationsTab />}
          {activeTab === 'absences'       && companyId && <OwnerAbsencesPanel companyId={companyId} />}
          {activeTab === 'ratings'        && companyId && <RatingsTab companyId={companyId} />}
          {activeTab === 'employees'     && companyId && <EmployeesTab companyId={companyId} />}
          {activeTab === 'reminders'      && companyId && <ReminderConfigSettings companyId={companyId} />}
          {activeTab === 'holidays'       && companyId && <HolidayConfigSettings companyId={companyId} />}
          {activeTab === 'dynamic-slots'  && (companyId ? <DynamicSlotsTab companyId={companyId} /> : <div className="cs-loading-center"><LoadingSpinnerBlock minHeight="160px" /></div>)}
          {activeTab === 'integrations'   && <IntegrationsTab companyId={companyId} />}
          {activeTab === 'briefing'       && companyId && <BriefingTab companyId={companyId} />}
        </div>
      </div>
    </div>
  );
};

export default CompanySettings;
