import React, { useState, useEffect, useRef } from 'react';
import { useAuth } from '../../state/AuthContext';
import { companyWallOwnerAPI, companyFAQAPI, companySocialLinksAPI } from '../../services/api/companyWallOwnerAPI';
import { imageUploadAPI } from '../../services/api/ownerClientsAPI';
import { publicCompaniesAPI } from '../../services/api/publicCompaniesAPI';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import './ManageCompanyWall.css';

const TABS = [
  { id: 'updates',      label: ' Novedades' },
  { id: 'profile',      label: ' Perfil Público' },
  { id: 'faqs',         label: ' Preguntas Frecuentes' },
  { id: 'social',       label: ' Redes Sociales' },
  { id: 'booking',      label: ' Link de Reservas' },
];

// Plataformas disponibles con sus metadatos
const SOCIAL_PLATFORMS = [
  { key: 'instagram', label: 'Instagram',  placeholder: 'https://instagram.com/tuempresa',  color: '#E1306C' },
  { key: 'facebook',  label: 'Facebook',   placeholder: 'https://facebook.com/tuempresa',   color: '#1877F2' },
  { key: 'twitter',   label: 'X / Twitter', placeholder: 'https://x.com/tuempresa',          color: '#000000' },
  { key: 'tiktok',    label: 'TikTok',     placeholder: 'https://tiktok.com/@tuempresa',     color: '#010101' },
  { key: 'youtube',   label: 'YouTube',    placeholder: 'https://youtube.com/@tuempresa',    color: '#FF0000' },
  { key: 'linkedin',  label: 'LinkedIn',   placeholder: 'https://linkedin.com/company/tu',   color: '#0A66C2' },
  { key: 'whatsapp',  label: 'WhatsApp',   placeholder: 'https://wa.me/5491112345678',       color: '#25D366' },
  { key: 'pinterest', label: 'Pinterest',  placeholder: 'https://pinterest.com/tuempresa',   color: '#E60023' },
  { key: 'threads',   label: 'Threads',    placeholder: 'https://threads.net/@tuempresa',    color: '#101010' },
];

