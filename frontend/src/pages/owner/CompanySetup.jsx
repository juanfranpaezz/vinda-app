import React, { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import { authAPI } from '../../services/api/authAPI';
import { showToast } from '../../utils/showToast';
import PlanSelectionStep from '../../components/signup/PlanSelectionStep';
import CardCaptureStep from '../../components/signup/CardCaptureStep';
import { handleCardCallback } from '../../api/saasAPI';
// NEW-03 W-B10b: privacy-mode crash protection — JWT replacement after company setup
import { safeSetItem } from '../../utils/safeLocalStorage';
import './CompanySetup.css';

// ── Componentes internos ──────────────────────────────────────────────────────

const SectionCard = React.forwardRef(({ number, title, children, visible }, ref) => {
  if (!visible) return null;
  return (
    <div ref={ref} className="company-setup-section-card">
      <div className="cs-section-header">
        <span className="cs-section-number">{number}</span>
        <h3 className="cs-section-title">{title}</h3>
      </div>
      {children}
    </div>
  );
});

// R-A11Y-05: htmlFor wires label→input association (CS-02); id used by radiogroup aria-labelledby (CS-01)
const FieldLabel = ({ children, required, htmlFor, id }) => (
  <label id={id} htmlFor={htmlFor} className="cs-field-label">
    {children}{required && <span className="cs-field-required">*</span>}
  </label>
);

const FieldHint = ({ children, className }) => (
  <p className={`cs-field-hint ${className || ''}`}>{children}</p>
);

// R-A11Y-05: role="radiogroup" + role="radio" + aria-checked expose mutual-exclusion semantic to AT.
// aria-labelledby points to the FieldLabel above; label id built from name prop (CS-01).
const ToggleGroup = ({ name, value, options, onChange }) => (
  <div
    role="radiogroup"
    aria-labelledby={`label-${name}`}
    className="company-setup-toggle-group"
  >
    {options.map(opt => {
      const selected = value === opt.value || value === String(opt.value);
      return (
        <button
          key={opt.value}
          type="button"
          role="radio"
          aria-checked={selected}
          onClick={() => onChange(name, opt.value)}
          className={`cs-toggle-btn ${selected ? 'cs-toggle-btn--selected' : 'cs-toggle-btn--unselected'}`}
        >
          {opt.label}
        </button>
      );
    })}
  </div>
);

// R-A11Y-05: id={name} matches FieldLabel htmlFor={name} (CS-02)
const StyledSelect = ({ name, value, options, placeholder, onChange }) => (
  <select
    id={name}
    name={name}
    value={value}
    onChange={(e) => onChange(name, e.target.value)}
    className="cs-select"
  >
    <option value="">{placeholder}</option>
    {options.map(o => (
      <option key={o.value} value={o.value}>{o.label}</option>
    ))}
  </select>
);

// R-A11Y-05: id={name} matches FieldLabel htmlFor={name} so AT announces label on focus (CS-02)
const TextInput = ({ name, value, placeholder, onChange, onFocus, onBlur, error }) => (
  <input
    type="text"
    id={name}
    name={name}
    value={value}
    placeholder={placeholder}
    onChange={(e) => onChange(name, e.target.value)}
    onFocus={onFocus}
    onBlur={onBlur}
    className={`cs-input ${error ? 'cs-input--error' : ''}`}
  />
);

// R-A11Y-05: id={name} matches FieldLabel htmlFor={name} (CS-02)
const TextArea = ({ name, value, placeholder, onChange }) => (
  <textarea
    id={name}
    name={name}
    value={value}
    placeholder={placeholder}
    rows={3}
    onChange={(e) => onChange(name, e.target.value)}
    className="cs-textarea"
  />
);

const FieldWrapper = ({ children, error }) => (
  <div className="cs-field-wrapper">
    {children}
    {/* R-A11Y-05: role="alert" announces inline field errors dynamically to AT (CS-05) */}
    {error && <p className="cs-field-error" role="alert">{error}</p>}
  </div>
);

const SectionFooter = ({ missing }) => {
  if (!missing) return null;
  return (
    <div className="cs-section-footer">
      <span>↓</span>
      <span>{missing}</span>
    </div>
  );
};

const CATEGORIES = [
  { value: 'SALUD_GENERAL',  label: 'Medicina general',      icon: '🏥' },
  { value: 'ODONTOLOGIA',    label: 'Odontología',           icon: '🦷' },
  { value: 'PSICOLOGIA',     label: 'Psicología',            icon: '🧠' },
  { value: 'KINESIOLOGIA',   label: 'Kinesiología',          icon: '💪' },
  { value: 'NUTRICION',      label: 'Nutrición',             icon: '🥗' },
  { value: 'BELLEZA',        label: 'Belleza y estética',    icon: '💅' },
  { value: 'PELUQUERIA',     label: 'Peluquería',            icon: '✂️' },
  { value: 'FITNESS',        label: 'Fitness y deporte',     icon: '🏋️' },
  { value: 'EDUCACION',      label: 'Educación',             icon: '📚' },
  { value: 'VETERINARIA',    label: 'Veterinaria',           icon: '🐾' },
  { value: 'OTRO',           label: 'Otro',                  icon: '⚙️' },
];

// R-A11Y-05: radio pattern — single-select grid with accessible name via aria-labelledby (CS-01)
const CategoryGrid = ({ value, onSelect }) => (
  <div
    role="radiogroup"
    aria-labelledby="label-category"
    className="cs-category-grid"
  >
    {CATEGORIES.map(cat => {
      const selected = value === cat.value;
      return (
        <button
          key={cat.value}
          type="button"
          role="radio"
          aria-checked={selected}
          onClick={() => onSelect(cat.value)}
          className={`cs-category-btn ${selected ? 'cs-category-btn--selected' : 'cs-category-btn--unselected'}`}
        >
          {/* aria-hidden on emoji: decorative, text label conveys meaning */}
          <span className="cs-category-icon" aria-hidden="true">{cat.icon}</span>
          <span className={`cs-category-label ${selected ? 'cs-category-label--selected' : ''}`}>
            {cat.label}
          </span>
        </button>
      );
    })}
  </div>
);

const MODALITIES = [
  { value: 'PRESENCIAL',   label: 'Presencial',    desc: 'El cliente viene a tu local',    icon: '🏢' },
  { value: 'ONLINE',       label: 'Online',        desc: 'Por videollamada o medio digital', icon: '💻' },
  { value: 'HOME_VISITS',  label: 'A domicilio',   desc: 'Vos vas donde el cliente',       icon: '🏠' },
  { value: 'MIXED',        label: 'Mixto',         desc: 'Combina presencial y online',    icon: '🔄' },
];

// R-A11Y-05: radio pattern for modality selection (CS-01)
const ModalityCards = ({ value, onSelect }) => (
  <div
    role="radiogroup"
    aria-labelledby="label-modality"
    className="cs-modality-grid"
  >
    {MODALITIES.map(m => {
      const selected = value === m.value;
      return (
        <button
          key={m.value}
          type="button"
          role="radio"
          aria-checked={selected}
          onClick={() => onSelect(m.value)}
          className={`cs-modality-btn ${selected ? 'cs-modality-btn--selected' : 'cs-modality-btn--unselected'}`}
        >
          {/* aria-hidden on emoji: decorative icon, text label is sufficient */}
          <span className="cs-modality-icon" aria-hidden="true">{m.icon}</span>
          <span className="cs-modality-label">{m.label}</span>
          <span className="cs-modality-desc">{m.desc}</span>
        </button>
      );
    })}
  </div>
);

const ACCOUNT_TYPES = [
  {
    value: 'PROFESSIONAL',
    icon: '👤',
    label: 'Profesional independiente',
    desc: 'Atendés por tu cuenta, sin empleados ni sedes. La opción más rápida de configurar.',
  },
  {
    value: 'COMPANY',
    icon: '🏢',
    label: 'Empresa o negocio',
    desc: 'Tenés empleados, múltiples sedes o querés separar el rol de dueño y profesional.',
  },
];

// R-A11Y-05: radio pattern for account type selection (CS-01)
const AccountTypeCards = ({ value, onSelect }) => (
  <div
    role="radiogroup"
    aria-labelledby="label-accountType"
    className="cs-account-grid"
  >
    {ACCOUNT_TYPES.map(t => {
      const selected = value === t.value;
      return (
        <button
          key={t.value}
          type="button"
          role="radio"
          aria-checked={selected}
          onClick={() => onSelect(t.value)}
          className={`cs-account-btn ${selected ? 'cs-account-btn--selected' : 'cs-account-btn--unselected'}`}
        >
          {/* aria-hidden on emoji: decorative, text label is sufficient */}
          <span className="cs-account-icon" aria-hidden="true">{t.icon}</span>
          <span className="cs-account-label">{t.label}</span>
          <span className="cs-account-desc">{t.desc}</span>
        </button>
      );
    })}
  </div>
);

// ── Componente principal ──────────────────────────────────────────────────────

const CompanySetup = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { isAuthenticated, loadUserRoles, setCurrentCompanyId, userRoles, currentCompany } = useAuth();

  const [formData, setFormData] = useState({
    // Tipo de cuenta (determina el flujo)
    accountType: '',
    // Sección 1 — Negocio
    category: '',
    companyName: '',
    description: '',
    // Sección 2 — Ubicación
    modality: '',
    branchAddress: '',
    hasMultipleBranches: null,
    hasMultipleRooms: null,
    // Sección 3 — Equipo
    ownerIsProfessional: null,
    worksAlone: null,
    // Sección 4 — Turnos
    defaultSlotMinutes: '',
    clientsPerAppointment: '',
    professionalsPerAppointment: '',
    // Sección 5 — Preferencias de reserva
    minHoursBeforeBooking: '24',
    maxDaysBeforeBooking: '',
    autoApproveBookings: true,
    // Política de cancelaciones
    minHoursBeforeCancel: '24',
    maxStrikes: '3',
    allowEmergencyBooking: false,
    // F2-2: ¿El dueño puede leer notas de profesionales sobre clientes?
    ownerCanReadNotes: false,
    // Solo para empresas: ¿solo horarios de empleados o también reservas al público?
    scheduleOnlyCompany: false,
  });

  // Plan at END of wizard per D1 2026-04-19 — IKEA effect + sunk cost after 8-10min configuring business
  const [selectedPlan, setSelectedPlan] = useState('ESENCIAL');

  // Card token from MP card capture (step 7, optional per D2 2026-04-19)
  // null means owner skipped; value means MP returned a token after card entry
  const [paymentMethodToken, setPaymentMethodToken] = useState(null);
  // Controls whether step 7 (card capture) is shown vs auto-advanced to submit
  const [showCardStep, setShowCardStep] = useState(true);

  const [nameError, setNameError] = useState('');
  const [submitError, setSubmitError] = useState('');
  const [loading, setLoading] = useState(false);
  const [nameChecking, setNameChecking] = useState(false);
  const [nameValidated, setNameValidated] = useState(false);

  // Refs para auto-scroll a secciones nuevas
  const section2Ref = useRef(null);
  const section3Ref = useRef(null);
  const section4Ref = useRef(null);
  const section5Ref = useRef(null);
  const section6Ref = useRef(null);
  const section7Ref = useRef(null);
  const submitRef = useRef(null);

  const prevShow = useRef({});
  // Evitar que el scroll interrumpa al usuario mientras escribe el nombre
  const isNameFocused = useRef(false);
  const pendingSection2Scroll = useRef(false);

  useEffect(() => {
    if (!isAuthenticated) {
      showToast('Por favor, inicia sesión primero', 'error');
      navigate('/login');
      return;
    }
    // BRK-004: si el owner ya tiene una empresa, no permitir crear una segunda
    const hasCompany = currentCompany?.companyId || (userRoles?.companies?.length > 0);
    if (hasCompany) {
      showToast('Ya tenés una empresa configurada', 'info');
      navigate('/dashboard');
    }
  }, [isAuthenticated, navigate, currentCompany, userRoles]);

  // MP return callback: when MP redirects back with ?mp_token=X, persist the token and advance.
  // CompanyId comes from currentCompany if the company was already created, else we store the raw
  // token and include it in the submit body (pre-create flow).
  useEffect(() => {
    const params = new URLSearchParams(location.search);
    const mpToken = params.get('mp_token');
    if (!mpToken) return;

    // Clean the query param from the URL without triggering a re-render loop
    const cleanUrl = window.location.pathname;
    window.history.replaceState({}, '', cleanUrl);

    const companyId = currentCompany?.companyId;
    if (companyId) {
      // Company already exists — persist token immediately via backend.
      // R-04: companyId NOT sent as param — backend resolves it from JWT (IDOR fix BV3-002).
      handleCardCallback(mpToken)
        .then(() => {
          setPaymentMethodToken(mpToken);
          setShowCardStep(false);
          showToast('Tarjeta guardada correctamente', 'success');
        })
        .catch((err) => {
          showToast(err.message || 'Error al guardar la tarjeta. Podés continuar sin ella.', 'error');
          setShowCardStep(false);
        });
    } else {
      // Company not yet created (normal wizard flow) — store token in state;
      // submit will send it in the request body so backend persists it on company creation.
      setPaymentMethodToken(mpToken);
      setShowCardStep(false);
      showToast('Tarjeta registrada. Completá el último paso para finalizar.', 'success');
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []); // Intentional: run only on mount — query param from MP redirect is one-time

  // ── Lógica de visibilidad progresiva ────────────────────────────────────────

  const isProfessional = formData.accountType === 'PROFESSIONAL';

  // showAddress: mostrar el campo de dirección (HOME_VISITS también lo muestra, pero es opcional)
  const showAddress     = ['PRESENCIAL', 'HOME_VISITS', 'MIXED'].includes(formData.modality);
  // requiresAddress: bloquea section2Complete solo para modalidades donde es obligatorio
  const requiresAddress = ['PRESENCIAL', 'MIXED'].includes(formData.modality);
  // Alias para mantener compatibilidad con el JSX del campo
  const needsAddress    = showAddress;
  // Los profesionales independientes siempre tienen una sola sede/sala
  const canHaveMultipleBranches = !isProfessional && ['PRESENCIAL', 'MIXED'].includes(formData.modality);
  const canHaveMultipleRooms    = !isProfessional && ['PRESENCIAL', 'MIXED'].includes(formData.modality);

  const section1Complete = !!(
    formData.accountType &&
    formData.category &&
    formData.companyName.trim().length > 0 &&
    !nameError
  );

  const section2Complete = !!(
    formData.modality &&
    // HOME_VISITS no bloquea aunque needsAddress=true — la dirección es opcional ahí
    (!requiresAddress || formData.branchAddress.trim().length > 3) &&
    (!canHaveMultipleBranches || formData.hasMultipleBranches !== null) &&
    (!canHaveMultipleRooms || formData.hasMultipleRooms !== null)
  );

  const section3Complete = !!(
    formData.ownerIsProfessional !== null &&
    formData.worksAlone !== null
  );

  // Profesionales no necesitan elegir professionalsPerAppointment (se auto-setea)
  const section4Complete = !!(
    formData.defaultSlotMinutes &&
    formData.clientsPerAppointment &&
    (isProfessional || formData.professionalsPerAppointment)
  );

  const showSection2 = section1Complete;
  // Sección 3 solo para empresas
  const showSection3 = showSection2 && section2Complete && !isProfessional;
  // Sección 4: para profesionales saltea la 3
  const showSection4 = isProfessional
    ? showSection2 && section2Complete
    : showSection3 && section3Complete;
  const showSection5 = showSection4 && section4Complete;
  // Sección 6: elegir plan — siempre se muestra al completar sección 5 (D1 2026-04-19)
  const showSection6 = showSection5;
  // Sección 7: captura de tarjeta (opcional) — se muestra después de elegir plan (D2 2026-04-19)
  // showCardStep=false cuando owner skipeó o ya volvió del redirect de MP
  const showSection7 = showSection6 && showCardStep;
  // Submit visible cuando: sección 6 visible Y (sección 7 no mostrada O ya se procesó el card step)
  const showSubmit   = showSection6 && !showSection7;

  // Mensajes de hint para secciones incompletas
  const hint1 = !section1Complete
    ? (!formData.accountType
        ? 'Elegí si sos profesional independiente o empresa para continuar'
        : !formData.category
          ? 'Seleccioná el rubro de tu negocio para continuar'
          : !formData.companyName.trim()
            ? `Ingresá el nombre de tu ${isProfessional ? 'perfil' : 'empresa'} para ver la siguiente sección`
            : null)
    : null;

  const hint2 = showSection2 && !section2Complete
    ? (!formData.modality
        ? 'Seleccioná la modalidad de atención para continuar'
        : needsAddress && !formData.branchAddress.trim()
          ? 'Ingresá la dirección para continuar'
          : canHaveMultipleBranches && formData.hasMultipleBranches === null
            ? 'Indicá si tenés una o múltiples sedes'
            : canHaveMultipleRooms && formData.hasMultipleRooms === null
              ? 'Indicá si tenés uno o múltiples consultorios'
              : null)
    : null;

  const hint3 = showSection3 && !section3Complete
    ? (formData.ownerIsProfessional === null
        ? 'Indicá si también atenderás clientes personalmente'
        : 'Indicá si trabajás solo o con un equipo')
    : null;

  const hint4 = showSection4 && !section4Complete
    ? (!formData.defaultSlotMinutes
        ? 'Seleccioná la duración estándar de los turnos'
        : !formData.clientsPerAppointment
          ? 'Seleccioná cuántos clientes por turno'
          : !isProfessional && !formData.professionalsPerAppointment
            ? 'Seleccioná cuántos profesionales por turno'
            : null)
    : null;

  // Auto-scroll al aparecer cada sección
  const autoScroll = (ref) => {
    setTimeout(() => ref.current?.scrollIntoView({ behavior: 'smooth', block: 'start' }), 120);
  };

  useEffect(() => {
    if (showSection2 && !prevShow.current.s2) {
      if (isNameFocused.current) {
        // El usuario está escribiendo el nombre — diferimos hasta que salga del campo
        pendingSection2Scroll.current = true;
      } else {
        autoScroll(section2Ref);
      }
    }
    prevShow.current.s2 = showSection2;
  }, [showSection2]);

  useEffect(() => {
    if (showSection3 && !prevShow.current.s3) autoScroll(section3Ref);
    prevShow.current.s3 = showSection3;
  }, [showSection3]);

  useEffect(() => {
    if (showSection4 && !prevShow.current.s4) autoScroll(section4Ref);
    prevShow.current.s4 = showSection4;
  }, [showSection4]);

  useEffect(() => {
    if (showSection5 && !prevShow.current.s5) autoScroll(section5Ref);
    prevShow.current.s5 = showSection5;
  }, [showSection5]);

  useEffect(() => {
    if (showSection6 && !prevShow.current.s6) autoScroll(section6Ref);
    prevShow.current.s6 = showSection6;
  }, [showSection6]);

  useEffect(() => {
    if (showSection7 && !prevShow.current.s7) autoScroll(section7Ref);
    prevShow.current.s7 = showSection7;
  }, [showSection7]);

  useEffect(() => {
    if (showSubmit && !prevShow.current.submit) autoScroll(submitRef);
    prevShow.current.submit = showSubmit;
  }, [showSubmit]);

  // ── Handlers ────────────────────────────────────────────────────────────────

  const handleChange = (name, value) => {
    setFormData(prev => {
      const next = { ...prev, [name]: value };
      // Reset dependientes cuando cambia el tipo de cuenta
      if (name === 'accountType') {
        next.ownerIsProfessional = null;
        next.worksAlone = null;
        next.hasMultipleBranches = null;
        next.hasMultipleRooms = null;
        next.professionalsPerAppointment = '';
        next.clientsPerAppointment = '';
        next.scheduleOnlyCompany = value === 'COMPANY' ? false : next.scheduleOnlyCompany;
        // Pre-selección inteligente: profesional independiente típicamente usa 45 min
        if (value === 'PROFESSIONAL') next.defaultSlotMinutes = '45';
        else next.defaultSlotMinutes = '';
      }
      // Reset dependientes cuando cambia la modalidad
      if (name === 'modality') {
        next.branchAddress = '';
        next.hasMultipleBranches = null;
        next.hasMultipleRooms = null;
      }
      // F2-2: Pre-seleccionar ownerCanReadNotes según rubro
      if (name === 'category') {
        const healthCategories = ['PSICOLOGIA', 'SALUD_GENERAL', 'KINESIOLOGIA', 'NUTRICION', 'ODONTOLOGIA'];
        const nonHealthCategories = ['BELLEZA', 'PELUQUERIA', 'FITNESS'];
        if (healthCategories.includes(value)) {
          next.ownerCanReadNotes = false;
        } else if (nonHealthCategories.includes(value)) {
          next.ownerCanReadNotes = true;
        }
      }
      return next;
    });
    if (name === 'companyName') {
      setNameValidated(false);
      setNameError('');
    }
  };

  const handleNameFocus = () => {
    isNameFocused.current = true;
  };

  const handleNameBlur = useCallback(async () => {
    isNameFocused.current = false;
    // Si section2 apareció mientras escribía, ahora sí hacemos el scroll
    if (pendingSection2Scroll.current) {
      pendingSection2Scroll.current = false;
      autoScroll(section2Ref);
    }
    const name = formData.companyName.trim();
    if (name.length < 2) return;
    setNameChecking(true);
    try {
      const result = await authAPI.validateCompanyName(name);
      if (!result.available) {
        setNameError(result.message || 'Ese nombre ya está en uso. Elegí otro.');
        setNameValidated(false);
      } else {
        setNameError('');
        setNameValidated(true);
      }
    } catch {
      // Si falla la validación remota, no bloqueamos (se valida al submit)
      setNameValidated(true);
    } finally {
      setNameChecking(false);
    }
  }, [formData.companyName]);

  // Deriva el BranchType legacy a partir de los nuevos campos
  const deriveBranchType = () => {
    if (formData.modality === 'ONLINE') return 'VIRTUAL_ONLY';
    if (formData.modality === 'MIXED')  return 'MIX';
    // Profesionales independientes siempre tienen una sola sede
    if (isProfessional)                 return 'SINGLE';
    if (formData.hasMultipleBranches)   return 'MULTIPLE';
    return 'SINGLE';
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!showSubmit || loading) return;
    setSubmitError('');

    // Validación del nombre si no se validó aún
    if (!nameValidated) {
      try {
        const result = await authAPI.validateCompanyName(formData.companyName.trim());
        if (!result.available) {
          setNameError(result.message || 'Ese nombre ya está en uso.');
          return;
        }
        setNameValidated(true);
      } catch {
        // ignorar y continuar
      }
    }

    setLoading(true);
    try {
      const isVirtual = formData.modality === 'ONLINE';
      // canHaveMultipleRooms es false para HOME_VISITS → hasRooms=null, pero el backend
      // requiere un valor no-null para branchType físico. En HOME_VISITS no hay salas → false.
      const hasRooms = canHaveMultipleRooms ? formData.hasMultipleRooms : false;

      // INDEPENDENT_ACTOR = quien trabaja solo Y atiende clientes personalmente.
      // Un gestor solitario (ownerIsProfessional=false) es COMPANY_OWNER aunque works alone.
      const derivedOwnerType = (isProfessional || (formData.worksAlone && formData.ownerIsProfessional === true))
        ? 'INDEPENDENT_ACTOR'
        : 'COMPANY_OWNER';

      const configData = {
        // Nuevos campos
        category:             formData.category,
        description:           formData.description || null,
        branchAddress:         showAddress ? (formData.branchAddress || null) : null,
        modality:              formData.modality,
        hasMultipleBranches:   canHaveMultipleBranches ? formData.hasMultipleBranches : null,
        defaultSlotMinutes:    parseInt(formData.defaultSlotMinutes),
        minHoursBeforeBooking: parseInt(formData.minHoursBeforeBooking),
        maxDaysBeforeBooking:  formData.maxDaysBeforeBooking ? parseInt(formData.maxDaysBeforeBooking) : null,
        autoApproveBookings:   formData.autoApproveBookings,
        minHoursBeforeCancel:  parseInt(formData.minHoursBeforeCancel),
        maxStrikes:            formData.maxStrikes === '9999' ? null : parseInt(formData.maxStrikes),
        allowEmergencyBooking: formData.allowEmergencyBooking,

        // Campos legacy derivados (requeridos por el backend)
        ownerType:            derivedOwnerType,
        ownerIsProfessional:  isProfessional ? true : formData.ownerIsProfessional,
        hasEmployees:         isProfessional ? false : !formData.worksAlone,
        branchType:           deriveBranchType(),
        // Para VIRTUAL_ONLY: null (no hay salas). Para físico: false si HOME_VISITS o profesional, valor real si empresa con opción
        hasMultipleRooms:     isVirtual ? null : (isProfessional ? false : hasRooms),
        professionalsPerAppointment: isProfessional ? 'ONE_OR_MORE' : formData.professionalsPerAppointment,
        clientsPerAppointment: formData.clientsPerAppointment,
        scheduleOnlyCompany: formData.accountType === 'COMPANY' ? !!formData.scheduleOnlyCompany : false,
        ownerCanReadNotes: !!formData.ownerCanReadNotes,
      };

      // planSelected from step 6; paymentMethodToken from step 7 card capture (null if owner skipped)
      // D2 2026-04-19: token is optional — company is created regardless; billing activates when flag flips
      const response = await authAPI.completeCompanySetup(formData.companyName.trim(), configData, selectedPlan, paymentMethodToken);

      if (response.newToken) {
        safeSetItem('vinda_token', response.newToken);
      }

      showToast('¡Empresa configurada exitosamente!', 'success');
      await loadUserRoles();

      if (response.companyId && setCurrentCompanyId) {
        setCurrentCompanyId(response.companyId);
      }

      await new Promise(r => setTimeout(r, 500));

      navigate('/owner/setup-complete', {
        state: {
          companyId: response.companyId,
          companyName: formData.companyName.trim(),
          ownerIsProfessional: isProfessional ? true : formData.ownerIsProfessional,
          hasEmployees: isProfessional ? false : !formData.worksAlone,
          branchType: deriveBranchType(),
          isProfessionalAccount: isProfessional,
          // Billing state for SetupComplete display (D2 2026-04-19)
          selectedPlan,
          hasPaymentMethod: !!paymentMethodToken,
          // R-46: trialEndsAt from backend response is authoritative (set at Company persist time).
          // Passing it here avoids SetupComplete recalculating from Date.now() — which drifts on refresh.
          trialEndsAt: response.trialEndsAt ?? null,
        },
      });
    } catch (err) {
      const msg = err.message || 'Error al configurar la empresa. Intentá nuevamente.';
      setSubmitError(msg);
      showToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  };

  // ── Render ───────────────────────────────────────────────────────────────────

  return (
    <div className="company-setup-page">
      <div className="company-setup-inner">

          {/* Header */}
          <div className="company-setup-header">
            <h1>
              {formData.accountType === 'PROFESSIONAL'
                ? 'Configurá tu perfil profesional'
                : formData.accountType === 'COMPANY'
                  ? 'Configurá tu empresa'
                  : 'Creá tu perfil en VINDA'}
            </h1>
            <p>Respondé las siguientes preguntas y configuramos todo automáticamente</p>
          </div>

          {/* ─── Progress bar ─── */}
          {(() => {
            // +1 step for plan selection (section 6) + +1 for card capture (section 7) per D1+D2 2026-04-19
            // Card step is optional but counts in progress to show owner they're almost done
            const totalSteps = isProfessional ? 6 : 7;
            const currentStep = showSection7 ? totalSteps
              : showSection6 ? (isProfessional ? 5 : 6)
              : showSection5 ? (isProfessional ? 4 : 5)
              : showSection4 ? (isProfessional ? 3 : 4)
              : showSection3 ? 3
              : showSection2 ? 2
              : 1;
            return (
              <div className="cs-progress">
                <div className="cs-progress-meta">
                  <span className="cs-progress-step">Paso {currentStep} de {totalSteps}</span>
                  <span className="cs-progress-pct">{Math.round((currentStep / totalSteps) * 100)}% completado</span>
                </div>
                <div className="cs-progress-track">
                  <div className="cs-progress-fill" style={{ width: `${(currentStep / totalSteps) * 100}%` }} />
                </div>
                <div className="cs-progress-dots">
                  {Array.from({ length: totalSteps }, (_, i) => {
                    const step = i + 1;
                    const done = step < currentStep;
                    const active = step === currentStep;
                    return (
                      <div key={step} className="cs-progress-dot-wrapper">
                        <div className={`cs-progress-dot ${done || active ? (done ? 'cs-progress-dot--done' : 'cs-progress-dot--active') : 'cs-progress-dot--pending'}`}>
                          {done ? '' : step}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            );
          })()}

          <form onSubmit={handleSubmit}>

            {/* ─── Sección 1: Negocio ──────────────────────────────── */}
            <SectionCard number={1} title="¿Cómo querés registrarte?" visible={true}>

              <FieldWrapper>
                <FieldLabel required id="label-accountType">Tipo de perfil</FieldLabel>
                <AccountTypeCards
                  value={formData.accountType}
                  onSelect={v => handleChange('accountType', v)}
                />
              </FieldWrapper>

              {formData.accountType && (
                <>
                <FieldWrapper>
                  <FieldLabel required id="label-category">Rubro</FieldLabel>
                  <CategoryGrid
                    value={formData.category}
                    onSelect={v => handleChange('category', v)}
                  />
                </FieldWrapper>

              <FieldWrapper error={nameError}>
                <FieldLabel required htmlFor="companyName">
                  {isProfessional ? 'Nombre de tu perfil profesional' : 'Nombre de la empresa'}
                </FieldLabel>
                <TextInput
                  name="companyName"
                  value={formData.companyName}
                  placeholder={isProfessional ? 'Ej: Dr. Juan García' : 'Ej: Clínica Salud Integral'}
                  onChange={handleChange}
                  onFocus={handleNameFocus}
                  onBlur={handleNameBlur}
                  error={nameError}
                />
                {nameChecking && (
                  <FieldHint>Verificando disponibilidad del nombre...</FieldHint>
                )}
                {!nameChecking && !nameError && nameValidated && (
                  <p className="cs-field-hint cs-field-hint--success"> Nombre disponible</p>
                )}
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel htmlFor="description">Descripción breve</FieldLabel>
                <TextArea
                  name="description"
                  value={formData.description}
                  placeholder={isProfessional
                    ? 'Describí brevemente tu especialidad y cómo trabajás'
                    : 'Describí brevemente qué ofrecés (aparece en la búsqueda de clientes)'}
                  onChange={handleChange}
                />
                <FieldHint>Opcional, pero mejora tu visibilidad en las búsquedas.</FieldHint>
              </FieldWrapper>

              {formData.accountType === 'COMPANY' && (
                <FieldWrapper>
                  <FieldLabel required id="label-scheduleOnlyCompany">¿Usás VINDA solo para horarios de empleados o también para recibir reservas?</FieldLabel>
                  <ToggleGroup
                    name="scheduleOnlyCompany"
                    value={formData.scheduleOnlyCompany === true ? 'true' : 'false'}
                    options={[
                      { value: 'false', label: 'También reservas de clientes' },
                      { value: 'true',  label: 'Solo horarios de trabajo' },
                    ]}
                    onChange={(name, val) => handleChange(name, val === 'true')}
                  />
                  <FieldHint>
                    Si elegís &quot;Solo horarios de trabajo&quot;, tu empresa no aparecerá en la búsqueda pública y los empleados que agregues no recibirán turnos de clientes. Podés cambiar esto después en configuración.
                  </FieldHint>
                </FieldWrapper>
              )}
              </>
              )}

              <SectionFooter missing={hint1} />
            </SectionCard>

            {/* ─── Sección 2: Ubicación ────────────────────────────── */}
            <SectionCard ref={section2Ref} number={2} title={isProfessional ? '¿Dónde y cómo atendés?' : '¿Dónde funciona tu negocio?'} visible={showSection2}>

              <FieldWrapper>
                <FieldLabel required id="label-modality">Modalidad de atención</FieldLabel>
                <ModalityCards
                  value={formData.modality}
                  onSelect={v => handleChange('modality', v)}
                />
              </FieldWrapper>

              {needsAddress && (
                <FieldWrapper>
                  <FieldLabel required={formData.modality === 'PRESENCIAL' || formData.modality === 'MIXED'} htmlFor="branchAddress">
                    {formData.modality === 'HOME_VISITS'
                      ? 'Ciudad o zona desde donde operás'
                      : isProfessional
                        ? 'Dirección de tu consultorio'
                        : 'Dirección de la sede'}
                  </FieldLabel>
                  <TextInput
                    name="branchAddress"
                    value={formData.branchAddress}
                    placeholder="Ej: Av. Corrientes 1234, Buenos Aires"
                    onChange={handleChange}
                  />
                  <FieldHint>
                    {formData.modality === 'HOME_VISITS'
                      ? 'Ayuda a los clientes a saber desde dónde operás. No es obligatorio.'
                      : 'Los clientes la ven al momento de reservar.'}
                  </FieldHint>
                </FieldWrapper>
              )}

              {canHaveMultipleBranches && (
                <FieldWrapper>
                  <FieldLabel required id="label-hasMultipleBranches">¿Tenés una sola sede o múltiples?</FieldLabel>
                  <ToggleGroup
                    name="hasMultipleBranches"
                    value={formData.hasMultipleBranches === null ? '' : String(formData.hasMultipleBranches)}
                    options={[
                      { value: 'false', label: 'Una sola sede' },
                      { value: 'true',  label: 'Múltiples sedes' },
                    ]}
                    onChange={(name, val) => handleChange(name, val === 'true')}
                  />
                  {formData.hasMultipleBranches === true && (
                    <FieldHint>
                      Ahora creamos la sede principal. Podés agregar más desde el panel de administración.
                    </FieldHint>
                  )}
                </FieldWrapper>
              )}

              {canHaveMultipleRooms && (
                <FieldWrapper>
                  <FieldLabel required id="label-hasMultipleRooms">¿Cada sede tiene más de un consultorio o salón?</FieldLabel>
                  <ToggleGroup
                    name="hasMultipleRooms"
                    value={formData.hasMultipleRooms === null ? '' : String(formData.hasMultipleRooms)}
                    options={[
                      { value: 'false', label: 'No, un espacio por sede' },
                      { value: 'true',  label: 'Sí, varios espacios por sede' },
                    ]}
                    onChange={(name, val) => handleChange(name, val === 'true')}
                  />
                  <FieldHint>
                    {formData.hasMultipleRooms === true
                      ? 'Crearemos 3 espacios en tu sede principal. Podés agregar o editar desde el panel.'
                      : formData.hasMultipleRooms === false
                        ? 'Cada sede tendrá un único espacio de atención.'
                        : 'Indicá si dentro de una misma sede existen varios consultorios o salones que se puedan reservar por separado.'}
                  </FieldHint>
                </FieldWrapper>
              )}

              <SectionFooter missing={hint2} />
            </SectionCard>

            {/* ─── Sección 3: Equipo (solo para empresas) ─────────── */}
            <SectionCard ref={section3Ref} number={3} title="¿Cómo es tu equipo?" visible={showSection3}>

              <FieldWrapper>
                <FieldLabel required id="label-ownerIsProfessional">¿También vas a atender clientes personalmente?</FieldLabel>
                <ToggleGroup
                  name="ownerIsProfessional"
                  value={formData.ownerIsProfessional === null ? '' : String(formData.ownerIsProfessional)}
                  options={[
                    { value: 'true',  label: 'Sí, yo también atiendo' },
                    { value: 'false', label: 'No, solo administro' },
                  ]}
                  onChange={(name, val) => handleChange(name, val === 'true')}
                />
                {formData.ownerIsProfessional === true && (
                  <FieldHint>Te crearemos un perfil profesional para que aparezcas en el calendario de turnos.</FieldHint>
                )}
                {formData.ownerIsProfessional === false && (
                  <FieldHint>Solo administrarás el panel. Podés crear un perfil profesional más adelante desde la configuración.</FieldHint>
                )}
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel required id="label-worksAlone">
                  {formData.ownerIsProfessional === false
                    ? '¿Tu empresa tiene empleados o socios que presten los servicios?'
                    : '¿Sos el único profesional o hay un equipo?'}
                </FieldLabel>
                <ToggleGroup
                  name="worksAlone"
                  value={formData.worksAlone === null ? '' : String(formData.worksAlone)}
                  options={
                    formData.ownerIsProfessional === false
                      ? [
                          { value: 'false', label: 'Sí, tengo empleados o socios' },
                          { value: 'true',  label: 'No, trabajo solo (sin empleados)' },
                        ]
                      : [
                          { value: 'true',  label: 'Solo yo' },
                          { value: 'false', label: 'Con empleados o socios' },
                        ]
                  }
                  onChange={(name, val) => handleChange(name, val === 'true')}
                />
                <FieldHint>
                  {formData.worksAlone === false
                    ? 'Podrás invitar profesionales desde el panel una vez creada la empresa.'
                    : formData.worksAlone === true && formData.ownerIsProfessional === false
                      ? 'Una empresa sin empleados aún puede crecer. Podrás agregar profesionales cuando quieras.'
                      : null}
                </FieldHint>
              </FieldWrapper>

              <SectionFooter missing={hint3} />
            </SectionCard>

            {/* ─── Sección 4: Turnos ───────────────────────────────── */}
            <SectionCard ref={section4Ref} number={isProfessional ? 3 : 4} title="¿Cómo son tus turnos?" visible={showSection4}>

              <FieldWrapper>
                <FieldLabel required htmlFor="defaultSlotMinutes">Duración estándar de cada turno</FieldLabel>
                <StyledSelect
                  name="defaultSlotMinutes"
                  value={formData.defaultSlotMinutes}
                  placeholder="Seleccioná una duración"
                  options={[
                    { value: '15',  label: '15 minutos' },
                    { value: '20',  label: '20 minutos' },
                    { value: '30',  label: '30 minutos' },
                    { value: '45',  label: '45 minutos (consulta estándar)' },
                    { value: '50',  label: '50 minutos' },
                    { value: '60',  label: '60 minutos (1 hora)' },
                    { value: '90',  label: '90 minutos (1 h 30 min)' },
                    { value: '120', label: '2 horas' },
                  ]}
                  onChange={handleChange}
                />
                <FieldHint>Se puede ajustar por servicio o profesional después.</FieldHint>
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel required id="label-clientsPerAppointment">
                  {isProfessional ? '¿Atendés de a uno o hacés sesiones grupales?' : '¿Cuántos clientes asisten a cada turno?'}
                </FieldLabel>
                <ToggleGroup
                  name="clientsPerAppointment"
                  value={formData.clientsPerAppointment}
                  options={[
                    { value: 'ONE',      label: 'Un cliente' },
                    { value: 'MULTIPLE', label: 'Varios clientes' },
                    { value: 'BOTH',     label: 'Flexible (ambas)' },
                    // NONE solo aplica a empresas — un profesional independiente siempre tiene clientes externos
                    ...(!isProfessional ? [{ value: 'NONE', label: 'Sin clientes externos' }] : []),
                  ]}
                  onChange={handleChange}
                />
                <FieldHint>
                  {formData.clientsPerAppointment === 'ONE'      && 'Un cliente por turno, atención personalizada.'}
                  {formData.clientsPerAppointment === 'MULTIPLE' && 'Sesiones grupales o talleres con múltiples participantes.'}
                  {formData.clientsPerAppointment === 'BOTH'     && 'Algunos servicios son individuales y otros grupales. Se configura por servicio.'}
                  {formData.clientsPerAppointment === 'NONE'     && 'Empresa cerrada, uso interno o alquiler de espacio sin clientes externos.'}
                </FieldHint>
              </FieldWrapper>

              {!isProfessional && (
              <FieldWrapper>
                <FieldLabel required id="label-professionalsPerAppointment">
                  {formData.clientsPerAppointment === 'NONE'
                    ? '¿Se asigna algún profesional a los turnos?'
                    : '¿Cuántos profesionales participan en cada turno?'}
                </FieldLabel>
                {formData.clientsPerAppointment === 'NONE' && (
                  <FieldHint>Como no hay clientes externos, lo más común es no asignar un profesional (alquiler de espacio puro) o tener uno de soporte.</FieldHint>
                )}
                <ToggleGroup
                  name="professionalsPerAppointment"
                  value={formData.professionalsPerAppointment}
                  options={[
                    { value: 'ONE_OR_MORE', label: 'Al menos uno' },
                    { value: 'ONE',         label: 'Exactamente uno' },
                    { value: 'MULTIPLE',    label: 'Dos o más' },
                    { value: 'ZERO_OR_ONE', label: 'Depende del servicio' },
                    { value: 'ANY',         label: 'Sin cantidad fija' },
                    { value: 'NONE',        label: 'Sin profesional asignado' },
                  ]}
                  onChange={handleChange}
                />
                <FieldHint>
                  {formData.professionalsPerAppointment === 'ONE_OR_MORE' && 'Siempre hay al menos un profesional. Sin límite superior. Es la opción más común.'}
                  {formData.professionalsPerAppointment === 'ONE'         && 'El turno requiere exactamente un profesional, ni más ni menos.'}
                  {formData.professionalsPerAppointment === 'MULTIPLE'    && 'El turno requiere dos o más profesionales trabajando en conjunto.'}
                  {formData.professionalsPerAppointment === 'ZERO_OR_ONE' && 'Algunos servicios requieren profesional asignado y otros no. Ej: clases guiadas con instructor vs. acceso libre al espacio.'}
                  {formData.professionalsPerAppointment === 'ANY'         && 'Sin restricción de cantidad: puede haber desde ninguno hasta varios según el caso.'}
                  {formData.professionalsPerAppointment === 'NONE'        && 'Los turnos no tienen profesional asignado. Ideal para alquiler de espacios o uso autónomo.'}
                </FieldHint>
              </FieldWrapper>
              )}

              <SectionFooter missing={hint4} />
            </SectionCard>

            {/* ─── Sección 5: Preferencias ─────────────────────────── */}
            <SectionCard ref={section5Ref} number={isProfessional ? 4 : 5} title="Preferencias de reserva" visible={showSection5}>

              <FieldWrapper>
                <FieldLabel htmlFor="minHoursBeforeBooking">¿Cuánto tiempo antes del turno debe reservar un cliente?</FieldLabel>
                <StyledSelect
                  name="minHoursBeforeBooking"
                  value={formData.minHoursBeforeBooking}
                  placeholder="Seleccioná"
                  options={[
                    { value: '0',   label: 'Sin mínimo (reservan en el momento)' },
                    { value: '1',   label: 'Al menos 1 hora antes' },
                    { value: '3',   label: 'Al menos 3 horas antes' },
                    { value: '12',  label: 'Al menos 12 horas antes' },
                    { value: '24',  label: 'Al menos 24 horas antes (1 día) — recomendado' },
                    { value: '48',  label: 'Al menos 48 horas antes (2 días)' },
                    { value: '168', label: 'Al menos 1 semana antes' },
                  ]}
                  onChange={handleChange}
                />
                <FieldHint>
                  No se podrán reservar turnos con menos de ese tiempo de anticipación.
                  {formData.minHoursBeforeBooking === '0' && ' Los clientes pueden reservar hasta el momento mismo del turno.'}
                </FieldHint>
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel htmlFor="maxDaysBeforeBooking">¿Con cuánta anticipación máxima se puede reservar?</FieldLabel>
                <StyledSelect
                  name="maxDaysBeforeBooking"
                  value={formData.maxDaysBeforeBooking}
                  placeholder="Sin límite (por defecto)"
                  options={[
                    { value: '7',  label: 'Hasta 7 días (1 semana)' },
                    { value: '15', label: 'Hasta 15 días' },
                    { value: '30', label: 'Hasta 30 días (1 mes)' },
                    { value: '60', label: 'Hasta 60 días (2 meses)' },
                    { value: '90', label: 'Hasta 90 días (3 meses)' },
                  ]}
                  onChange={handleChange}
                />
                <FieldHint>
                  {formData.maxDaysBeforeBooking
                    ? `Los clientes no podrán reservar con más de ${formData.maxDaysBeforeBooking} días de anticipación.`
                    : 'Sin límite: los clientes pueden reservar con tanta anticipación como quieran.'}
                </FieldHint>
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel id="label-autoApproveBookings">¿Las reservas se confirman automáticamente?</FieldLabel>
                <ToggleGroup
                  name="autoApproveBookings"
                  value={String(formData.autoApproveBookings)}
                  options={[
                    { value: 'true',  label: 'Sí, confirmar automáticamente' },
                    { value: 'false', label: 'No, quiero aprobar cada reserva' },
                  ]}
                  onChange={(name, val) => handleChange(name, val === 'true')}
                />
                <FieldHint>
                  {formData.autoApproveBookings
                    ? 'Los clientes ven su turno confirmado de inmediato. Ideal para agendar fluido.'
                    : 'Cada reserva queda pendiente hasta que vos la aceptes. Mayor control.'}
                </FieldHint>
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel htmlFor="minHoursBeforeCancel">¿Hasta cuándo puede cancelar un cliente sin consecuencias?</FieldLabel>
                <StyledSelect
                  name="minHoursBeforeCancel"
                  value={formData.minHoursBeforeCancel}
                  placeholder="Seleccioná"
                  options={[
                    { value: '0',   label: 'En cualquier momento (sin penalización)' },
                    { value: '1',   label: 'Hasta 1 hora antes del turno' },
                    { value: '3',   label: 'Hasta 3 horas antes' },
                    { value: '12',  label: 'Hasta 12 horas antes' },
                    { value: '24',  label: 'Hasta 24 horas antes (recomendado)' },
                    { value: '48',  label: 'Hasta 48 horas antes (2 días)' },
                  ]}
                  onChange={handleChange}
                />
                <FieldHint>
                  Si cancela después de ese plazo, se registra como ausencia (strike) en su historial.
                </FieldHint>
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel id="label-maxStrikes">¿Cuántas ausencias o cancelaciones tardías se toleran?</FieldLabel>
                <ToggleGroup
                  name="maxStrikes"
                  value={formData.maxStrikes}
                  options={[
                    { value: '1',    label: '1 (tolerancia cero)' },
                    { value: '2',    label: '2' },
                    { value: '3',    label: '3 (recomendado)' },
                    { value: '5',    label: '5' },
                    { value: '9999', label: 'Sin límite' },
                  ]}
                  onChange={handleChange}
                />
                <FieldHint>
                  {formData.maxStrikes === '9999'
                    ? 'No se registran consecuencias por ausencias.'
                    : `Al superar ${formData.maxStrikes} ausencia${formData.maxStrikes === '1' ? '' : 's'}, los turnos de ese cliente pasan a revisión manual antes de confirmarse.`}
                </FieldHint>
              </FieldWrapper>

              <FieldWrapper>
                <FieldLabel id="label-allowEmergencyBooking">¿Aceptás reservas de urgencia fuera del tiempo mínimo?</FieldLabel>
                <ToggleGroup
                  name="allowEmergencyBooking"
                  value={String(formData.allowEmergencyBooking)}
                  options={[
                    { value: 'false', label: 'No, respeto el mínimo siempre' },
                    { value: 'true',  label: 'Sí, acepto urgencias' },
                  ]}
                  onChange={(name, val) => handleChange(name, val === 'true')}
                />
                <FieldHint>
                  {formData.allowEmergencyBooking
                    ? 'Permitís reservas de último momento aunque no cumplan el tiempo mínimo. Las revisás vos manualmente.'
                    : 'El sistema no aceptará reservas que no cumplan el tiempo mínimo de anticipación.'}
                </FieldHint>
              </FieldWrapper>

              {/* F2-2: Visibilidad de notas de profesionales */}
              {!isProfessional && (
                <FieldWrapper>
                  <FieldLabel id="label-ownerCanReadNotes">¿El dueño puede ver las notas de los profesionales sobre los clientes?</FieldLabel>
                  <ToggleGroup
                    name="ownerCanReadNotes"
                    value={String(formData.ownerCanReadNotes)}
                    options={[
                      { value: 'false', label: 'No, son privadas de cada profesional' },
                      { value: 'true',  label: 'Sí, el dueño puede verlas' },
                    ]}
                    onChange={(name, val) => handleChange(name, val === 'true')}
                  />
                  <FieldHint className="cs-field-hint--warning">
                     Esta decisión es permanente y no podrá modificarse después de crear tu empresa.
                    {formData.ownerCanReadNotes
                      ? ' Los profesionales verán un aviso de que el dueño puede leer sus notas. Si un profesional se va, sus notas quedan en tu empresa.'
                      : ' Cada profesional es el único que puede ver sus propias notas. Si un profesional se va, sus notas se van con él.'}
                    {['PSICOLOGIA', 'SALUD_GENERAL', 'KINESIOLOGIA', 'NUTRICION', 'ODONTOLOGIA'].includes(formData.category)
                      && ' Para tu rubro, la confidencialidad es esencial y está protegida por la Ley 25.326.'}
                  </FieldHint>
                </FieldWrapper>
              )}

            </SectionCard>

            {/* ─── Sección 6: Elegí tu plan ───────────────────────── */}
            {/* [UX-LOCK] Plan selection at END of wizard — D1 2026-04-19: IKEA effect + sunk cost commitment */}
            <SectionCard ref={section6Ref} number={isProfessional ? 5 : 6} title="Elegí tu plan" visible={showSection6}>
              <PlanSelectionStep
                value={selectedPlan}
                onSelect={setSelectedPlan}
              />
            </SectionCard>

            {/* ─── Sección 7: Guardar tarjeta (opcional) ──────────── */}
            {/* [UX-LOCK] Card capture AFTER plan — commitment consistency: owner already chose a plan (D2 2026-04-19) */}
            {/* Optional per D2 2026-04-19 — owners who skip pay manually via MP link when trial ends */}
            <SectionCard
              ref={section7Ref}
              number={isProfessional ? 6 : 7}
              title="Método de pago (opcional)"
              visible={showSection7}
            >
              <CardCaptureStep
                companyId={currentCompany?.companyId || null}
                planSelected={selectedPlan}
                planPrice={
                  selectedPlan === 'ESENCIAL' ? '$9.900'
                  : selectedPlan === 'ASISTENTE' ? '$29.900'
                  : selectedPlan === 'SECRETARIA' ? '$59.900'
                  : selectedPlan === 'OFICINA' ? '$99.900'
                  : null
                }
                onSkip={() => setShowCardStep(false)}
                onCaptureDone={() => {
                  // MP is about to redirect — we leave. On return, the mp_token useEffect handles it.
                }}
              />
            </SectionCard>

            {/* ─── Error de submit — R-A11Y-05: role="alert" announces error to AT on dynamic render (CS-05) */}
            {submitError && (
              <div className="cs-submit-error" role="alert">{submitError}</div>
            )}

            {/* ─── Botón de submit ─────────────────────────────────── */}
            {showSubmit && (
              <div ref={submitRef}>
                <button
                  type="submit"
                  disabled={loading || !!nameError}
                  className={`cs-submit-btn ${loading || nameError ? 'cs-submit-btn--disabled' : 'cs-submit-btn--ready'}`}
                >
                  {loading ? 'Configurando empresa...' : 'Finalizar configuración'}
                </button>
                <p className="cs-submit-note">
                  Podés modificar todos estos datos después desde el panel de administración.
                </p>
              </div>
            )}

          </form>
        </div>
      </div>
  );
};

export default CompanySetup;
