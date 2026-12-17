import React, { useState, useEffect, useRef, useCallback, useMemo } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import {
  Rocket, Pencil, MapPin, Monitor, Phone, Lock, Camera, Link2, MessageCircle,
  Building2, DoorOpen, User, Users, Megaphone, FileEdit, Mail, Globe, Inbox, Bell, Package,
  ArrowRight, Settings, CheckCircle, Trash2, Clock, Star,
} from 'lucide-react';
import { companyWallOwnerAPI } from '../services/api/companyWallOwnerAPI';
import { publicCompaniesAPI } from '../services/api/publicCompaniesAPI';
import { LoadingSpinnerBlock } from '../components/ui/LoadingSpinner';
import Skeleton, { SkeletonAvatar } from '../components/ui/Skeleton';
import RatingStars from '../components/rating/RatingStars';
import { getBranchRatingSummary, getBranchesSummaryBatch, getCompanyRatings } from '../services/api/ratingAPI';
import { getCompanyTopReviews } from '../services/api/reviewsAPI';
import { getOrCreateChatRoom } from '../services/api/chatAPI';
import { showToast } from '../utils/showToast';
import { showConfirm } from '../utils/showConfirm';
import { useAuth } from '../state/AuthContext';
import JoinWaitlistModal from '../components/waitlist/JoinWaitlistModal';
import BlockedClientBanner from '../components/client/BlockedClientBanner';
import './CompanyPublicProfile.css';
// C import removed — all colors now use CSS design tokens via var(--color-*)
import { useAIScreenContext } from '../hooks/useAIScreenContext';

// ── BranchRatingBadge ──────────────────────────────────────────────────────────
// Acepta `summary` como prop (cargado en batch por el padre) para evitar N+1.
// Fallback: si no se pasa summary, lo fetcha individualmente (compatibilidad).

const BranchRatingBadge = ({ branchId, summary: summaryProp }) => {
  const [summary, setSummary] = React.useState(summaryProp ?? null);
  React.useEffect(() => {
    if (summaryProp !== undefined) { setSummary(summaryProp); return; }
    let cancelled = false;
    getBranchRatingSummary(branchId)
      .then(d => { if (!cancelled) setSummary(d); })
      .catch(() => {});
    return () => { cancelled = true; };
  }, [branchId, summaryProp]);
  if (!summary || summary.totalCount === 0) return null;
  return (
    <div className="cpp-rating-badge-row">
      {summary.hasEnoughRatings && summary.branchAverage != null ? (
        <>
          <RatingStars value={summary.branchAverage} size={14} />
          <span className="cpp-rating-badge-score">
            {summary.branchAverage.toFixed(1)} ({summary.totalCount})
          </span>
        </>
      ) : (
        <span className="cpp-rating-badge-new">
          Nuevo
        </span>
      )}
    </div>
  );
};

// ── utilidades ────────────────────────────────────────────────────────────────