const ManageCompanyWall = () => {
  const { currentCompany } = useAuth();
  const companyId = currentCompany?.companyId;
  const formRef = useRef(null);

  const [activeTab, setActiveTab] = useState('updates');

  // ── novedades ─────────────────────────────────────────────────────────────
  const [updates, setUpdates] = useState([]);
  const [loadingUpdates, setLoadingUpdates] = useState(true);
  const [form, setForm] = useState({ title: '', content: '', imageUrl: '' });
  const [editingId, setEditingId] = useState(null);
  const [savingUpdate, setSavingUpdate] = useState(false);
  const [publishingId, setPublishingId] = useState(null);
  const [deletingId, setDeletingId] = useState(null);
  const [formErrors, setFormErrors] = useState({});

  // ── perfil público ────────────────────────────────────────────────────────
  const [profile, setProfile] = useState({
    description:       '',
    websiteUrl:        '',
    phone:             '',
    contactEmail:      '',
    profilePictureUrl: '',
    coverPictureUrl:   '',
  });
  const [savingProfile, setSavingProfile] = useState(false);

  // ── FAQs ──────────────────────────────────────────────────────────────────
  const [faqs, setFaqs] = useState([]);
  const [loadingFaqs, setLoadingFaqs] = useState(false);
  const [faqForm, setFaqForm] = useState({ question: '', answer: '' });
  const [faqEditingId, setFaqEditingId] = useState(null);
  const [savingFaq, setSavingFaq] = useState(false);
  const [deletingFaqId, setDeletingFaqId] = useState(null);
  const [presetFaqs, setPresetFaqs] = useState([]);
  const [loadingPresets, setLoadingPresets] = useState(false);

  // ── Redes sociales ────────────────────────────────────────────────────────
  const [socialLinks, setSocialLinks] = useState({});
  const [loadingSocial, setLoadingSocial] = useState(false);
  const [savingSocial, setSavingSocial] = useState(false);

  // ── Image uploads ─────────────────────────────────────────────────────────
  const [uploadingImage, setUploadingImage] = useState(null); // 'profilePictureUrl' | 'coverPictureUrl' | null

  // ── Link de reservas / QR ─────────────────────────────────────────────────
  const [qrImages, setQrImages] = useState({});  // { company: dataUrl, [branchId]: dataUrl }
  const [copiedKey, setCopiedKey] = useState(null);
  const [bookingCompany, setBookingCompany] = useState(null);
  const [loadingBookingData, setLoadingBookingData] = useState(false);

  useEffect(() => {
    if (companyId) loadUpdates();
  }, [companyId]);

  useEffect(() => {
    if (companyId && activeTab === 'faqs') {
      loadFaqs();
      loadPresetFaqs();
    }
  }, [activeTab, companyId]);

  useEffect(() => {
    if (companyId && activeTab === 'social') {
      loadSocialLinks();
    }
  }, [activeTab, companyId]);

  useEffect(() => {
    if (companyId && activeTab === 'booking' && !bookingCompany && !loadingBookingData) {
      setLoadingBookingData(true);
      publicCompaniesAPI.getById(companyId)
        .then(data => setBookingCompany(data))
        .catch(() => showToast('Error al cargar datos de sucursales', 'error'))
        .finally(() => setLoadingBookingData(false));
    }
  }, [activeTab, companyId]);

  const loadUpdates = async () => {
    try {
      setLoadingUpdates(true);
      const data = await companyWallOwnerAPI.listUpdates(companyId);
      setUpdates(data || []);
    } catch {
      showToast('Error al cargar novedades', 'error');
    } finally {
      setLoadingUpdates(false);
    }
  };

  // ── FAQ helpers ───────────────────────────────────────────────────────────

  const loadFaqs = async () => {
    try {
      setLoadingFaqs(true);
      const data = await companyFAQAPI.list(companyId);
      setFaqs(data || []);
    } catch {
      showToast('Error al cargar FAQs', 'error');
    } finally {
      setLoadingFaqs(false);
    }
  };

  const loadPresetFaqs = async () => {
    try {
      setLoadingPresets(true);
      const data = await companyFAQAPI.listPresets(companyId);
      setPresetFaqs(data || []);
    } catch {
      showToast('Error al cargar preguntas sugeridas', 'error');
    } finally {
      setLoadingPresets(false);
    }
  };

  const handleTogglePreset = async (preset) => {
    try {
      await companyFAQAPI.togglePresetVisibility(companyId, preset.presetKey, !preset.hidden);
      setPresetFaqs((prev) =>
        prev.map((p) =>
          p.presetKey === preset.presetKey ? { ...p, hidden: !p.hidden } : p
        )
      );
      const newHidden = !preset.hidden;
      showToast(newHidden ? 'Oculta del muro público' : 'Visible en el muro público', 'success');
    } catch {
      showToast('Error al actualizar la pregunta sugerida', 'error');
    }
  };

  const handleSubmitFaq = async (e) => {
    e.preventDefault();
    if (!faqForm.question.trim() || !faqForm.answer.trim()) {
      showToast('La pregunta y la respuesta son obligatorias', 'error');
      return;
    }
    if (!faqEditingId && faqs.length >= 20) {
      showToast('Máximo 20 preguntas propias. Ocultá o eliminá alguna para agregar otra.', 'error');
      return;
    }
    setSavingFaq(true);
    try {
      if (faqEditingId) {
        const updated = await companyFAQAPI.update(companyId, faqEditingId, faqForm);
        setFaqs((prev) => prev.map((f) => (f.id === faqEditingId ? updated : f)));
        showToast('Pregunta actualizada', 'success');
      } else {
        const created = await companyFAQAPI.create(companyId, { ...faqForm, isActive: true });
        setFaqs((prev) => [...prev, created]);
        showToast('Pregunta agregada', 'success');
      }
      setFaqForm({ question: '', answer: '' });
      setFaqEditingId(null);
    } catch {
      showToast('Error al guardar la pregunta', 'error');
    } finally {
      setSavingFaq(false);
    }
  };

  const handleDeleteFaq = async (faqId) => {
    const ok = await showConfirm('¿Eliminar esta pregunta frecuente?');
    if (!ok) return;
    setDeletingFaqId(faqId);
    try {
      await companyFAQAPI.remove(companyId, faqId);
      setFaqs((prev) => prev.filter((f) => f.id !== faqId));
      showToast('Pregunta eliminada', 'success');
    } catch {
      showToast('Error al eliminar la pregunta', 'error');
    } finally {
      setDeletingFaqId(null);
    }
  };

  const handleToggleFaqActive = async (faq) => {
    try {
      const updated = await companyFAQAPI.update(companyId, faq.id, {
        question: faq.question,
        answer: faq.answer,
        displayOrder: faq.displayOrder,
        isActive: !faq.isActive,
      });
      setFaqs((prev) => prev.map((f) => (f.id === faq.id ? updated : f)));
      showToast(updated.isActive ? 'Pregunta activada' : 'Pregunta oculta', 'success');
    } catch {
      showToast('Error al actualizar visibilidad', 'error');
    }
  };

  // ── Social links helpers ──────────────────────────────────────────────────

  const loadSocialLinks = async () => {
    try {
      setLoadingSocial(true);
      const data = await companySocialLinksAPI.get(companyId);
      setSocialLinks(data || {});
    } catch {
      showToast('Error al cargar redes sociales', 'error');
    } finally {
      setLoadingSocial(false);
    }
  };

  const handleSaveSocialLinks = async (e) => {
    e.preventDefault();
    setSavingSocial(true);
    try {
      await companySocialLinksAPI.update(companyId, socialLinks);
      showToast(' Redes sociales actualizadas', 'success');
    } catch {
      showToast('Error al guardar redes sociales', 'error');
    } finally {
      setSavingSocial(false);
    }
  };

  // ── Booking link / QR helpers ─────────────────────────────────────────────

  const getBookingBaseUrl = () =>
    (import.meta.env.VITE_APP_BASE_URL || window.location.origin);

  const getCompanyBookingUrl = () =>
    `${getBookingBaseUrl()}/reservar/${companyId}`;

  const getBranchBookingUrl = (branchId) =>
    `${getBookingBaseUrl()}/reservar/${companyId}/sucursal/${branchId}`;

  /**
   * Genera un QR como data URL.
   * Intenta usar el paquete 'qrcode' (instalar: npm install qrcode).
   * Si no está disponible, usa la API pública de qrserver.com como fallback.
   */
  const generateQR = async (url, key) => {
    if (qrImages[key]) return qrImages[key]; // cache
    try {
      const QRCode = (await import('qrcode')).default;
      const dataUrl = await QRCode.toDataURL(url, {
        width: 400, margin: 2,
        color: { dark: '#000000', light: '#ffffff' },
      });
      setQrImages((prev) => ({ ...prev, [key]: dataUrl }));
      return dataUrl;
    } catch {
      // Fallback: API pública — soporta visualización pero no descarga directa
      const fallbackUrl = `https://api.qrserver.com/v1/create-qr-code/?size=400x400&margin=10&data=${encodeURIComponent(url)}`;
      setQrImages((prev) => ({ ...prev, [key]: fallbackUrl }));
      return fallbackUrl;
    }
  };

  const handleShowQR = async (url, key) => {
    await generateQR(url, key);
  };

  const handleDownloadQR = async (url, filename) => {
    const dataUrl = await generateQR(url, filename);
    if (dataUrl.startsWith('data:')) {
      const link = document.createElement('a');
      link.href = dataUrl;
      link.download = `${filename}.png`;
      link.click();
    } else {
      // Fallback: abrir en nueva pestaña para que el usuario lo guarde manualmente
      window.open(dataUrl, '_blank');
    }
  };

  const handleCopyUrl = async (url, key) => {
    try {
      await navigator.clipboard.writeText(url);
      setCopiedKey(key);
      setTimeout(() => setCopiedKey(null), 2000);
    } catch {
      showToast('No se pudo copiar el link', 'error');
    }
  };

  // ── helpers ───────────────────────────────────────────────────────────────

  const validateForm = () => {
    const errors = {};
    if (!form.title.trim()) errors.title = 'El título es obligatorio';
    else if (form.title.length > 255) errors.title = 'Máximo 255 caracteres';
    if (!form.content.trim()) errors.content = 'El contenido es obligatorio';
    setFormErrors(errors);
    return Object.keys(errors).length === 0;
  };

  const resetForm = () => {
    setForm({ title: '', content: '', imageUrl: '' });
    setEditingId(null);
    setFormErrors({});
  };

  const handleEdit = (update) => {
    setForm({ title: update.title, content: update.content, imageUrl: update.imageUrl || '' });
    setEditingId(update.id);
    setFormErrors({});
    setActiveTab('updates');
    setTimeout(() => {
      formRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }, 50);
  };

  const handleSubmitUpdate = async (e) => {
    e.preventDefault();
    if (!validateForm()) return;
    setSavingUpdate(true);
    try {
      if (editingId) {
        const updated = await companyWallOwnerAPI.editUpdate(companyId, editingId, form);
        setUpdates((prev) => prev.map((u) => (u.id === editingId ? updated : u)));
        showToast('Novedad actualizada', 'success');
      } else {
        const created = await companyWallOwnerAPI.createUpdate(companyId, form);
        setUpdates((prev) => [created, ...prev]);
        showToast('Borrador guardado', 'success');
      }
      resetForm();
    } catch {
      showToast('Error al guardar la novedad', 'error');
    } finally {
      setSavingUpdate(false);
    }
  };

  const handlePublish = async (updateId) => {
    setPublishingId(updateId);
    try {
      const published = await companyWallOwnerAPI.publishUpdate(companyId, updateId);
      setUpdates((prev) => prev.map((u) => (u.id === updateId ? published : u)));
      showToast(' Novedad publicada. Tus seguidores serán notificados.', 'success');
    } catch {
      showToast('Error al publicar', 'error');
    } finally {
      setPublishingId(null);
    }
  };

  const handleDelete = async (updateId) => {
    if (!await showConfirm('¿Eliminar esta novedad? Esta acción no se puede deshacer.', { title: 'Eliminar novedad', confirmText: 'Eliminar', danger: true })) return;
    setDeletingId(updateId);
    try {
      await companyWallOwnerAPI.deleteUpdate(companyId, updateId);
      setUpdates((prev) => prev.filter((u) => u.id !== updateId));
      if (editingId === updateId) resetForm();
      showToast('Novedad eliminada', 'success');
    } catch {
      showToast('Error al eliminar', 'error');
    } finally {
      setDeletingId(null);
    }
  };

  const handleImageUpload = async (fieldKey, file) => {
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) {
      showToast('El archivo supera el máximo de 2 MB', 'error');
      return;
    }
    setUploadingImage(fieldKey);
    try {
      const result = await imageUploadAPI.uploadImage(companyId, file);
      setProfile((p) => ({ ...p, [fieldKey]: result.url }));
      showToast('Imagen subida correctamente', 'success');
    } catch (err) {
      showToast(err.message || 'Error al subir la imagen', 'error');
    } finally {
      setUploadingImage(null);
    }
  };

  const handleSaveProfile = async (e) => {
    e.preventDefault();
    setSavingProfile(true);
    try {
      await companyWallOwnerAPI.updateProfile(companyId, profile);
      showToast('Perfil actualizado correctamente', 'success');
    } catch {
      showToast('Error al guardar el perfil', 'error');
    } finally {
      setSavingProfile(false);
    }
  };

  if (!companyId) {
    return (
      <div className="mcw-page--empty">
        No se encontró una empresa asociada a tu cuenta.
      </div>
    );
  }

  // ── sub-componentes ───────────────────────────────────────────────────────

  const StatusBadge = ({ published }) => (
    <span className={published ? 'mcw-status-badge--published' : 'mcw-status-badge--draft'}>
      {published ? 'Publicada' : 'Borrador'}
    </span>
  );

  const FieldError = ({ msg }) => msg
    ? <span className="mcw-field-error">{msg}</span>
    : null;

  const Label = ({ children, required }) => (
    <label className="mcw-label">
      {children}{required && <span className="mcw-label__required">*</span>}
    </label>
  );

  // Stats rápidas
  const published = updates.filter((u) => u.isPublished).length;
  const drafts = updates.length - published;

  return (
    <div className="mcw-page">

      {/* ── Header ─────────────────────────────────────────────────────── */}
      <div className="mcw-header">
        <h1 className="mcw-header__title">Mi Muro Público</h1>
        <p className="mcw-header__subtitle">
          Publicá novedades para tus seguidores y completá el perfil público de tu empresa.
        </p>

        {/* Stat pills */}
        {updates.length > 0 && (
          <div className="mcw-stat-pills">
            <span className="mcw-stat-pill--published">
              {published} publicada{published !== 1 ? 's' : ''}
            </span>
            <span className="mcw-stat-pill--draft">
              {drafts} borrador{drafts !== 1 ? 'es' : ''}
            </span>
          </div>
        )}
      </div>

      {/* ── Tabs ───────────────────────────────────────────────────────── */}
      <div className="mcw-tabs">
        {TABS.map(({ id, label }) => (
          <button
            key={id}
            onClick={() => setActiveTab(id)}
            className={`mcw-tab ${activeTab === id ? 'mcw-tab--active' : ''}`}
          >
            {label}
          </button>
        ))}
      </div>

      {/* ═══════════════════════════════════════════════════════════════
          TAB: NOVEDADES
      ═══════════════════════════════════════════════════════════════ */}
      {activeTab === 'updates' && (
        <>
          {/* Formulario */}
          <div ref={formRef} className="mcw-card">
            <h2 className="mcw-card__title">
              {editingId ? ' Editando novedad' : ' Nueva Novedad'}
            </h2>

            <form onSubmit={handleSubmitUpdate}>
              <div className="mcw-form-col">
                {/* Título */}
                <div>
                  <Label required>Título</Label>
                  <input
                    value={form.title}
                    onChange={(e) => setForm((f) => ({ ...f, title: e.target.value }))}
                    placeholder="Ej: Nuevo servicio disponible, Cambio de horarios, Promoción…"
                    className={`mcw-input ${formErrors.title ? 'mcw-input--error' : ''}`}
                  />
                  <FieldError msg={formErrors.title} />
                  <span className="mcw-field-count">{form.title.length}/255</span>
                </div>

                {/* Contenido */}
                <div>
                  <Label required>Contenido</Label>
                  <textarea
                    value={form.content}
                    onChange={(e) => setForm((f) => ({ ...f, content: e.target.value }))}
                    placeholder="Describí la novedad en detalle. Los saltos de línea se respetan."
                    className={`mcw-input mcw-textarea ${formErrors.content ? 'mcw-input--error' : ''}`}
                    rows={5}
                  />
                  <FieldError msg={formErrors.content} />
                </div>

                {/* URL de imagen */}
                <div>
                  <Label>URL de imagen (opcional)</Label>
                  <input
                    value={form.imageUrl}
                    onChange={(e) => setForm((f) => ({ ...f, imageUrl: e.target.value }))}
                    placeholder="https://…"
                    className="mcw-input"
                    type="url"
                  />
                  {form.imageUrl && (
                    <div className="mcw-img-preview-thumb">
                      <img
                        src={form.imageUrl}
                        alt="preview"
                        onError={(e) => { e.currentTarget.style.display = 'none'; }}
                      />
                    </div>
                  )}
                </div>

                {/* Acciones */}
                <div className="mcw-form-actions">
                  <button type="submit" disabled={savingUpdate} className="mcw-btn-primary">
                    {savingUpdate ? 'Guardando…' : editingId ? 'Actualizar Borrador' : 'Guardar Borrador'}
                  </button>
                  {editingId && (
                    <button type="button" onClick={resetForm} className="mcw-btn-secondary">
                      Cancelar
                    </button>
                  )}
                </div>

                <p className="mcw-field-hint">
                   Las novedades se guardan como borradores. Al publicar, todos los usuarios que tienen tu empresa en favoritos recibirán una notificación.
                </p>
              </div>
            </form>
          </div>

          {/* Lista */}
          {loadingUpdates ? (
            <div className="mcw-loading-center"><LoadingSpinner /></div>
          ) : updates.length === 0 ? (
            <div className="mcw-empty-updates">
              <div className="mcw-empty-updates__icon"></div>
              <div className="mcw-empty-updates__label">No hay novedades todavía</div>
              <div className="mcw-empty-updates__hint">Creá tu primera novedad arriba.</div>
            </div>
          ) : (
            <div className="mcw-update-list">
              {updates.map((u) => (
                <div
                  key={u.id}
                  className={`mcw-update-item ${editingId === u.id ? 'mcw-update-item--editing' : ''}`}
                >
                  {u.imageUrl && (
                    <img
                      src={u.imageUrl}
                      alt={u.title}
                      className="mcw-update-item__img"
                    />
                  )}
                  <div className="mcw-update-item__body">
                    <div className="mcw-update-item__header">
                      <div className="mcw-update-item__info">
                        <div className="mcw-update-item__title-row">
                          <span className="mcw-update-item__title">{u.title}</span>
                          <StatusBadge published={u.isPublished} />
                        </div>
                        <p className="mcw-update-item__excerpt">
                          {u.content.length > 100 ? u.content.slice(0, 100) + '…' : u.content}
                        </p>
                        {u.publishedAt && (
                          <span className="mcw-update-item__meta">
                            Publicada: {new Date(u.publishedAt).toLocaleDateString('es-AR', { day: 'numeric', month: 'short', year: 'numeric' })}
                          </span>
                        )}
                        {!u.isPublished && (
                          <span className="mcw-update-item__meta">
                            Creada: {new Date(u.createdAt).toLocaleDateString('es-AR')}
                          </span>
                        )}
                      </div>

                      {/* Acciones */}
                      <div className="mcw-update-item__actions">
                        {!u.isPublished && (
                          <button
                            onClick={() => handlePublish(u.id)}
                            disabled={!!publishingId}
                            className="mcw-btn-publish"
                          >
                            {publishingId === u.id ? '…' : ' Publicar'}
                          </button>
                        )}
                        <button onClick={() => handleEdit(u)} className="mcw-btn-ghost">

                        </button>
                        <button
                          onClick={() => handleDelete(u.id)}
                          disabled={deletingId === u.id}
                          className="mcw-btn-danger"
                        >
                          {deletingId === u.id ? '…' : ''}
                        </button>
                      </div>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </>
      )}

      {/* ═══════════════════════════════════════════════════════════════
          TAB: PERFIL PÚBLICO
      ═══════════════════════════════════════════════════════════════ */}
      {activeTab === 'profile' && (
        <div className="mcw-card">
          <p className="mcw-profile-intro">
            Esta información se muestra públicamente en el perfil de tu empresa. Completala para generar confianza en tus clientes.
          </p>

          <form onSubmit={handleSaveProfile}>
            <div className="mcw-form-col">

              <div>
                <Label>Descripción pública</Label>
                <textarea
                  value={profile.description}
                  onChange={(e) => setProfile((p) => ({ ...p, description: e.target.value }))}
                  rows={4}
                  placeholder="Contá de qué se trata tu empresa, qué servicios ofrecés, qué te hace especial…"
                  className="mcw-input mcw-textarea"
                />
              </div>

              {[
                { key: 'websiteUrl',   label: 'Sitio web',                 placeholder: 'https://miempresa.com',  type: 'url'   },
                { key: 'phone',        label: 'Teléfono de contacto',      placeholder: '+54 9 11 1234-5678',     type: 'tel'   },
                { key: 'contactEmail', label: 'Email de contacto público', placeholder: 'contacto@miempresa.com', type: 'email' },
              ].map(({ key, label, placeholder, type }) => (
                <div key={key}>
                  <Label>{label}</Label>
                  <input
                    type={type}
                    value={profile[key]}
                    onChange={(e) => setProfile((p) => ({ ...p, [key]: e.target.value }))}
                    placeholder={placeholder}
                    className="mcw-input"
                  />
                </div>
              ))}

              {/* Image upload fields: profile picture + cover */}
              {[
                { key: 'profilePictureUrl', label: 'Foto de perfil',  hint: 'JPG/PNG/WebP, máx. 2 MB', circle: true  },
                { key: 'coverPictureUrl',   label: 'Foto de portada', hint: 'JPG/PNG/WebP, máx. 2 MB — ideal 1200×300 px', circle: false },
              ].map(({ key, label, hint, circle }) => (
                <div key={key}>
                  <Label>{label}</Label>
                  {/* File upload */}
                  <div className="mcw-upload-row">
                    <label className={`mcw-upload-btn ${uploadingImage === key ? 'mcw-upload-btn--disabled' : ''}`}>
                      {uploadingImage === key ? 'Subiendo…' : 'Subir imagen'}
                      <input
                        type="file"
                        accept="image/*"
                        disabled={!!uploadingImage}
                        className="mcw-file-input-hidden"
                        onChange={(e) => {
                          if (e.target.files && e.target.files[0]) {
                            handleImageUpload(key, e.target.files[0]);
                          }
                        }}
                      />
                    </label>
                    <span className="mcw-upload-hint">{hint}</span>
                  </div>
                  {/* URL fallback */}
                  <input
                    type="url"
                    value={profile[key]}
                    onChange={(e) => setProfile((p) => ({ ...p, [key]: e.target.value }))}
                    placeholder="O pegá una URL de imagen…"
                    className="mcw-input"
                  />
                  {/* Preview */}
                  {profile[key] && (
                    <div className="mcw-img-preview">
                      <img
                        src={profile[key]}
                        alt="preview"
                        className={circle ? 'mcw-img-preview__circle' : 'mcw-img-preview__cover'}
                        onError={(e) => { e.currentTarget.style.display = 'none'; }}
                      />
                    </div>
                  )}
                </div>
              ))}

              <button type="submit" disabled={savingProfile} className="mcw-btn-primary mcw-btn-primary--start">
                {savingProfile ? 'Guardando…' : 'Guardar Perfil'}
              </button>
            </div>
          </form>
        </div>
      )}

      {/* ── TAB: FAQs ──────────────────────────────────────────────────────── */}
      {activeTab === 'faqs' && (
        <div>
          {/* Presets VINDA */}
          <div className="mcw-card--lg">
            <h3 className="mcw-card__title">Preguntas sugeridas (VINDA)</h3>
            <p className="mcw-profile-intro">
              Se generan según la configuración de tu negocio (cancelaciones, última hora, etc.). Podés ocultar las que no quieras mostrar. El texto se actualiza solo si cambiás esas reglas.
            </p>
            {loadingPresets ? (
              <LoadingSpinner />
            ) : (
              <div className="mcw-form-col">
                {presetFaqs.map((p) => (
                  <div
                    key={p.presetKey}
                    className={`mcw-preset-item ${p.hidden ? 'mcw-preset-item--hidden' : ''}`}
                  >
                    <div className="mcw-preset-item__row">
                      <div className="mcw-flex-1">
                        <div className="mcw-preset-item__question">{p.question}</div>
                        <div className="mcw-preset-item__answer">{p.answer}</div>
                        <div className="mcw-preset-item__meta">
                          {p.viewCount ?? 0} vistas · {p.presetKey}
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => handleTogglePreset(p)}
                        className={p.hidden ? 'mcw-btn-toggle--hidden' : 'mcw-btn-toggle--visible'}
                      >
                        {p.hidden ? 'Mostrar' : 'Ocultar'}
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          {faqs.length === 0 && (
            <div className="mcw-faq-ideas">
              <strong>Ideas para tus primeras preguntas:</strong> horarios de atención, estacionamiento, política de mascotas,
              qué llevar al turno, o cómo reprogramar. Escribí las que más te preguntan los clientes.
            </div>
          )}

          {/* Formulario nueva / editar FAQ */}
          <div className="mcw-card--lg">
            <div className="mcw-faq-header">
              <h3 className="mcw-card__title">
                {faqEditingId ? 'Editar pregunta propia' : 'Nueva pregunta propia'}
              </h3>
              <span className={`mcw-faq-count ${faqs.length >= 20 ? 'mcw-faq-count--limit' : 'mcw-faq-count--ok'}`}>
                {faqs.length}/20 preguntas propias
              </span>
            </div>
            <form onSubmit={handleSubmitFaq} className="mcw-faq-form">
              <div>
                <Label>Pregunta *</Label>
                <input
                  type="text"
                  value={faqForm.question}
                  onChange={(e) => setFaqForm((f) => ({ ...f, question: e.target.value }))}
                  placeholder="¿Cuáles son los horarios de atención?"
                  maxLength={500}
                  className="mcw-input"
                />
                <span className="mcw-field-count">
                  {faqForm.question.length}/500
                </span>
              </div>
              <div>
                <Label>Respuesta *</Label>
                <textarea
                  value={faqForm.answer}
                  onChange={(e) => setFaqForm((f) => ({ ...f, answer: e.target.value }))}
                  placeholder="Atendemos de lunes a viernes de 9 a 18 hs..."
                  rows={4}
                  className="mcw-input mcw-textarea"
                />
              </div>
              <div className="mcw-form-actions">
                <button
                  type="submit"
                  disabled={savingFaq || (!faqEditingId && faqs.length >= 20)}
                  className="mcw-btn-primary"
                >
                  {savingFaq ? 'Guardando…' : faqEditingId ? 'Guardar cambios' : 'Agregar pregunta'}
                </button>
                {faqEditingId && (
                  <button
                    type="button"
                    onClick={() => { setFaqEditingId(null); setFaqForm({ question: '', answer: '' }); }}
                    className="mcw-btn-secondary"
                  >
                    Cancelar
                  </button>
                )}
              </div>
            </form>
          </div>

          {/* Lista de FAQs */}
          {loadingFaqs ? (
            <LoadingSpinner />
          ) : faqs.length === 0 ? (
            <div className="mcw-empty-list">
              No hay preguntas frecuentes. Agregá la primera arriba.
            </div>
          ) : (
            <div className="mcw-form-col">
              {faqs.map((faq) => (
                <div key={faq.id} className={`mcw-faq-item ${!faq.isActive ? 'mcw-faq-item--inactive' : ''}`}>
                  <div className="mcw-faq-item__row">
                    <div className="mcw-flex-1">
                      <p className="mcw-faq-item__question">{faq.question}</p>
                      <p className="mcw-faq-item__answer">{faq.answer}</p>
                    </div>
                    <div className="mcw-faq-item__actions">
                      <button
                        onClick={() => handleToggleFaqActive(faq)}
                        title={faq.isActive ? 'Ocultar del muro' : 'Mostrar en el muro'}
                        className={faq.isActive ? 'mcw-btn-toggle--visible' : 'mcw-btn-toggle--hidden'}
                      >
                        {faq.isActive ? ' Visible' : ' Oculta'}
                      </button>
                      <button
                        onClick={() => {
                          setFaqEditingId(faq.id);
                          setFaqForm({ question: faq.question, answer: faq.answer });
                          window.scrollTo({ top: 0, behavior: 'smooth' });
                        }}
                        className="mcw-btn-ghost"
                      >
                         Editar
                      </button>
                      <button
                        onClick={() => handleDeleteFaq(faq.id)}
                        disabled={deletingFaqId === faq.id}
                        className="mcw-btn-danger"
                      >
                        {deletingFaqId === faq.id ? '…' : ''}
                      </button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* ── TAB: Redes Sociales ─────────────────────────────────────────────── */}
      {activeTab === 'social' && (
        <div>
          <p className="mcw-social-intro">
            Ingresá la URL completa de cada red social que quieras mostrar en tu perfil público. Dejá en blanco las que no uses.
          </p>

          {loadingSocial ? (
            <LoadingSpinner />
          ) : (
            <form onSubmit={handleSaveSocialLinks} className="mcw-social-form">
              {SOCIAL_PLATFORMS.map(({ key, label, placeholder, color }) => (
                <div key={key} className="mcw-social-row">
                  {/* Ícono de plataforma — brand color se mantiene como inline, es color de marca de tercero */}
                  <div className="mcw-social-icon" style={{ background: color }}>
                    <SocialIcon platform={key} />
                  </div>
                  <div className="mcw-social-field">
                    <label className="mcw-social-label">{label}</label>
                    <input
                      type="url"
                      value={socialLinks[key] || ''}
                      onChange={(e) => setSocialLinks((prev) => ({ ...prev, [key]: e.target.value }))}
                      placeholder={placeholder}
                      className="mcw-input"
                    />
                  </div>
                  {socialLinks[key] && (
                    <a
                      href={socialLinks[key]}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="mcw-social-link"
                      title="Ver enlace"
                    >

                    </a>
                  )}
                </div>
              ))}

              <button
                type="submit"
                disabled={savingSocial}
                className="mcw-btn-primary mcw-btn-primary--start-mt"
              >
                {savingSocial ? 'Guardando…' : 'Guardar Redes Sociales'}
              </button>
            </form>
          )}
        </div>
      )}

      {/* ── TAB: Link de Reservas ────────────────────────────────────────── */}
      {activeTab === 'booking' && (
        <div>
          <p className="mcw-booking-intro">
            Compartí este link en tus redes sociales, bio de Instagram, WhatsApp Business o imprimí el QR para pegarlo en tu local.
            Los clientes que lo usen irán directo al flujo de reserva sin tener que buscar tu empresa.
          </p>

          <BookingLinkCard
            label=" Link de la empresa"
            sublabel="Para compartir en redes. Si tenés varias sucursales, el cliente podrá elegir."
            url={getCompanyBookingUrl()}
            qrKey="company"
            qrSrc={qrImages['company']}
            copied={copiedKey === 'company'}
            onCopy={() => handleCopyUrl(getCompanyBookingUrl(), 'company')}
            onShowQR={() => handleShowQR(getCompanyBookingUrl(), 'company')}
            onDownloadQR={() => handleDownloadQR(getCompanyBookingUrl(), `qr-vinda-empresa`)}
          />

          {/* Una card por sucursal */}
          {loadingBookingData ? (
            <div className="mcw-booking-loading"><LoadingSpinner /></div>
          ) : (bookingCompany?.branches || []).filter(b => b.isActive !== false).length > 0 ? (
            <>
              <div className="mcw-branch-section-label">QR por sucursal</div>
              <div className="mcw-branch-list">
                {(bookingCompany?.branches || []).filter(b => b.isActive !== false).map((branch) => (
                  <BookingLinkCard
                    key={branch.id}
                    label={` ${branch.name}`}
                    sublabel={branch.address || 'Para pegar en la recepción del local'}
                    url={getBranchBookingUrl(branch.id)}
                    qrKey={`branch-${branch.id}`}
                    qrSrc={qrImages[`branch-${branch.id}`]}
                    copied={copiedKey === `branch-${branch.id}`}
                    onCopy={() => handleCopyUrl(getBranchBookingUrl(branch.id), `branch-${branch.id}`)}
                    onShowQR={() => handleShowQR(getBranchBookingUrl(branch.id), `branch-${branch.id}`)}
                    onDownloadQR={() => handleDownloadQR(getBranchBookingUrl(branch.id), `qr-vinda-${branch.name.replace(/\s+/g, '-').toLowerCase()}`)}
                  />
                ))}
              </div>
            </>
          ) : (
            <div className="mcw-no-branches">
              Los QR por sucursal estarán disponibles una vez que cargues tus sucursales en el sistema.
            </div>
          )}

          <div className="mcw-tip">
            <strong> Tip:</strong> Para descargar los QR en alta calidad, ejecutá <code>npm install qrcode</code> en el proyecto.
            Por ahora se abre en una nueva pestaña donde podés guardarlo.
          </div>
        </div>
      )}
    </div>
  );
};

// Sub-componente: card de link + QR
const BookingLinkCard = ({ label, sublabel, url, qrKey, qrSrc, copied, onCopy, onShowQR, onDownloadQR }) => (
  <div className="mcw-booking-card">
    <div className="mcw-booking-card__header">
      <div className="mcw-booking-card__label">{label}</div>
      {sublabel && <div className="mcw-booking-card__sublabel">{sublabel}</div>}
    </div>

    {/* URL display + copy */}
    <div className="mcw-booking-card__url-row">
      <div className="mcw-booking-card__url">{url}</div>
      <button
        onClick={onCopy}
        className={`mcw-booking-card__copy-btn ${copied ? 'mcw-booking-card__copy-btn--copied' : ''}`}
      >
        {copied ? ' Copiado' : 'Copiar link'}
      </button>
    </div>

    {/* Acciones de QR */}
    <div className="mcw-booking-card__qr-actions">
      <button onClick={onShowQR} className="mcw-booking-card__qr-btn">
        {qrSrc ? ' Actualizar QR' : ' Generar QR'}
      </button>
      {qrSrc && (
        <button onClick={onDownloadQR} className="mcw-booking-card__qr-btn">
          ⬇ Descargar PNG
        </button>
      )}
    </div>

    {/* QR preview */}
    {qrSrc && (
      <div className="mcw-qr-preview">
        <div className="mcw-qr-preview__inner">
          <img
            src={qrSrc}
            alt={`QR ${label}`}
            width={180}
            height={180}
            className="mcw-qr-preview__img"
          />
        </div>
      </div>
    )}
  </div>
);

// Íconos SVG simples para cada plataforma
const SocialIcon = ({ platform }) => {
  const icons = {
    instagram: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        <rect x="2" y="2" width="20" height="20" rx="5" ry="5"/>
        <circle cx="12" cy="12" r="4"/>
        <circle cx="17.5" cy="6.5" r="1" fill="currentColor" stroke="none"/>
      </svg>
    ),
    facebook: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M18 2h-3a5 5 0 0 0-5 5v3H7v4h3v8h4v-8h3l1-4h-4V7a1 1 0 0 1 1-1h3z"/>
      </svg>
    ),
    twitter: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M18.244 2.25h3.308l-7.227 8.26 8.502 11.24H16.17l-5.214-6.817L4.99 21.75H1.68l7.73-8.835L1.254 2.25H8.08l4.713 6.231zm-1.161 17.52h1.833L7.084 4.126H5.117z"/>
      </svg>
    ),
    tiktok: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M19.59 6.69a4.83 4.83 0 0 1-3.77-4.25V2h-3.45v13.67a2.89 2.89 0 0 1-2.88 2.5 2.89 2.89 0 0 1-2.89-2.89 2.89 2.89 0 0 1 2.89-2.89c.28 0 .54.04.79.1V9.01a6.33 6.33 0 0 0-.79-.05 6.34 6.34 0 0 0-6.34 6.34 6.34 6.34 0 0 0 6.34 6.34 6.34 6.34 0 0 0 6.33-6.34V8.69a8.18 8.18 0 0 0 4.78 1.53V6.74a4.85 4.85 0 0 1-1.01-.05z"/>
      </svg>
    ),
    youtube: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M22.54 6.42a2.78 2.78 0 0 0-1.95-1.96C18.88 4 12 4 12 4s-6.88 0-8.59.46A2.78 2.78 0 0 0 1.46 6.42 29 29 0 0 0 1 12a29 29 0 0 0 .46 5.58 2.78 2.78 0 0 0 1.95 1.96C5.12 20 12 20 12 20s6.88 0 8.59-.46a2.78 2.78 0 0 0 1.95-1.96A29 29 0 0 0 23 12a29 29 0 0 0-.46-5.58z"/>
        <polygon points="9.75 15.02 15.5 12 9.75 8.98 9.75 15.02" fill="white"/>
      </svg>
    ),
    linkedin: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M16 8a6 6 0 0 1 6 6v7h-4v-7a2 2 0 0 0-2-2 2 2 0 0 0-2 2v7h-4v-7a6 6 0 0 1 6-6z"/>
        <rect x="2" y="9" width="4" height="12"/>
        <circle cx="4" cy="4" r="2"/>
      </svg>
    ),
    whatsapp: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 0 1-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 0 1-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 0 0-3.48-8.413z"/>
      </svg>
    ),
    pinterest: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M12 0C5.373 0 0 5.372 0 12c0 5.084 3.163 9.426 7.627 11.174-.105-.949-.2-2.405.042-3.441.218-.937 1.407-5.965 1.407-5.965s-.359-.719-.359-1.782c0-1.668.967-2.914 2.171-2.914 1.023 0 1.518.769 1.518 1.69 0 1.029-.655 2.568-.994 3.995-.283 1.194.599 2.169 1.777 2.169 2.133 0 3.772-2.249 3.772-5.495 0-2.873-2.064-4.882-5.012-4.882-3.414 0-5.418 2.561-5.418 5.207 0 1.031.397 2.138.893 2.738a.36.36 0 0 1 .083.345l-.333 1.36c-.053.22-.174.267-.402.161-1.499-.698-2.436-2.889-2.436-4.649 0-3.785 2.75-7.262 7.929-7.262 4.163 0 7.398 2.967 7.398 6.931 0 4.136-2.607 7.464-6.227 7.464-1.216 0-2.359-.632-2.75-1.378l-.748 2.853c-.271 1.043-1.002 2.35-1.492 3.146C9.57 23.812 10.763 24 12 24c6.627 0 12-5.373 12-12S18.627 0 12 0z"/>
      </svg>
    ),
    threads: (
      <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
        <path d="M12.186 24h-.007c-3.581-.024-6.334-1.205-8.184-3.509C2.35 18.44 1.5 15.586 1.5 12.068v-.136c0-3.54.857-6.406 2.542-8.517C5.881 1.19 8.636 0 12.179 0h.012c2.712.021 5.032.745 6.694 2.095 1.61 1.304 2.491 3.133 2.557 5.286l-3.553.032c-.047-1.044-.36-1.921-.948-2.609-.753-.888-1.908-1.34-3.468-1.355H12.2c-2.238.015-3.94.709-5.059 2.061-1.063 1.284-1.601 3.172-1.601 5.614v.136c0 2.43.543 4.317 1.613 5.607 1.12 1.346 2.82 2.03 5.046 2.03.08 0 .157 0 .237-.002 1.625-.03 2.878-.441 3.73-1.222.716-.656 1.155-1.617 1.204-2.74.046-.993-.125-1.797-.505-2.389-.352-.547-.876-.913-1.562-1.096-.135.824-.308 1.558-.521 2.198-.381 1.148-.93 2.028-1.642 2.618-.769.638-1.69.959-2.752.959-.992 0-1.889-.282-2.587-.815-.771-.59-1.202-1.457-1.202-2.445 0-2.085 1.648-3.491 4.212-3.691a13.2 13.2 0 0 1 2.196.038c-.054-.451-.185-.826-.39-1.12-.308-.439-.8-.676-1.42-.676h-.018c-.696.006-1.261.298-1.619.837-.208.31-.326.659-.352 1.04l-3.359-.237c.123-1.434.71-2.62 1.695-3.422.872-.712 1.999-1.087 3.267-1.087h.027c2.649.016 4.308 1.53 4.697 4.227 1.064.19 1.972.624 2.703 1.292.988.899 1.508 2.161 1.508 3.651 0 .12-.002.24-.007.362-.127 2.975-1.218 5.118-3.244 6.37-1.49.916-3.318 1.35-5.7 1.35z"/>
      </svg>
    ),
  };
  return icons[platform] || null;
};

export default ManageCompanyWall;