function timeAgo(dateStr) {
  if (!dateStr) return '';
  const diff = Date.now() - new Date(dateStr).getTime();
  const m = Math.floor(diff / 60000);
  if (m < 1) return 'ahora';
  if (m < 60) return `hace ${m} min`;
  const h = Math.floor(m / 60);
  if (h < 24) return `hace ${h} h`;
  const d = Math.floor(h / 24);
  if (d < 7) return `hace ${d} d`;
  return new Date(dateStr).toLocaleDateString('es-AR', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** Combina FAQs propias y presets públicos; orden: vistas desc, luego orden de exhibición / clave. */
function mergePublicFaqs(customFaqs, presetFaqs) {
  const custom = (customFaqs || []).map((f) => ({
    kind: 'custom',
    rowKey: `c-${f.id}`,
    id: f.id,
    question: f.question,
    answer: f.answer,
    viewCount: Number(f.viewCount) || 0,
    displayOrder: f.displayOrder ?? 0,
  }));
  const presets = (presetFaqs || []).map((p) => ({
    kind: 'preset',
    rowKey: `p-${p.presetKey}`,
    presetKey: p.presetKey,
    question: p.question,
    answer: p.answer,
    viewCount: Number(p.viewCount) || 0,
    displayOrder: 0,
  }));
  const all = [...custom, ...presets];
  all.sort((a, b) => {
    const d = (b.viewCount || 0) - (a.viewCount || 0);
    if (d !== 0) return d;
    if (a.kind === 'custom' && b.kind === 'custom')
      return (a.displayOrder ?? 0) - (b.displayOrder ?? 0);
    if (a.kind === 'preset' && b.kind === 'preset')
      return String(a.presetKey).localeCompare(String(b.presetKey));
    return a.kind === 'custom' ? -1 : 1;
  });
  return all;
}

const GRADIENT = 'linear-gradient(135deg, var(--color-text) 0%, var(--color-text-secondary) 100%)';

// ── WhatsApp helpers ──────────────────────────────────────────────────────────

/**
 * Normaliza un teléfono para wa.me:
 * - Elimina todo lo que no sea dígito o +
 * - Si empieza con +, usa los dígitos tal cual (quita el +)
 * - Si no empieza con +, usa los dígitos tal cual (wa.me resuelve el país desde el dispositivo del usuario)
 * - Devuelve null si el resultado tiene menos de 7 dígitos
 */
function formatPhoneForWhatsApp(phone) {
  if (!phone) return null;
  const digits = phone.replace(/[^\d+]/g, '');
  if (!digits) return null;

  const raw = digits.replace(/^\+/, '');
  return raw.length >= 7 ? raw : null;
}

function buildWhatsAppUrl(phone, companyName) {
  const formatted = formatPhoneForWhatsApp(phone);
  if (!formatted) return null;
  const text = encodeURIComponent(`Hola, los contacto desde VINDA`);
  return `https://wa.me/${formatted}?text=${text}`;
}

// ─── Banner post-WhatsApp (usuarios sin cuenta) ───────────────────────────────
const WA_BANNER_SESSION_KEY = 'vinda_wa_banner_shown';

const WhatsAppPostClickBanner = ({ onClose }) => (
  <div className="cpp-wa-banner">
    <style>{`@keyframes vinda-slide-up { from { opacity:0; transform:translateX(-50%) translateY(16px); } to { opacity:1; transform:translateX(-50%) translateY(0); } }`}</style>
    <span className="cpp-wa-banner__icon"></span>
    <div className="cpp-wa-banner__body">
      <div className="cpp-wa-banner__title">
        Reservá directo la próxima vez
      </div>
      <div className="cpp-wa-banner__text">
        <a href="/register" className="cpp-wa-banner__link">
          Creá tu cuenta gratis
        </a>
        {' '}y gestioná todos tus turnos en un lugar.
      </div>
    </div>
    <button
      onClick={onClose}
      className="cpp-wa-banner__close"
      aria-label="Cerrar"
    >

    </button>
  </div>
);

// ── componente principal ──────────────────────────────────────────────────────

const CompanyPublicProfile = () => {
  const { id } = useParams();
  const navigate = useNavigate();
  const { isAuthenticated, currentCompany, currentRole, isClient } = useAuth();

  const isOwner =
    isAuthenticated &&
    currentRole === 'OWNER' &&
    Number(currentCompany?.companyId) === Number(id);

  // company data
  const [company, setCompany] = useState(null);
  useAIScreenContext({ screen: 'company', companyId: id, companyName: company?.name });
  const [loading, setLoading] = useState(true);

  // updates: owner ve todos (borradores + publicados), público solo publicados
  const [allUpdates, setAllUpdates] = useState([]);

  // tabs: novedades | equipo | servicios | sucursales
  const [activeTab, setActiveTab] = useState('novedades');

  // "create post" box
  const [createOpen, setCreateOpen] = useState(false);
  const [createForm, setCreateForm] = useState({ title: '', content: '', imageUrl: '', ctaLabel: '', ctaType: '', ctaUrl: '' });
  const [createErrors, setCreateErrors] = useState({});
  const [createSaving, setCreateSaving] = useState(false);
  const createRef = useRef(null);

  // editar post inline
  const [editingPostId, setEditingPostId] = useState(null);
  const [editForm, setEditForm] = useState({ title: '', content: '', imageUrl: '', ctaLabel: '', ctaType: '', ctaUrl: '' });
  const [editSaving, setEditSaving] = useState(false);

  // publicar / eliminar
  const [publishingId, setPublishingId] = useState(null);
  const [deletingId, setDeletingId] = useState(null);

  // Selector de sucursal para "Contactar" cuando no hay defaultBranch
  const [showBranchPicker, setShowBranchPicker] = useState(false);
  const [contactLoading, setContactLoading] = useState(false);

  const handleContactar = async (branchId) => {
    if (!isAuthenticated) {
      navigate('/login');
      return;
    }
    setContactLoading(true);
    setShowBranchPicker(false);
    try {
      const room = await getOrCreateChatRoom(branchId);
      navigate('/chat', { state: { openRoomId: room.id } });
    } catch (err) {
      const status = err?.response?.status ?? err?.status;
      if (status === 401) {
        navigate('/login');
      } else if (status === 400) {
        showToast('El chat no está disponible en esta empresa.', 'error');
      } else {
        showToast('No se pudo iniciar el chat. Intentá de nuevo.', 'error');
      }
    } finally {
      setContactLoading(false);
    }
  };

  const handleContactarClick = () => {
    if (!company?.branches?.length) return;
    if (!isAuthenticated) {
      navigate('/login');
      return;
    }
    const defaultBranchId = company.defaultBranchId;
    if (defaultBranchId) {
      handleContactar(defaultBranchId);
    } else if (company.branches.length === 1) {
      handleContactar(company.branches[0].id);
    } else {
      setShowBranchPicker(true);
    }
  };

  // panel editar perfil
  const [showEditProfile, setShowEditProfile] = useState(false);
  const [profileForm, setProfileForm] = useState({
    description: '', websiteUrl: '', phone: '',
    contactEmail: '', profilePictureUrl: '', coverPictureUrl: '',
  });
  const [profileSaving, setProfileSaving] = useState(false);

  // Batch de ratings de sucursales — evita N+1 requests en BranchRatingBadge
  const [branchRatings, setBranchRatings] = useState({});

  // Social proof: bookings this week per branch (branchId → count)
  const [socialProof, setSocialProof] = useState({});

  // Planes de créditos (público)
  const [plans, setPlans] = useState([]);

  // modal lista de espera
  const [waitlistModal, setWaitlistModal] = useState(null); // { service, professionals }

  // banner WhatsApp post-click (solo usuarios sin cuenta, una vez por sesión)
  const [showWaBanner, setShowWaBanner] = useState(false);

  const handleWhatsAppClick = () => {
    if (!isAuthenticated) {
      const alreadyShown = sessionStorage.getItem(WA_BANNER_SESSION_KEY);
      if (!alreadyShown) {
        sessionStorage.setItem(WA_BANNER_SESSION_KEY, '1');
        setShowWaBanner(true);
      }
    }
  };

  const dismissWaBanner = () => setShowWaBanner(false);

  // expand/collapse body de post largo
  const [expanded, setExpanded] = useState({});

  // Sticky CTA bar (desktop) — shown after scrolling past the header section
  const [showStickyBar, setShowStickyBar] = useState(false);
  useEffect(() => {
    const handleScroll = () => {
      setShowStickyBar(window.scrollY > 320);
    };
    window.addEventListener('scroll', handleScroll, { passive: true });
    return () => window.removeEventListener('scroll', handleScroll);
  }, []);

  const mergedPublicFaqs = useMemo(
    () => mergePublicFaqs(company?.faqs, company?.presetFaqs),
    [company],
  );

  // ── carga ──────────────────────────────────────────────────────────────────

  const loadData = useCallback(async () => {
    try {
      setLoading(true);
      const data = await publicCompaniesAPI.getById(id);
      setCompany(data);

      // Cargar ratings de todas las sucursales en una sola llamada (fix N+1 #15)
      if (data.branches?.length > 0) {
        const ids = data.branches.map(b => b.id);
        getBranchesSummaryBatch(ids).then(setBranchRatings).catch(() => {});

        // Social proof: load booking counts for all active branches (fire-and-forget)
        ids.forEach(bid => {
          fetch(`/api/public/social-proof/branch/${bid}/bookings-this-week`)
            .then(r => r.ok ? r.json() : null)
            .then(d => {
              if (d && typeof d.bookingsThisWeek === 'number') {
                setSocialProof(prev => ({ ...prev, [bid]: d.bookingsThisWeek }));
              }
            })
            .catch(() => {});
        });
      }

      // Prefill edit profile form con datos actuales
      setProfileForm({
        description:       data.description       || '',
        websiteUrl:        data.websiteUrl        || '',
        phone:             data.phone             || '',
        contactEmail:      data.contactEmail      || '',
        profilePictureUrl: data.profilePictureUrl || '',
        coverPictureUrl:   data.coverPictureUrl   || '',
      });

      if (isOwner) {
        // owner: carga todos los updates (borradores + publicados)
        const ownerData = await companyWallOwnerAPI.listUpdates(id);
        setAllUpdates(ownerData || []);
      } else {
        setAllUpdates(data.updates || []);
      }

      publicCompaniesAPI.getPlans(id).then(setPlans).catch(() => setPlans([]));
    } catch {
      showToast('Error al cargar el perfil', 'error');
      navigate('/companies');
    } finally {
      setLoading(false);
    }
  }, [id, isOwner, navigate]);

  useEffect(() => { loadData(); }, [loadData]);

  // ── helpers: create post ───────────────────────────────────────────────────

  const validateCreate = () => {
    const e = {};
    if (!createForm.title.trim()) e.title = 'Requerido';
    else if (createForm.title.length > 255) e.title = 'Máximo 255 caracteres';
    if (!createForm.content.trim()) e.content = 'Requerido';
    setCreateErrors(e);
    return !Object.keys(e).length;
  };

  const handleCreateDraft = async () => {
    if (!validateCreate()) return;
    setCreateSaving(true);
    try {
      const created = await companyWallOwnerAPI.createUpdate(id, createForm);
      setAllUpdates((prev) => [created, ...prev]);
      setCreateForm({ title: '', content: '', imageUrl: '', ctaLabel: '', ctaType: '', ctaUrl: '' });
      setCreateOpen(false);
      showToast('Borrador guardado', 'success');
    } catch { showToast('Error al guardar', 'error'); }
    finally { setCreateSaving(false); }
  };

  const handleCreatePublish = async () => {
    if (!validateCreate()) return;
    setCreateSaving(true);
    try {
      const created = await companyWallOwnerAPI.createUpdate(id, createForm);
      const published = await companyWallOwnerAPI.publishUpdate(id, created.id);
      setAllUpdates((prev) => [published, ...prev]);
      setCreateForm({ title: '', content: '', imageUrl: '', ctaLabel: '', ctaType: '', ctaUrl: '' });
      setCreateOpen(false);
      showToast(' Novedad publicada. Tus seguidores serán notificados.', 'success');
    } catch { showToast('Error al publicar', 'error'); }
    finally { setCreateSaving(false); }
  };

  // ── helpers: editar / publicar / eliminar post ─────────────────────────────

  const startEditPost = (u) => {
    setEditingPostId(u.id);
    setEditForm({ title: u.title, content: u.content, imageUrl: u.imageUrl || '', ctaLabel: u.ctaLabel || '', ctaType: u.ctaType || '', ctaUrl: u.ctaUrl || '' });
  };

  const cancelEditPost = () => { setEditingPostId(null); };

  const saveEditPost = async (postId) => {
    setEditSaving(true);
    try {
      const updated = await companyWallOwnerAPI.editUpdate(id, postId, editForm);
      setAllUpdates((prev) => prev.map((u) => (u.id === postId ? updated : u)));
      setEditingPostId(null);
      showToast('Novedad actualizada', 'success');
    } catch { showToast('Error al guardar', 'error'); }
    finally { setEditSaving(false); }
  };

  const handlePublish = async (postId) => {
    setPublishingId(postId);
    try {
      const published = await companyWallOwnerAPI.publishUpdate(id, postId);
      setAllUpdates((prev) => prev.map((u) => (u.id === postId ? published : u)));
      showToast(' Novedad publicada', 'success');
    } catch { showToast('Error al publicar', 'error'); }
    finally { setPublishingId(null); }
  };

  const handleDelete = async (postId) => {
    if (!await showConfirm('¿Eliminar esta novedad? No se puede deshacer.', { title: 'Eliminar novedad', confirmText: 'Eliminar', danger: true })) return;
    setDeletingId(postId);
    try {
      await companyWallOwnerAPI.deleteUpdate(id, postId);
      setAllUpdates((prev) => prev.filter((u) => u.id !== postId));
      if (editingPostId === postId) setEditingPostId(null);
      showToast('Novedad eliminada', 'success');
    } catch { showToast('Error al eliminar', 'error'); }
    finally { setDeletingId(null); }
  };

  // ── helpers: editar perfil ─────────────────────────────────────────────────

  const handleSaveProfile = async (e) => {
    e.preventDefault();
    setProfileSaving(true);
    try {
      await companyWallOwnerAPI.updateProfile(id, profileForm);
      // Actualizar company local con los nuevos datos
      setCompany((c) => ({ ...c, ...profileForm }));
      setShowEditProfile(false);
      showToast('Perfil actualizado', 'success');
    } catch { showToast('Error al guardar el perfil', 'error'); }
    finally { setProfileSaving(false); }
  };

  // ── early returns ──────────────────────────────────────────────────────────

  if (loading) return (
    <div className="cpp-loading-wrapper" aria-busy="true" aria-label="Cargando perfil">
      {/* Header skeleton */}
      <div className="cpp-loading-header">
        <SkeletonAvatar size={72} />
        <div className="cpp-loading-header__body">
          <Skeleton width="60%" height="1.5rem" style={{ marginBottom: '0.5rem' }} />
          <Skeleton width="40%" height="1rem" />
        </div>
      </div>
      {/* Description skeleton */}
      <Skeleton count={3} height="0.875rem" style={{ marginBottom: '1.5rem' }} />
      {/* Cards skeleton */}
      <div className="cpp-loading-cards">
        {Array.from({ length: 4 }, (_, i) => (
          <Skeleton key={i} height="100px" borderRadius="8px" />
        ))}
      </div>
    </div>
  );
  if (!company) return null;

  const totalBranches  = company.branches?.length || 0;
  const totalRooms     = company.branches?.reduce((s, b) => s + (b.rooms?.length || 0), 0) || 0;
  const publishedCount = isOwner ? allUpdates.filter((u) => u.isPublished).length : allUpdates.length;
  const draftCount     = isOwner ? allUpdates.filter((u) => !u.isPublished).length : 0;
  const initials       = company.name?.charAt(0)?.toUpperCase() || '?';
  const team           = company.team || [];
  const services       = company.services || [];
  const followerCount  = company.followerCount ?? 0;

  const handleShare = () => {
    const url = window.location.href;
    if (navigator.share) {
      navigator.share({ title: company.name, url }).catch(() => {});
    } else {
      navigator.clipboard.writeText(url).then(() => showToast('Enlace copiado al portapapeles', 'success'));
    }
  };

  // ── sub-componentes ────────────────────────────────────────────────────────

  /** Botón fantasma para overlay de owner */
  const OverlayBtn = ({ onClick, children }) => (
    <button onClick={onClick} className="cpp-overlay-btn">{children}</button>
  );

  /** Badge de estado para posts del owner */
  const DraftBadge = () => (
    <span className="cpp-draft-badge">Borrador · Solo vos</span>
  );

  /** Tarjeta de novedad */
  const PostCard = ({ u }) => {
    const isEditing = editingPostId === u.id;
    const PREVIEW = 200;
    const isLong = (u.content || '').length > PREVIEW;
    const isExp = expanded[u.id];

    return (
      <article className={`cpp-post-card${!isOwner && !u.isPublished ? ' cpp-post-card--draft' : ''}`}>
        {/* Imagen del post */}
        {!isEditing && u.imageUrl && (
          <img src={u.imageUrl} alt={u.title} className="cpp-post-card__image" />
        )}

        <div className="cpp-post-card__body">
          {/* Cabecera: avatar empresa + nombre + tiempo + draft badge */}
          {!isEditing && (
            <div className="cpp-post-card__header">
              <div className="cpp-post-card__avatar"
                style={company.profilePictureUrl ? { background: `url(${company.profilePictureUrl}) center/cover no-repeat` } : {}}>
                {!company.profilePictureUrl && initials}
              </div>
              <div className="cpp-post-card__meta">
                <div className="cpp-post-card__meta-row">
                  <span className="cpp-post-card__company-name">{company.name}</span>
                  {isOwner && !u.isPublished && <DraftBadge />}
                </div>
                <div className="cpp-post-card__time">
                  {u.isPublished ? timeAgo(u.publishedAt) : timeAgo(u.createdAt)}
                </div>
              </div>

              {/* Menú de acciones owner */}
              {isOwner && (
                <div className="cpp-post-card__actions">
                  {!u.isPublished && (
                    <button onClick={() => handlePublish(u.id)} disabled={!!publishingId}
                      className="cpp-post-card__btn-publish">
                      {publishingId === u.id ? '…' : <><Rocket className="vinda-icon" size={14} /> Publicar</>}
                    </button>
                  )}
                  <button onClick={() => startEditPost(u)} className="cpp-post-card__btn-icon">
                    <Pencil className="vinda-icon" size={14} />
                  </button>
                  <button onClick={() => handleDelete(u.id)} disabled={deletingId === u.id}
                    className="cpp-post-card__btn-icon cpp-post-card__btn-icon--danger">
                    {deletingId === u.id ? '…' : <Trash2 className="vinda-icon" size={14} />}
                  </button>
                </div>
              )}
            </div>
          )}

          {/* Vista de edición inline */}
          {isEditing ? (
            <div className="cpp-edit-form">
              <input value={editForm.title}
                onChange={(e) => setEditForm((f) => ({ ...f, title: e.target.value }))}
                placeholder="Título"
                className="cpp-edit-form__input" />
              <textarea value={editForm.content} rows={4}
                onChange={(e) => setEditForm((f) => ({ ...f, content: e.target.value }))}
                placeholder="Contenido…"
                className="cpp-edit-form__textarea" />
              <input value={editForm.imageUrl}
                onChange={(e) => setEditForm((f) => ({ ...f, imageUrl: e.target.value }))}
                placeholder="URL de imagen (opcional)"
                className="cpp-edit-form__input-sm" />
              {editForm.imageUrl && (
                <img src={editForm.imageUrl} alt="preview"
                  className="cpp-edit-form__preview"
                  onError={(e) => { e.currentTarget.style.display = 'none'; }} />
              )}
              <div className="cpp-edit-form__cta-section">
                <div className="cpp-edit-form__cta-label">Botón de acción</div>
                <input value={editForm.ctaLabel || ''} onChange={(e) => setEditForm((f) => ({ ...f, ctaLabel: e.target.value }))}
                  placeholder="Texto del botón" className="cpp-edit-form__cta-input" />
                <select value={editForm.ctaType || ''} onChange={(e) => setEditForm((f) => ({ ...f, ctaType: e.target.value || '' }))}
                  className="cpp-edit-form__cta-input">
                  <option value="">Sin destino</option>
                  <option value="BOOKING">Reservar turno</option>
                  <option value="SERVICES">Ver servicios</option>
                  <option value="CUSTOM_URL">URL personalizada</option>
                </select>
                {(editForm.ctaType === 'CUSTOM_URL') && (
                  <input value={editForm.ctaUrl || ''} onChange={(e) => setEditForm((f) => ({ ...f, ctaUrl: e.target.value }))}
                    placeholder="https://…" type="url" className="cpp-edit-form__cta-input" />
                )}
              </div>
              <div className="cpp-edit-form__actions">
                <button onClick={() => saveEditPost(u.id)} disabled={editSaving}
                  className="cpp-edit-form__btn-save">
                  {editSaving ? 'Guardando…' : 'Guardar'}
                </button>
                <button onClick={cancelEditPost} className="cpp-edit-form__btn-cancel">
                  Cancelar
                </button>
              </div>
            </div>
          ) : (
            <>
              {/* Título */}
              <h3 className="cpp-post-card__title">{u.title}</h3>
              {/* Contenido */}
              <p className="cpp-post-card__content">
                {isLong && !isExp ? (u.content || '').slice(0, PREVIEW) + '…' : (u.content || '')}
              </p>
              {isLong && (
                <button onClick={() => setExpanded((p) => ({ ...p, [u.id]: !p[u.id] }))}
                  className="cpp-post-card__read-more">
                  {isExp ? 'Ver menos ↑' : 'Ver más ↓'}
                </button>
              )}
              {!isEditing && u.ctaLabel && (
                <div className="cpp-post-card__cta-wrap">
                  {u.ctaType === 'CUSTOM_URL' && u.ctaUrl ? (
                    <a href={u.ctaUrl} target="_blank" rel="noopener noreferrer"
                      className="cpp-post-card__cta-link">
                      {u.ctaLabel}
                    </a>
                  ) : u.ctaType === 'BOOKING' ? (
                    <button type="button" onClick={() => navigate('/search')}
                      className="cpp-post-card__cta-btn">
                      {u.ctaLabel}
                    </button>
                  ) : u.ctaType === 'SERVICES' ? (
                    <button type="button" onClick={() => setActiveTab('servicios')}
                      className="cpp-post-card__cta-btn">
                      {u.ctaLabel}
                    </button>
                  ) : (
                    <button type="button" onClick={() => navigate(`/company/${id}`)}
                      className="cpp-post-card__cta-btn">
                      {u.ctaLabel}
                    </button>
                  )}
                </div>
              )}
            </>
          )}
        </div>
      </article>
    );
  };

  /** Sidebar branch card */
  const BranchMini = ({ branch }) => (
    <div className="cpp-branch-mini">
      <div className="cpp-branch-mini__name">{branch.name}</div>
      {!branch.isVirtual && branch.address && <div className="cpp-branch-mini__address"><MapPin className="vinda-icon" size={12} /> {branch.address}</div>}
      {branch.isVirtual && <div className="cpp-branch-mini__address"><Monitor className="vinda-icon" size={12} /> Virtual</div>}
      {branch.rooms?.length > 0 && <div className="cpp-branch-mini__rooms">{branch.rooms.length} espacio{branch.rooms.length > 1 ? 's' : ''}</div>}
    </div>
  );

  const BranchCard = ({ branch }) => {
    const weekCount = socialProof[branch.id];
    const showSocialProof = typeof weekCount === 'number' && weekCount >= 3;
    return (
    <div className="cpp-branch-card">
      <div className="cpp-branch-card__name">{branch.name}</div>
      <BranchRatingBadge branchId={branch.id} summary={branchRatings[branch.id]} />
      {showSocialProof && (
        <div className="cpp-branch-card__social-proof">
          <span className="cpp-branch-card__social-proof-icon"></span>
          {weekCount} {weekCount === 1 ? 'persona reservó' : 'personas reservaron'} esta semana
        </div>
      )}
      {!branch.isVirtual && branch.address && <div className="cpp-branch-card__address"><MapPin className="vinda-icon" size={12} /> {branch.address}</div>}
      {branch.isVirtual && <div className="cpp-branch-card__address"><Monitor className="vinda-icon" size={12} /> Atención Virtual</div>}
      {branch.phone && <div className="cpp-branch-card__phone"><Phone className="vinda-icon" size={12} /> {branch.phone}</div>}
      {branch.rooms?.length > 0 && (
        <div className="cpp-branch-card__rooms">
          <div className="cpp-branch-card__rooms-label">Espacios disponibles</div>
          {branch.rooms.map((room) => (
            <div key={room.id} className="cpp-branch-card__room-row">
              <div>
                <div className="cpp-branch-card__room-name">{room.name}</div>
                {room.description && <div className="cpp-branch-card__room-desc">{room.description}</div>}
              </div>
              <button
                onClick={() => navigate(`/client/companies/${id}/branches/${branch.id}/rooms/${room.id}/select-slot`, { state: { company, branch, room } })}
                className="cpp-branch-card__book-btn">
                Sacar turno en sucursal
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
    );
  };

  /** Tarjeta de profesional en el muro */
  const TeamCard = ({ member }) => {
    const avatarInitials = member.displayName?.charAt(0)?.toUpperCase() || '?';
    return (
      <div className="cpp-team-card">
        <div className="cpp-team-card__avatar"
          style={member.avatarUrl ? { background: `url(${member.avatarUrl}) center/cover no-repeat` } : {}}>
          {!member.avatarUrl && avatarInitials}
        </div>
        <div className="cpp-team-card__info">
          <div className="cpp-team-card__name">{member.displayName}</div>
          {member.bioSnippet && (
            <div className="cpp-team-card__bio">{member.bioSnippet}</div>
          )}
        </div>
        {member.serviceNames?.length > 0 && (
          <div className="cpp-team-card__services">
            {member.serviceNames.slice(0, 3).map((svc, i) => (
              <span key={i} className="cpp-team-card__service-tag">{svc}</span>
            ))}
            {member.serviceNames.length > 3 && (
              <span className="cpp-team-card__service-more">
                +{member.serviceNames.length - 3} más
              </span>
            )}
          </div>
        )}
        {!isOwner && (
          <button
            onClick={() => navigate(`/reservar/${id}`, { state: { preferredProfessionalId: member.id } })}
            className="cpp-team-card__book-btn"
          >
            Reservar con {member.displayName}
          </button>
        )}
      </div>
    );
  };

  /** Tarjeta de servicio */
  const ServiceCard = ({ svc }) => {
    const hasPrice = svc.price != null && Number(svc.price) > 0;
    return (
      <div className="cpp-service-card">
        <div className="cpp-service-card__body">
          <div className="cpp-service-card__name">{svc.name}</div>
          {svc.description && (
            <div className="cpp-service-card__desc">{svc.description}</div>
          )}
          <div className="cpp-service-card__meta">
            {svc.durationMinutes && (
              <span className="cpp-service-card__duration">
                <Clock className="vinda-icon" size={14} /> {svc.durationMinutes} min
              </span>
            )}
          </div>
        </div>
        <div className="cpp-service-card__price-col">
          {hasPrice ? (
            <div className="cpp-service-card__price">
              {svc.currency || 'ARS'} {Number(svc.price).toLocaleString('es-AR')}
            </div>
          ) : (
            <div className="cpp-service-card__price-consult">Consultar</div>
          )}
          {!isOwner && (
            <div className="cpp-service-card__actions">
              <button
                onClick={() => setActiveTab('sucursales')}
                className="cpp-service-card__book-btn"
              >
                Reservar <ArrowRight className="vinda-icon" size={14} />
              </button>
              {isAuthenticated && (
                <button
                  onClick={() => setWaitlistModal({
                    service: { id: svc.id, name: svc.name },
                    professionals: company?.teamMembers ?? [],
                  })}
                  className="cpp-service-card__waitlist-btn"
                  title="Anotarme para ser notificado cuando haya un turno disponible"
                >
                  Lista de espera
                </button>
              )}
            </div>
          )}
        </div>
      </div>
    );
  };

  /** Card de top reviews verificadas (pública) */
  const CompanyTopReviewsCard = ({ companyId }) => {
    const [reviews, setReviews] = React.useState(null);
    React.useEffect(() => {
      if (!companyId) return;
      let cancelled = false;
      getCompanyTopReviews(companyId)
        .then((data) => { if (!cancelled && Array.isArray(data)) setReviews(data.slice(0, 3)); })
        .catch(() => { if (!cancelled) setReviews([]); });
      return () => { cancelled = true; };
    }, [companyId]);

    if (!reviews || reviews.length === 0) return null;

    return (
      <div className="cpp-sidebar-card">
        <div className="cpp-sidebar-card__section-title">
          <Star className="vinda-icon" size={14} /> Reseñas destacadas
        </div>
        <div className="cpp-reviews-list">
          {reviews.map((r, idx) => (
            <div key={r.id ?? idx} className={`cpp-review-item${idx >= reviews.length - 1 ? ' cpp-review-item:last-child' : ''}`}>
              <div className="cpp-review-item__header">
                <RatingStars value={r.rating ?? r.score ?? 5} size={13} />
                <span className="cpp-review-item__badge">
                  Reserva Verificada
                </span>
              </div>
              {r.comment && (
                <p className="cpp-review-item__comment">
                  "{r.comment.length > 150 ? r.comment.slice(0, 150) + '…' : r.comment}"
                </p>
              )}
              <span className="cpp-review-item__author">
                {r.clientName ?? 'Cliente verificado'}
              </span>
            </div>
          ))}
        </div>
      </div>
    );
  };

  /** Card de calificaciones real */
  const RatingsCard = () => {
    const [ratingSummary, setRatingSummary] = React.useState(undefined); // undefined = cargando
    React.useEffect(() => {
      if (!company?.id) return;
      let cancelled = false;
      getCompanyRatings(company.id)
        .then((data) => {
          if (cancelled) return;
          // data puede ser array de ratings o un objeto resumen; normalizar
          if (Array.isArray(data)) {
            const count = data.length;
            const avg = count > 0
              ? data.reduce((sum, r) => sum + (r.score ?? r.rating ?? 0), 0) / count
              : null;
            setRatingSummary({ totalCount: count, average: avg });
          } else if (data && typeof data === 'object') {
            setRatingSummary({
              totalCount: data.totalCount ?? data.count ?? 0,
              average: data.average ?? data.avgScore ?? null,
            });
          } else {
            setRatingSummary({ totalCount: 0, average: null });
          }
        })
        .catch(() => { if (!cancelled) setRatingSummary({ totalCount: 0, average: null }); });
      return () => { cancelled = true; };
    }, [company?.id]);

    return (
      <div className="cpp-sidebar-card">
        <div className="cpp-sidebar-card__section-title">
          <Star className="vinda-icon" size={14} /> Calificaciones
        </div>
        {ratingSummary === undefined ? (
          <div className="cpp-sidebar-card__loading">Cargando...</div>
        ) : ratingSummary.totalCount === 0 ? (
          <div className="cpp-sidebar-card__empty">
            Este negocio aún no tiene calificaciones
          </div>
        ) : (
          <div>
            <div className="cpp-rating-summary">
              {ratingSummary.average != null && (
                <RatingStars value={ratingSummary.average} size={16} />
              )}
              {ratingSummary.average != null && (
                <span className="cpp-rating-summary__score">
                  {ratingSummary.average.toFixed(1)}
                </span>
              )}
            </div>
            <div className="cpp-rating-count">
              {ratingSummary.totalCount} {ratingSummary.totalCount === 1 ? 'calificación' : 'calificaciones'}
            </div>
          </div>
        )}
      </div>
    );
  };

  // ── CREATE POST BOX (expandible — solo owner) ─────────────────────────────

  const CreatePostBox = () => (
    <div ref={createRef} className="cpp-create-box">
      {/* Cabecera siempre visible */}
      {!createOpen ? (
        <div className="cpp-create-box__collapsed" onClick={() => setCreateOpen(true)}>
          <div className="cpp-create-box__collapsed-avatar"
            style={company.profilePictureUrl ? { background: `url(${company.profilePictureUrl}) center/cover no-repeat` } : {}}>
            {!company.profilePictureUrl && initials}
          </div>
          <div className="cpp-create-box__placeholder">
            ¿Qué novedad querés publicar?
          </div>
        </div>
      ) : (
        <div className="cpp-create-box__expanded">
          <div className="cpp-create-box__author-row">
            <div className="cpp-create-box__author-avatar"
              style={company.profilePictureUrl ? { background: `url(${company.profilePictureUrl}) center/cover no-repeat` } : {}}>
              {!company.profilePictureUrl && initials}
            </div>
            <div>
              <div className="cpp-create-box__author-name">{company.name}</div>
              <div className="cpp-create-box__author-hint">Nueva novedad</div>
            </div>
          </div>

          <div className="cpp-create-box__form">
            <div>
              <input
                autoFocus
                value={createForm.title}
                onChange={(e) => { setCreateForm((f) => ({ ...f, title: e.target.value })); setCreateErrors((er) => ({ ...er, title: '' })); }}
                placeholder="Título de la novedad *"
                className="cpp-create-box__field"
                style={{ border: `1px solid ${createErrors.title ? 'var(--color-error)' : 'var(--color-border)'}` }}
              />
              {createErrors.title && <span className="cpp-create-box__error">{createErrors.title}</span>}
            </div>
            <div>
              <textarea
                value={createForm.content}
                onChange={(e) => { setCreateForm((f) => ({ ...f, content: e.target.value })); setCreateErrors((er) => ({ ...er, content: '' })); }}
                placeholder="Contale a tus seguidores la novedad... *"
                rows={4}
                className="cpp-create-box__textarea"
                style={{ border: `1px solid ${createErrors.content ? 'var(--color-error)' : 'var(--color-border)'}` }}
              />
              {createErrors.content && <span className="cpp-create-box__error">{createErrors.content}</span>}
            </div>
            <input
              value={createForm.imageUrl}
              onChange={(e) => setCreateForm((f) => ({ ...f, imageUrl: e.target.value }))}
              placeholder="URL de imagen opcional (https://…)"
              type="url"
              className="cpp-create-box__url-input"
            />
            {createForm.imageUrl && (
              <img src={createForm.imageUrl} alt="preview" className="cpp-create-box__img-preview"
                onError={(e) => { e.currentTarget.style.display = 'none'; }} />
            )}

            <div className="cpp-create-box__cta-section">
              <div className="cpp-create-box__cta-label">Botón de acción (opcional)</div>
              <input
                value={createForm.ctaLabel}
                onChange={(e) => setCreateForm((f) => ({ ...f, ctaLabel: e.target.value }))}
                placeholder="Texto del botón (ej: Reservar turno)"
                className="cpp-create-box__cta-input"
              />
              <select
                value={createForm.ctaType || ''}
                onChange={(e) => setCreateForm((f) => ({ ...f, ctaType: e.target.value || '' }))}
                className="cpp-create-box__cta-input"
              >
                <option value="">Destino del botón</option>
                <option value="BOOKING">Reservar turno</option>
                <option value="SERVICES">Ver servicios</option>
                <option value="CUSTOM_URL">URL personalizada</option>
              </select>
              {(createForm.ctaType === 'CUSTOM_URL') && (
                <input
                  value={createForm.ctaUrl || ''}
                  onChange={(e) => setCreateForm((f) => ({ ...f, ctaUrl: e.target.value }))}
                  placeholder="https://…"
                  type="url"
                  className="cpp-create-box__cta-input"
                />
              )}
            </div>

            <div className="cpp-create-box__footer">
              <button onClick={() => { setCreateOpen(false); setCreateErrors({}); }}
                className="cpp-create-box__btn-cancel">
                Cancelar
              </button>
              <div className="cpp-create-box__btn-row">
                <button onClick={handleCreateDraft} disabled={createSaving}
                  className="cpp-create-box__btn-draft">
                  Guardar borrador
                </button>
                <button onClick={handleCreatePublish} disabled={createSaving}
                  className="cpp-create-box__btn-publish">
                  {createSaving ? 'Publicando…' : <><Rocket className="vinda-icon" size={14} /> Publicar ahora</>}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );

  // ── PANEL EDITAR PERFIL (drawer lateral) ─────────────────────────────────

  const EditProfilePanel = () => (
    <>
      {/* overlay semitransparente */}
      <div onClick={() => setShowEditProfile(false)} className="cpp-drawer-overlay" />

      {/* drawer */}
      <div className="cpp-drawer">
        {/* Drawer header */}
        <div className="cpp-drawer__header">
          <h2 className="cpp-drawer__title">Editar perfil público</h2>
          <button onClick={() => setShowEditProfile(false)} className="cpp-drawer__close-btn">×</button>
        </div>

        <form onSubmit={handleSaveProfile} className="cpp-drawer__form">

          {/* Foto de portada */}
          <div>
            <label className="cpp-drawer__label">Foto de portada</label>
            <input type="url" value={profileForm.coverPictureUrl}
              onChange={(e) => setProfileForm((p) => ({ ...p, coverPictureUrl: e.target.value }))}
              placeholder="https://… (imagen 1200×300 px recomendado)"
              className="cpp-drawer__input"
            />
            {profileForm.coverPictureUrl && (
              <img src={profileForm.coverPictureUrl} alt="portada preview"
                className="cpp-drawer__img-cover-preview"
                onError={(e) => { e.currentTarget.style.display = 'none'; }} />
            )}
          </div>

          {/* Foto de perfil */}
          <div>
            <label className="cpp-drawer__label">Foto de perfil / logo</label>
            <input type="url" value={profileForm.profilePictureUrl}
              onChange={(e) => setProfileForm((p) => ({ ...p, profilePictureUrl: e.target.value }))}
              placeholder="https://…"
              className="cpp-drawer__input"
            />
            {profileForm.profilePictureUrl && (
              <img src={profileForm.profilePictureUrl} alt="avatar preview"
                className="cpp-drawer__img-avatar-preview"
                onError={(e) => { e.currentTarget.style.display = 'none'; }} />
            )}
          </div>

          {/* Descripción */}
          <div>
            <label className="cpp-drawer__label">Descripción</label>
            <textarea value={profileForm.description}
              onChange={(e) => setProfileForm((p) => ({ ...p, description: e.target.value }))}
              rows={4} placeholder="Contá de qué se trata tu empresa…"
              className="cpp-drawer__textarea"
            />
          </div>

          {/* Contacto */}
          {[
            { key: 'websiteUrl',   label: 'Sitio web',    placeholder: 'https://miempresa.com',  type: 'url'   },
            { key: 'phone',        label: 'Teléfono',     placeholder: '+54 9 11 1234-5678',     type: 'tel'   },
            { key: 'contactEmail', label: 'Email público',placeholder: 'contacto@miempresa.com', type: 'email' },
          ].map(({ key, label, placeholder, type }) => (
            <div key={key}>
              <label className="cpp-drawer__label">{label}</label>
              <input type={type} value={profileForm[key]}
                onChange={(e) => setProfileForm((p) => ({ ...p, [key]: e.target.value }))}
                placeholder={placeholder}
                className="cpp-drawer__input"
              />
            </div>
          ))}

          {/* Guardar */}
          <button type="submit" disabled={profileSaving} className="cpp-drawer__save-btn">
            {profileSaving ? 'Guardando…' : 'Guardar cambios'}
          </button>
        </form>

        {/* Separador */}
        <div className="cpp-drawer__divider" />

        {/* Acceso a configuración avanzada */}
        <div className="cpp-drawer__settings-section">
          <button
            onClick={() => navigate('/owner/company-settings')}
            className="cpp-drawer__settings-btn"
          >
            <div className="cpp-drawer__settings-btn-left">
              <div className="cpp-drawer__settings-btn-title">
                <Settings className="vinda-icon" size={18} /> Configuración avanzada
              </div>
              <div className="cpp-drawer__settings-btn-subtitle">
                Reservas · Cancelaciones · Recordatorios · Feriados
              </div>
            </div>
            <span className="cpp-drawer__settings-btn-arrow"><ArrowRight className="vinda-icon" size={16} /></span>
          </button>
        </div>
      </div>
    </>
  );

  // ── RENDER ────────────────────────────────────────────────────────────────

  return (
    <div className="cpp-page">

      {/* ═══ COVER PHOTO ════════════════════════════════════════════════════ */}
      <div className="cpp-cover"
        style={company.coverPictureUrl ? { background: `url(${company.coverPictureUrl}) center/cover no-repeat` } : {}}>
        {/* Botón editar portada (owner) */}
        {isOwner && (
          <div className="cpp-cover__edit-btn-wrap">
            <OverlayBtn onClick={() => setShowEditProfile(true)}><Camera className="vinda-icon" size={16} /> Editar portada</OverlayBtn>
          </div>
        )}

        {/* Avatar */}
        <div
          className={`cpp-cover__avatar${isOwner ? ' cpp-cover__avatar--clickable' : ''}`}
          style={company.profilePictureUrl ? { background: `url(${company.profilePictureUrl}) center/cover no-repeat` } : {}}
          onClick={isOwner ? () => setShowEditProfile(true) : undefined}
          title={isOwner ? 'Cambiar foto de perfil' : undefined}
        >
          {!company.profilePictureUrl && initials}
          {isOwner && (
            <div className="cpp-cover__avatar-overlay"
              onMouseEnter={(e) => { e.currentTarget.style.background = 'rgba(0,0,0,0.45)'; }}
              onMouseLeave={(e) => { e.currentTarget.style.background = 'rgba(0,0,0,0)'; }}
            >
              <Camera className="vinda-icon" size={24} />
            </div>
          )}
        </div>
      </div>

      {/* ═══ HEADER: identidad + CTA ════════════════════════════════════════ */}
      <div className="cpp-profile-header">
        <div className="cpp-profile-header__inner">
          <div className="cpp-profile-header__spacer" /> {/* espacio para avatar */}

          <div className="cpp-profile-header__top-row">
            <div>
              <h1 className="cpp-profile-header__company-name">
                {company.name}
              </h1>
              {company.legalName && company.legalName !== company.name && (
                <div className="cpp-profile-header__legal-name">{company.legalName}</div>
              )}
            </div>

            {/* Botones de acción */}
            <div className="cpp-header-actions">
              {/* Compartir */}
              <button onClick={handleShare} title="Compartir perfil" className="cpp-header-btn cpp-header-btn--ghost">
                <Link2 className="vinda-icon" size={16} /> Compartir
              </button>
              {isOwner && (
                <button onClick={() => setShowEditProfile(true)} className="cpp-header-btn cpp-header-btn--ghost">
                  <Pencil className="vinda-icon" size={16} /> Editar perfil
                </button>
              )}
              {company.branches?.length > 0 && !isOwner && !company.isTemporarilyClosed && (
                <button onClick={() => setActiveTab('sucursales')} className="cpp-header-btn cpp-header-btn--primary"
                  onMouseEnter={(e) => { e.currentTarget.style.opacity = '0.82'; }}
                  onMouseLeave={(e) => { e.currentTarget.style.opacity = '1'; }}>
                  Reservar Turno
                </button>
              )}
              {company.branches?.length > 0 && !isOwner && company.chatEnabled !== false && (
                <>
                  <button
                    onClick={handleContactarClick}
                    disabled={contactLoading}
                    className="cpp-header-btn cpp-header-btn--ghost"
                    style={{ opacity: contactLoading ? 0.7 : 1, cursor: contactLoading ? 'wait' : 'pointer' }}
                  >
                    {contactLoading ? '…' : <><MessageCircle className="vinda-icon" size={16} /> Contactar</>}
                  </button>

                  {/* Modal selector de sucursal */}
                  {showBranchPicker && (
                    <div onClick={() => setShowBranchPicker(false)} className="cpp-branch-picker-overlay">
                      <div onClick={e => e.stopPropagation()} className="cpp-branch-picker-modal">
                        <h3 className="cpp-branch-picker-modal__title">
                          ¿Con qué sucursal querés chatear?
                        </h3>
                        <p className="cpp-branch-picker-modal__subtitle">
                          Seleccioná una para abrir la conversación
                        </p>
                        <div className="cpp-branch-picker-modal__list">
                          {company.branches.map(b => (
                            <button key={b.id} onClick={() => handleContactar(b.id)}
                              className="cpp-branch-picker-modal__branch-btn">
                              {b.name}
                              {b.address && <span className="cpp-branch-picker-modal__branch-addr">{b.address}</span>}
                            </button>
                          ))}
                        </div>
                        <button onClick={() => setShowBranchPicker(false)}
                          className="cpp-branch-picker-modal__cancel-btn">
                          Cancelar
                        </button>
                      </div>
                    </div>
                  )}
                </>
              )}
            </div>
          </div>

          {/* Banner cliente bloqueado (S-03) */}
          {isClient && isAuthenticated && (
            <BlockedClientBanner companyId={id} companyName={company.name} />
          )}
          {/* Banner de cierre temporal (#26) */}
          {company.isTemporarilyClosed && (
            <div className="cpp-closed-banner">
              <span className="cpp-closed-banner__icon"><Lock className="vinda-icon" size={24} /></span>
              <div>
                <div className="cpp-closed-banner__title">
                  Esta empresa está cerrada temporalmente
                </div>
                <div className="cpp-closed-banner__message">
                  {company.closureMessage || 'No acepta nuevas reservas en este momento.'}
                </div>
                {company.reopensAt && (
                  <div className="cpp-closed-banner__reopen">
                    Vuelven el {new Date(company.reopensAt + 'T00:00:00').toLocaleDateString('es-AR', {
                      weekday: 'long', day: 'numeric', month: 'long',
                    })}
                  </div>
                )}
              </div>
            </div>
          )}

          {/* Descripción */}
          {company.description && (
            <p className="cpp-company-desc">{company.description}</p>
          )}

          {/* Contacto + stats pills */}
          <div className="cpp-pills-row">
            {[
              { icon: <Building2 className="vinda-icon" size={14} />, label: `${totalBranches} ${totalBranches === 1 ? 'sucursal' : 'sucursales'}` },
              { icon: <DoorOpen className="vinda-icon" size={14} />, label: `${totalRooms} ${totalRooms === 1 ? 'espacio' : 'espacios'}` },
              { icon: <User className="vinda-icon" size={14} />, label: `${company.totalProfessionals || 0} profesionale${company.totalProfessionals !== 1 ? 's' : ''}` },
              { icon: <Users className="vinda-icon" size={14} />, label: `${followerCount} seguidor${followerCount !== 1 ? 'es' : ''}` },
              ...(isOwner ? [{ icon: <Megaphone className="vinda-icon" size={14} />, label: `${publishedCount} publicada${publishedCount !== 1 ? 's' : ''}` }] : []),
              ...(isOwner && draftCount > 0 ? [{ icon: <FileEdit className="vinda-icon" size={14} />, label: `${draftCount} borrador${draftCount !== 1 ? 'es' : ''}`, amber: true }] : []),
            ].map(({ icon, label, amber }) => (
              <span key={label} className={`cpp-pill${amber ? ' cpp-pill--amber' : ''}`}>
                {icon} {label}
              </span>
            ))}
            {company.phone && <a href={`tel:${company.phone}`} className="cpp-pill cpp-pill--link"><Phone className="vinda-icon" size={14} /> {company.phone}</a>}
            {/* WhatsApp button — solo si la empresa tiene teléfono */}
            {company.phone && buildWhatsAppUrl(company.phone, company.name) && (
              <a
                href={buildWhatsAppUrl(company.phone, company.name)}
                target="_blank"
                rel="noopener noreferrer"
                title="Contactar por WhatsApp"
                onClick={handleWhatsAppClick}
                className="cpp-pill--wa"
              >
                {/* WhatsApp icon */}
                <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor">
                  <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 0 1-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 0 1-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 0 0-3.48-8.413z"/>
                </svg>
              </a>
            )}
            {company.contactEmail && <a href={`mailto:${company.contactEmail}`} className="cpp-pill cpp-pill--link"><Mail className="vinda-icon" size={14} /> {company.contactEmail}</a>}
            {company.websiteUrl && <a href={company.websiteUrl} target="_blank" rel="noopener noreferrer" className="cpp-pill cpp-pill--link"><Globe className="vinda-icon" size={14} /> Sitio web</a>}
            {/* Redes sociales */}
            <CompanySocialLinks socialLinks={company.socialLinks} />
          </div>

          {/* Tabs */}
          <div className="cpp-tab-bar">
            {[
              { id: 'novedades',  label: 'Novedades' },
              { id: 'equipo',     label: `Equipo${team.length ? ` (${team.length})` : ''}` },
              { id: 'servicios',  label: `Servicios${services.length ? ` (${services.length})` : ''}` },
              // INC-007: tab Planes solo aparece si hay planes publicados; lo posicionamos antes de Sucursales
              ...(plans.length > 0 ? [{ id: 'planes', label: `Planes y paquetes (${plans.length})`, highlight: true }] : []),
              { id: 'sucursales', label: totalBranches === 1 ? 'Ubicación' : 'Ubicaciones' },
              ...((company.faqs?.length > 0 || company.presetFaqs?.length > 0)
                ? [{ id: 'faqs', label: `FAQ (${(company.faqs?.length || 0) + (company.presetFaqs?.length || 0)})` }]
                : []),
            ].map(({ id: tabId, label, highlight }) => {
              const active = activeTab === tabId;
              return (
                <button key={tabId} onClick={() => setActiveTab(tabId)}
                  className={`cpp-tab-btn${active ? ' cpp-tab-btn--active' : ''}${!active && highlight ? ' cpp-tab-btn--highlight' : ''}`}>
                  {label}
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {/* ═══ CONTENIDO PRINCIPAL ════════════════════════════════════════════ */}
      <div className={`cpp-content-grid${activeTab === 'novedades' ? ' cpp-content-grid--news' : ' cpp-content-grid--tabs'}`}>

        {/* ── COLUMNA PRINCIPAL ──────────────────────────────────────────── */}
        <div>

          {/* TAB: NOVEDADES */}
          {activeTab === 'novedades' && (
            <>
              {isOwner && <CreatePostBox />}
              {allUpdates.length === 0 ? (
                <div className="cpp-empty-state">
                  <div className="cpp-empty-state__icon"><Inbox className="vinda-icon" size={40} /></div>
                  <div className="cpp-empty-state__title">
                    {isOwner ? 'Todavía no publicaste ninguna novedad' : 'Sin novedades por ahora'}
                  </div>
                  {isOwner && <div className="cpp-empty-state__hint">Usá el formulario de arriba para crear tu primera publicación.</div>}
                </div>
              ) : (
                allUpdates.map((u) => <PostCard key={u.id} u={u} />)
              )}
            </>
          )}

          {/* TAB: EQUIPO */}
          {activeTab === 'equipo' && (
            <>
              <div className="cpp-tab-section-header-row">
                <div>
                  <h2 className="cpp-tab-section-title">Nuestro equipo</h2>
                  <p className="cpp-tab-section-subtitle">
                    {team.length > 0 ? `${team.length} profesional${team.length !== 1 ? 'es' : ''} disponible${team.length !== 1 ? 's' : ''}` : 'Sin profesionales registrados aún'}
                  </p>
                </div>
              </div>
              {team.length > 0 ? (
                <div className="cpp-team-grid">
                  {team.map((member) => <TeamCard key={member.id} member={member} />)}
                </div>
              ) : (
                <div className="cpp-empty-state">
                  <div className="cpp-empty-state__icon"><Users className="vinda-icon" size={40} /></div>
                  <div className="cpp-empty-state__title">El equipo aún no está configurado</div>
                  {isOwner && <div className="cpp-empty-state__hint">Los profesionales aparecerán aquí cuando sean asignados a tu empresa.</div>}
                </div>
              )}
            </>
          )}

          {/* TAB: SERVICIOS */}
          {activeTab === 'servicios' && (
            <>
              <div className="cpp-tab-section-header">
                <h2 className="cpp-tab-section-title">Servicios ofrecidos</h2>
                <p className="cpp-tab-section-subtitle">
                  {services.length > 0 ? `${services.length} servicio${services.length !== 1 ? 's' : ''} disponible${services.length !== 1 ? 's' : ''}` : 'Sin servicios registrados aún'}
                </p>
              </div>
              {services.length > 0 ? (
                services.map((svc) => <ServiceCard key={svc.id} svc={svc} />)
              ) : (
                <div className="cpp-empty-state">
                  <div className="cpp-empty-state__icon"><Bell className="vinda-icon" size={40} /></div>
                  <div className="cpp-empty-state__title">Los servicios aún no están configurados</div>
                  {isOwner && <div className="cpp-empty-state__hint">Configurá los servicios desde el panel de administración.</div>}
                </div>
              )}
            </>
          )}

          {/* TAB: PLANES */}
          {activeTab === 'planes' && (
            <>
              <div className="cpp-tab-section-header">
                <h2 className="cpp-tab-section-title">Planes con créditos</h2>
                <p className="cpp-tab-section-subtitle">
                  {plans.length > 0 ? `${plans.length} plan${plans.length !== 1 ? 'es' : ''} disponible${plans.length !== 1 ? 's' : ''}` : 'Esta empresa aún no ofrece planes de créditos'}
                </p>
              </div>
              {plans.length > 0 ? (
                <div className="cpp-plans-list">
                  {plans.map((plan) => (
                    <div key={plan.id} className="cpp-plan-card">
                      <div className="cpp-plan-card__header">
                        <div>
                          <h3 className="cpp-plan-card__name">{plan.name}</h3>
                          {plan.description && <p className="cpp-plan-card__desc">{plan.description}</p>}
                          <div className="cpp-plan-card__details">
                            <strong>{plan.totalCredits}</strong> créditos · {plan.currency === 'ARS' ? '$' : ''}{plan.price != null ? Number(plan.price).toLocaleString('es-AR') : '-'} · vigencia {plan.validityDays} días
                          </div>
                          {plan.coveredServices?.length > 0 && (
                            <div className="cpp-plan-card__services">
                              Servicios incluidos: {plan.coveredServices.map((s) => s.serviceName || `Servicio #${s.serviceId}`).join(', ')}
                            </div>
                          )}
                        </div>
                        {isClient && isAuthenticated && !isOwner && (
                          <Link to={`/companies/${id}/planes`} className="cpp-link-plain">
                            <button type="button" className="cpp-plan-card__btn-primary">
                              Solicitar paquete
                            </button>
                          </Link>
                        )}
                        {!isAuthenticated && (
                          <button type="button" onClick={() => navigate('/login')} className="cpp-plan-card__btn-secondary">
                            Iniciar sesión para solicitar
                          </button>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              ) : (
                <div className="cpp-empty-state">
                  <div className="cpp-empty-state__icon"><Package className="vinda-icon" size={40} /></div>
                  <div className="cpp-empty-state__title">Sin planes publicados</div>
                </div>
              )}
            </>
          )}

          {/* TAB: UBICACIONES */}
          {activeTab === 'sucursales' && (
            <>
              {company.branches?.length > 0 ? (
                company.branches.map((b) => <BranchCard key={b.id} branch={b} />)
              ) : (
                <div className="cpp-empty-state">
                  <div className="cpp-empty-state__icon"><Building2 className="vinda-icon" size={40} /></div>
                  <div className="cpp-empty-state__title">Sin sucursales configuradas</div>
                </div>
              )}
            </>
          )}
          {/* TAB: FAQ */}
          {activeTab === 'faqs' && (
            <CompanyFAQSection companyId={Number(id)} items={mergedPublicFaqs} />
          )}
        </div>

        {/* ── SIDEBAR (solo en tab novedades) ───────────────────────────── */}
        {activeTab === 'novedades' && (
          <aside className="cpp-sidebar">

            {/* Card: Reservar turno (no owner) */}
            {!isOwner && company.branches?.length > 0 && (
              <div className="cpp-sidebar-card">
                <button onClick={() => setActiveTab('sucursales')} className="cpp-sidebar-card__cta-btn">
                  Reservar Turno <ArrowRight className="vinda-icon" size={14} />
                </button>
              </div>
            )}

            {/* Card: Planes de créditos (cliente logueado) */}
            {isClient && isAuthenticated && !isOwner && (
              <div className="cpp-sidebar-card">
                <Link to={`/companies/${id}/planes`} className="cpp-link-plain">
                  <button className="cpp-sidebar-card__cta-btn">
                    Ver planes de créditos <ArrowRight className="vinda-icon" size={14} />
                  </button>
                </Link>
              </div>
            )}

            {/* Card: Clases fijas (cliente logueado) */}
            {isClient && isAuthenticated && !isOwner && (
              <div className="cpp-sidebar-card">
                <Link to="/client/fixed-classes" state={{ companyId: id, companyName: company.name }} className="cpp-link-plain">
                  <button className="cpp-sidebar-card__cta-btn cpp-sidebar-card__cta-btn--secondary">
                    Ver clases fijas <ArrowRight className="vinda-icon" size={14} />
                  </button>
                </Link>
              </div>
            )}

            {/* Card: Calificaciones resumen */}
            <RatingsCard />

            {/* Card: Top reviews verificadas */}
            {company?.id && <CompanyTopReviewsCard companyId={company.id} />}

            {/* Card: Preview del equipo */}
            {team.length > 0 && (
              <div className="cpp-sidebar-card">
                <div className="cpp-sidebar-card__section-title">
                  <Users className="vinda-icon" size={18} /> Equipo
                </div>
                {team.slice(0, 3).map((member) => (
                  <div key={member.id} className="cpp-sidebar-member">
                    <div className="cpp-sidebar-member__avatar"
                      style={member.avatarUrl ? { background: `url(${member.avatarUrl}) center/cover no-repeat` } : {}}>
                      {!member.avatarUrl && member.displayName?.charAt(0)}
                    </div>
                    <div className="cpp-sidebar-member__info">
                      <div className="cpp-sidebar-member__name">{member.displayName}</div>
                      {member.serviceNames?.[0] && <div className="cpp-sidebar-member__service">{member.serviceNames[0]}</div>}
                    </div>
                  </div>
                ))}
                <button onClick={() => setActiveTab('equipo')} className="cpp-sidebar-card__more-btn">
                  Ver equipo completo
                </button>
              </div>
            )}

            {/* Card: Preview de servicios */}
            {services.length > 0 && (
              <div className="cpp-sidebar-card">
                <div className="cpp-sidebar-card__section-title">
                  <Bell className="vinda-icon" size={18} /> Servicios
                </div>
                {services.slice(0, 4).map((svc) => (
                  <div key={svc.id} className="cpp-sidebar-service">
                    <span className="cpp-sidebar-service__name">{svc.name}</span>
                    {svc.durationMinutes && <span className="cpp-sidebar-service__duration">{svc.durationMinutes}m</span>}
                  </div>
                ))}
                <button onClick={() => setActiveTab('servicios')} className="cpp-sidebar-card__more-btn">
                  Ver todos los servicios
                </button>
              </div>
            )}

            {/* Card: Sucursales resumen */}
            {company.branches?.length > 0 && (
              <div className="cpp-sidebar-card cpp-sidebar-card--sticky">
                <div className="cpp-sidebar-card__section-title">
                  {totalBranches === 1 ? 'Ubicación' : 'Ubicaciones'}
                </div>
                {company.branches.map((b) => <BranchMini key={b.id} branch={b} />)}
                <button onClick={() => setActiveTab('sucursales')} className="cpp-sidebar-card__more-btn cpp-sidebar-card__more-btn--sm">
                  Ver todos los espacios
                </button>
              </div>
            )}

            {/* Card: Herramientas owner */}
            {isOwner && (
              <div className="cpp-sidebar-card cpp-sidebar-card--dashed">
                <div className="cpp-sidebar-card__section-title">Herramientas del admin</div>
                {[
                  { icon: <Pencil className="vinda-icon" size={16} />, label: 'Editar perfil', action: () => setShowEditProfile(true) },
                  { icon: <FileEdit className="vinda-icon" size={16} />, label: 'Nueva novedad', action: () => { setCreateOpen(true); createRef.current?.scrollIntoView({ behavior: 'smooth' }); } },
                ].map(({ icon, label, action }) => (
                  <button key={label} onClick={action} className="cpp-owner-tool-btn">
                    <span>{icon}</span>{label}
                  </button>
                ))}
              </div>
            )}
          </aside>
        )}
      </div>

      {/* Footer */}
      <div className="cpp-footer">
        <button onClick={() => navigate('/companies')} className="cpp-footer__back-btn">
          ← Volver a Empresas
        </button>
      </div>

      {/* ═══ PANEL EDITAR PERFIL (drawer) ═══════════════════════════════════ */}
      {showEditProfile && <EditProfilePanel />}

      {/* ═══ MODAL LISTA DE ESPERA ══════════════════════════════════════════ */}
      {waitlistModal && (
        <JoinWaitlistModal
          service={waitlistModal.service}
          professionals={waitlistModal.professionals}
          onClose={() => setWaitlistModal(null)}
          onSuccess={() => setWaitlistModal(null)}
        />
      )}

      {/* ═══ BANNER WHATSAPP POST-CLICK (usuarios sin cuenta) ═══════════════ */}
      {showWaBanner && <WhatsAppPostClickBanner onClose={dismissWaBanner} />}

      {/* ═══ STICKY DESKTOP BAR ═════════════════════════════════════════════
           Aparece al scrollear en desktop; mantiene el CTA de reserva visible.
      ════════════════════════════════════════════════════════════════════════ */}
      {!isOwner && company.branches?.length > 0 && showStickyBar && !company.isTemporarilyClosed && (
        <>
          <style>{`
            @media (max-width: 640px) { .cpp-sticky-bar { display: none !important; } }
          `}</style>
          <div className="cpp-sticky-bar">
            <span className="cpp-sticky-bar__name">{company.name}</span>
            <button onClick={() => setActiveTab('sucursales')} className="cpp-sticky-bar__btn">
              Reservar Turno
            </button>
          </div>
        </>
      )}

      {/* ═══ STICKY MOBILE CTA ══════════════════════════════════════════════
           Solo visible en móvil, para visitantes (no owner) con profesionales disponibles.
      ════════════════════════════════════════════════════════════════════════ */}
      {!isOwner && company.branches?.length > 0 && (
        <>
          <style>{`
            @media (min-width: 641px) { .cpp-mobile-cta { display: none !important; } }
          `}</style>
          <div className="cpp-mobile-cta">
            <button onClick={() => setActiveTab('sucursales')} className="cpp-mobile-cta__btn">
              Reservar Turno <ArrowRight className="vinda-icon" size={14} />
            </button>
          </div>
        </>
      )}
    </div>
  );
};

// ─── Sección de redes sociales ─────────────────────────────────────────────

const SOCIAL_META = [
  { key: 'instagram', label: 'Instagram', color: '#E1306C',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><rect x="2" y="2" width="20" height="20" rx="5" ry="5"/><circle cx="12" cy="12" r="4"/><circle cx="17.5" cy="6.5" r="1" fill="currentColor" stroke="none"/></svg> },
  { key: 'facebook',  label: 'Facebook',  color: '#1877F2',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M18 2h-3a5 5 0 0 0-5 5v3H7v4h3v8h4v-8h3l1-4h-4V7a1 1 0 0 1 1-1h3z"/></svg> },
  { key: 'twitter',   label: 'X',         color: '#000000',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M18.244 2.25h3.308l-7.227 8.26 8.502 11.24H16.17l-5.214-6.817L4.99 21.75H1.68l7.73-8.835L1.254 2.25H8.08l4.713 6.231zm-1.161 17.52h1.833L7.084 4.126H5.117z"/></svg> },
  { key: 'tiktok',    label: 'TikTok',    color: '#010101',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M19.59 6.69a4.83 4.83 0 0 1-3.77-4.25V2h-3.45v13.67a2.89 2.89 0 0 1-2.88 2.5 2.89 2.89 0 0 1-2.89-2.89 2.89 2.89 0 0 1 2.89-2.89c.28 0 .54.04.79.1V9.01a6.33 6.33 0 0 0-.79-.05 6.34 6.34 0 0 0-6.34 6.34 6.34 6.34 0 0 0 6.34 6.34 6.34 6.34 0 0 0 6.33-6.34V8.69a8.18 8.18 0 0 0 4.78 1.53V6.74a4.85 4.85 0 0 1-1.01-.05z"/></svg> },
  { key: 'youtube',   label: 'YouTube',   color: '#FF0000',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M22.54 6.42a2.78 2.78 0 0 0-1.95-1.96C18.88 4 12 4 12 4s-6.88 0-8.59.46A2.78 2.78 0 0 0 1.46 6.42 29 29 0 0 0 1 12a29 29 0 0 0 .46 5.58 2.78 2.78 0 0 0 1.95 1.96C5.12 20 12 20 12 20s6.88 0 8.59-.46a2.78 2.78 0 0 0 1.95-1.96A29 29 0 0 0 23 12a29 29 0 0 0-.46-5.58z"/><polygon points="9.75 15.02 15.5 12 9.75 8.98 9.75 15.02" fill="white"/></svg> },
  { key: 'linkedin',  label: 'LinkedIn',  color: '#0A66C2',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M16 8a6 6 0 0 1 6 6v7h-4v-7a2 2 0 0 0-2-2 2 2 0 0 0-2 2v7h-4v-7a6 6 0 0 1 6-6z"/><rect x="2" y="9" width="4" height="12"/><circle cx="4" cy="4" r="2"/></svg> },
  { key: 'whatsapp',  label: 'WhatsApp',  color: '#25D366',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 0 1-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 0 1-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 0 0-3.48-8.413z"/></svg> },
  { key: 'pinterest', label: 'Pinterest', color: '#E60023',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M12 0C5.373 0 0 5.372 0 12c0 5.084 3.163 9.426 7.627 11.174-.105-.949-.2-2.405.042-3.441.218-.937 1.407-5.965 1.407-5.965s-.359-.719-.359-1.782c0-1.668.967-2.914 2.171-2.914 1.023 0 1.518.769 1.518 1.69 0 1.029-.655 2.568-.994 3.995-.283 1.194.599 2.169 1.777 2.169 2.133 0 3.772-2.249 3.772-5.495 0-2.873-2.064-4.882-5.012-4.882-3.414 0-5.418 2.561-5.418 5.207 0 1.031.397 2.138.893 2.738a.36.36 0 0 1 .083.345l-.333 1.36c-.053.22-.174.267-.402.161-1.499-.698-2.436-2.889-2.436-4.649 0-3.785 2.75-7.262 7.929-7.262 4.163 0 7.398 2.967 7.398 6.931 0 4.136-2.607 7.464-6.227 7.464-1.216 0-2.359-.632-2.75-1.378l-.748 2.853c-.271 1.043-1.002 2.35-1.492 3.146C9.57 23.812 10.763 24 12 24c6.627 0 12-5.373 12-12S18.627 0 12 0z"/></svg> },
  { key: 'threads',   label: 'Threads',   color: '#101010',
    icon: <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M12.186 24h-.007c-3.581-.024-6.334-1.205-8.184-3.509C2.35 18.44 1.5 15.586 1.5 12.068v-.136c0-3.54.857-6.406 2.542-8.517C5.881 1.19 8.636 0 12.179 0h.012c2.712.021 5.032.745 6.694 2.095 1.61 1.304 2.491 3.133 2.557 5.286l-3.553.032c-.047-1.044-.36-1.921-.948-2.609-.753-.888-1.908-1.34-3.468-1.355H12.2c-2.238.015-3.94.709-5.059 2.061-1.063 1.284-1.601 3.172-1.601 5.614v.136c0 2.43.543 4.317 1.613 5.607 1.12 1.346 2.82 2.03 5.046 2.03.08 0 .157 0 .237-.002 1.625-.03 2.878-.441 3.73-1.222.716-.656 1.155-1.617 1.204-2.74.046-.993-.125-1.797-.505-2.389-.352-.547-.876-.913-1.562-1.096-.135.824-.308 1.558-.521 2.198-.381 1.148-.93 2.028-1.642 2.618-.769.638-1.69.959-2.752.959-.992 0-1.889-.282-2.587-.815-.771-.59-1.202-1.457-1.202-2.445 0-2.085 1.648-3.491 4.212-3.691a13.2 13.2 0 0 1 2.196.038c-.054-.451-.185-.826-.39-1.12-.308-.439-.8-.676-1.42-.676h-.018c-.696.006-1.261.298-1.619.837-.208.31-.326.659-.352 1.04l-3.359-.237c.123-1.434.71-2.62 1.695-3.422.872-.712 1.999-1.087 3.267-1.087h.027c2.649.016 4.308 1.53 4.697 4.227 1.064.19 1.972.624 2.703 1.292.988.899 1.508 2.161 1.508 3.651 0 .12-.002.24-.007.362-.127 2.975-1.218 5.118-3.244 6.37-1.49.916-3.318 1.35-5.7 1.35z"/></svg> },
];

const CompanySocialLinks = ({ socialLinks }) => {
  if (!socialLinks) return null;
  const active = SOCIAL_META.filter(({ key }) => socialLinks[key]);
  if (active.length === 0) return null;

  return (
    <>
      {active.map(({ key, label, color, icon }) => (
        <a
          key={key}
          href={socialLinks[key]}
          target="_blank"
          rel="noopener noreferrer"
          title={label}
          className="cpp-social-link"
          style={{ background: color }}
        >
          {icon}
        </a>
      ))}
    </>
  );
};

// ─── Sección de FAQ pública ─────────────────────────────────────────────────

const CompanyFAQSection = ({ companyId, items }) => {
  const [openKey, setOpenKey] = React.useState(null);
  /** Una sola vez por ítem y sesión de página (PO Fase 1.14). */
  const trackedKeysRef = React.useRef(new Set());

  const toggleItem = (item) => {
    const isOpen = openKey === item.rowKey;
    if (!isOpen && companyId) {
      const trackKey = item.kind === 'custom' ? `c-${item.id}` : `p-${item.presetKey}`;
      if (!trackedKeysRef.current.has(trackKey)) {
        trackedKeysRef.current.add(trackKey);
        if (item.kind === 'custom') {
          publicCompaniesAPI.trackFaqView(companyId, item.id).catch(() => {});
        } else {
          publicCompaniesAPI.trackPresetFaqView(companyId, item.presetKey).catch(() => {});
        }
      }
    }
    setOpenKey(isOpen ? null : item.rowKey);
  };

  if (!items || items.length === 0) {
    return (
      <div className="cpp-empty-state">
        <div className="cpp-empty-state__icon"><MessageCircle className="vinda-icon" size={40} /></div>
        <div className="cpp-empty-state__title">No hay preguntas frecuentes cargadas aún</div>
      </div>
    );
  }

  return (
    <div>
      <div className="cpp-faq-header">
        <h2 className="cpp-faq-title">Preguntas frecuentes</h2>
        <p className="cpp-faq-subtitle">
          {items.length} pregunta{items.length !== 1 ? 's' : ''}
          <span className="cpp-faq-subtitle__muted"> · ordenadas por popularidad</span>
        </p>
      </div>
      <div className="cpp-faq-list">
        {items.map((item) => {
          const isOpen = openKey === item.rowKey;
          return (
            <div
              key={item.rowKey}
              className={`cpp-faq-item${isOpen ? ' cpp-faq-item--open' : ''}`}
            >
              <button
                type="button"
                onClick={() => toggleItem(item)}
                className="cpp-faq-item__btn"
              >
                <span className="cpp-faq-item__question">
                  {item.kind === 'preset' && (
                    <span className="cpp-faq-item__preset-label">Sugerida</span>
                  )}
                  {item.question}
                </span>
                <span className={`cpp-faq-item__toggle${isOpen ? ' cpp-faq-item__toggle--open' : ''}`}>
                  {isOpen ? '−' : '+'}
                </span>
              </button>
              {isOpen && (
                <div className="cpp-faq-item__answer">
                  {item.answer}
                </div>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
};

export default CompanyPublicProfile;
