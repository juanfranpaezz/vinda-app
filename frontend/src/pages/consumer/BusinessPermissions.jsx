import React, { useState, useEffect } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import { ArrowLeft, Lock, Info, CheckCircle, Building2 } from 'lucide-react';
import { getConsumerLinks, updatePermissions, grantConsent, revokeLink } from '../../api/consumerLinksAPI';
import { resolveBusinessByUsername } from '../../api/publicBusinessAPI';
import { showToast } from '../../utils/showToast';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import './BusinessPermissions.css';

/**
 * BusinessPermissions — consumer-side permission toggle screen (UX Flow C.2)
 *
 * Route: /consumer/permissions/:username
 * Deep-link handler: vinda://permissions/:username → web route
 *
 * Two states:
 *  1. LINKED — consumer already has a link with this business → show permission toggles
 *  2. NOT_LINKED — consumer arrived via deep-link to a new business → show grant-consent flow (F7-H2)
 */
const BusinessPermissions = () => {
  const { username } = useParams();
  const navigate = useNavigate();

  const [link, setLink] = useState(null);
  // Business data for the not-yet-linked flow (F7-H2): resolved via public API
  const [publicBusiness, setPublicBusiness] = useState(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  // true when consumer is not yet linked to this business
  const [isNotLinked, setIsNotLinked] = useState(false);
  // Revoke modal state — Ley 25.326 Art.14: consumer can withdraw consent at any time
  const [showRevokeModal, setShowRevokeModal] = useState(false);
  const [revoking, setRevoking] = useState(false);

  // Permission state — 7 toggles per C.2 wireframe
  const [permissions, setPermissions] = useState({
    allowDirectBooking: false,
    allowAiPropose: false,
    allowCancel: false,
    allowReschedule: false,
    allowShareHistory: false,
    allowReminderSend: false,
    allowPaymentCollection: false,
  });

  // Grant-consent initial permissions (simplified 3-toggle view per GrantConsentRequestDTO.GrantedPermissionsDTO)
  // [UX-LOCK] 3-toggle onboarding consent (not 7) — GrantConsentRequestDTO doc: "no abrumar al consumidor
  // con 7 toggles en el primer onboarding". See PO_DECISIONES_FEATURES.md#consumer-onboarding-consent
  const [grantPermissions, setGrantPermissions] = useState({
    canViewHistory: false,
    canReceiveNotifications: true,  // default true — reminder UX benefit is obvious, opt-out later
    canReceiveMarketing: false,
  });

  useEffect(() => {
    loadBusinessLink();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [username]);

  const loadBusinessLink = async () => {
    setLoading(true);
    try {
      // Resolve username → linkId by fetching all links and filtering
      // (backend does not have GET /consumer/links/by-username endpoint in Batch 2)
      const allLinks = await getConsumerLinks();
      const matchedLink = allLinks.find(l => l.companyUsername === username);

      if (!matchedLink) {
        // F7-H2: consumer arrived via deep-link to a business they are NOT yet linked to.
        // Instead of navigating away, load the public business profile and show grant-consent UI.
        try {
          const business = await resolveBusinessByUsername(username);
          setPublicBusiness(business);
          setIsNotLinked(true);
        } catch (resolveErr) {
          // Business not found or inactive — only now navigate away
          showToast('No se encontró ese negocio', 'error');
          navigate('/consumer/businesses');
        }
        return;
      }

      setLink(matchedLink);
      setPermissions({
        allowDirectBooking: matchedLink.allowDirectBooking,
        allowAiPropose: matchedLink.allowAiPropose,
        allowCancel: matchedLink.allowCancel,
        allowReschedule: matchedLink.allowReschedule,
        allowShareHistory: matchedLink.allowShareHistory,
        allowReminderSend: matchedLink.allowReminderSend,
        allowPaymentCollection: matchedLink.allowPaymentCollection,
      });
    } catch (err) {
      showToast(err.message || 'Error al cargar permisos', 'error');
    } finally {
      setLoading(false);
    }
  };

  /**
   * Handle grant-consent submission for a not-yet-linked business (F7-H2).
   * POST /api/consumer/consents — find-or-create link + ConsentRecord(GRANT, Ley 25.326).
   */
  const handleGrantConsent = async () => {
    setSaving(true);
    try {
      // companyId comes from the public business resolver — server-side ownership enforced by JWT
      const result = await grantConsent(
        publicBusiness.id,
        {
          canViewHistory: grantPermissions.canViewHistory,
          canReceiveNotifications: grantPermissions.canReceiveNotifications,
          canReceiveMarketing: grantPermissions.canReceiveMarketing,
        },
        'v1.0'
      );
      showToast(`¡Te vinculaste con ${publicBusiness.name}!`, 'success');
      // Transition from grant flow to full permission editor using the created link
      setLink(result);
      setPermissions({
        allowDirectBooking: result.allowDirectBooking,
        allowAiPropose: result.allowAiPropose,
        allowCancel: result.allowCancel,
        allowReschedule: result.allowReschedule,
        allowShareHistory: result.allowShareHistory,
        allowReminderSend: result.allowReminderSend,
        allowPaymentCollection: result.allowPaymentCollection,
      });
      setIsNotLinked(false);
      setPublicBusiness(null);
    } catch (err) {
      showToast(err.response?.data?.message || 'No se pudo completar el vínculo', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleToggle = async (permissionKey) => {
    const newValue = !permissions[permissionKey];
    const previousValue = permissions[permissionKey];

    // Optimistic update
    setPermissions(prev => ({ ...prev, [permissionKey]: newValue }));

    try {
      setSaving(true);
      // Partial update: only send the changed field
      const dto = { [permissionKey]: newValue };
      const updated = await updatePermissions(link.id, dto);

      // Sync all permissions from backend response (in case backend normalized/denied the change)
      setPermissions({
        allowDirectBooking: updated.allowDirectBooking,
        allowAiPropose: updated.allowAiPropose,
        allowCancel: updated.allowCancel,
        allowReschedule: updated.allowReschedule,
        allowShareHistory: updated.allowShareHistory,
        allowReminderSend: updated.allowReminderSend,
        allowPaymentCollection: updated.allowPaymentCollection,
      });

      showToast('Permiso actualizado', 'success');
    } catch (err) {
      // Rollback on error
      setPermissions(prev => ({ ...prev, [permissionKey]: previousValue }));
      showToast(err.message || 'No se pudo actualizar el permiso', 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleActivateAll = async () => {
    setSaving(true);
    try {
      // Activate all 7 permissions
      const dto = {
        allowDirectBooking: true,
        allowAiPropose: true,
        allowCancel: true,
        allowReschedule: true,
        allowShareHistory: true,
        allowReminderSend: true,
        allowPaymentCollection: true,
      };

      const updated = await updatePermissions(link.id, dto);
      setPermissions({
        allowDirectBooking: updated.allowDirectBooking,
        allowAiPropose: updated.allowAiPropose,
        allowCancel: updated.allowCancel,
        allowReschedule: updated.allowReschedule,
        allowShareHistory: updated.allowShareHistory,
        allowReminderSend: updated.allowReminderSend,
        allowPaymentCollection: updated.allowPaymentCollection,
      });

      showToast('Todos los permisos activados', 'success');
    } catch (err) {
      showToast(err.message || 'No se pudieron activar todos los permisos', 'error');
    } finally {
      setSaving(false);
    }
  };

  /**
   * Revoke consumer link — soft-delete via DELETE /api/consumer/links/{linkId}.
   * Fulfills Ley 25.326 Art.14: consumer right to withdraw consent at any time.
   * On 204 success: navigate to /consumer/businesses (link no longer exists).
   */
  const handleRevokeConfirm = async () => {
    setRevoking(true);
    try {
      await revokeLink(link.id);
      showToast('Desvinculado correctamente', 'success');
      navigate('/consumer/businesses');
    } catch (err) {
      showToast(err.response?.data?.message || 'No se pudo desvincular. Intentá de nuevo.', 'error');
      setRevoking(false);
      setShowRevokeModal(false);
    }
  };

  if (loading) {
    return (
      <div className="bp-page">
        <LoadingSpinner />
      </div>
    );
  }

  // F7-H2: Grant-consent flow — consumer not yet linked to this business
  if (isNotLinked && publicBusiness) {
    return (
      <div className="bp-page">
        <Link to="/consumer/businesses" className="bp-back-link">
          <ArrowLeft size={16} /> Mis negocios
        </Link>

        <div className="bp-header">
          {publicBusiness.profilePictureUrl ? (
            <img
              src={publicBusiness.profilePictureUrl}
              alt={publicBusiness.name}
              className="bp-logo"
            />
          ) : (
            <div className="bp-logo-placeholder">
              <Building2 size={32} />
            </div>
          )}
          <div>
            <h1 className="bp-title">Vincularte con {publicBusiness.name}</h1>
            <p className="bp-subtitle">@{publicBusiness.username}</p>
          </div>
        </div>

        {/* Consent intro — Ley 25.326 transparency */}
        <Card className="bp-privacy-notice">
          <Lock size={18} />
          <p>
            <strong>{publicBusiness.name}</strong> quiere acceder a tu cuenta para gestionar
            tus turnos. Elegí qué permités.
            <br />
            <span style={{ fontSize: '12px', color: 'var(--color-text-secondary)' }}>
              Podés revocar este vínculo en cualquier momento desde "Mis negocios".
            </span>
          </p>
        </Card>

        {/* [UX-LOCK] 3-toggle simplified consent (canViewHistory, canReceiveNotifications, canReceiveMarketing)
            in place of the full 7-toggle C.2 screen — avoids onboarding friction.
            See GrantConsentRequestDTO.GrantedPermissionsDTO Javadoc and PO_DECISIONES_FEATURES consumer-onboarding-consent. */}
        <div className="bp-permissions-list">
          <Card className="bp-permission-item">
            <div className="bp-permission-content">
              <div className="bp-permission-info">
                <label htmlFor="grant-history" className="bp-permission-label">
                  Ver historial de visitas
                </label>
                <p className="bp-permission-description">
                  El negocio puede ver tus visitas anteriores para personalizar tu atención
                </p>
              </div>
              <label className="bp-toggle">
                <input
                  id="grant-history"
                  type="checkbox"
                  checked={grantPermissions.canViewHistory}
                  onChange={() =>
                    setGrantPermissions(p => ({ ...p, canViewHistory: !p.canViewHistory }))
                  }
                />
                <span className="bp-toggle-slider"></span>
              </label>
            </div>
          </Card>

          <Card className="bp-permission-item">
            <div className="bp-permission-content">
              <div className="bp-permission-info">
                <label htmlFor="grant-notifications" className="bp-permission-label">
                  Recordatorios por WhatsApp
                </label>
                <p className="bp-permission-description">
                  Recibís recordatorios de turno y novedades desde este negocio
                </p>
              </div>
              <label className="bp-toggle">
                <input
                  id="grant-notifications"
                  type="checkbox"
                  checked={grantPermissions.canReceiveNotifications}
                  onChange={() =>
                    setGrantPermissions(p => ({
                      ...p,
                      canReceiveNotifications: !p.canReceiveNotifications,
                    }))
                  }
                />
                <span className="bp-toggle-slider"></span>
              </label>
            </div>
          </Card>

          <Card className="bp-permission-item">
            <div className="bp-permission-content">
              <div className="bp-permission-info">
                <label htmlFor="grant-marketing" className="bp-permission-label">
                  Comunicaciones y promociones
                </label>
                <p className="bp-permission-description">
                  El negocio puede enviarte ofertas y novedades especiales
                </p>
              </div>
              <label className="bp-toggle">
                <input
                  id="grant-marketing"
                  type="checkbox"
                  checked={grantPermissions.canReceiveMarketing}
                  onChange={() =>
                    setGrantPermissions(p => ({
                      ...p,
                      canReceiveMarketing: !p.canReceiveMarketing,
                    }))
                  }
                />
                <span className="bp-toggle-slider"></span>
              </label>
            </div>
          </Card>
        </div>

        <Button
          onClick={handleGrantConsent}
          disabled={saving}
          variant="primary"
          style={{ width: '100%', minHeight: '48px', fontSize: '16px' }}
        >
          {saving ? 'Vinculando...' : (
            <>
              <CheckCircle size={18} style={{ marginRight: '8px', verticalAlign: 'middle' }} />
              Vincularme y autorizar
            </>
          )}
        </Button>

        <div className="bp-info-footer" style={{ marginTop: '16px' }}>
          <Info size={16} />
          <p>
            Al vincularte aceptás la{' '}
            <a
              href="/legal/privacy"
              target="_blank"
              rel="noopener noreferrer"
              style={{ color: 'var(--color-primary)' }}
            >
              Política de Privacidad
            </a>{' '}
            de VINDA (Ley 25.326). Tu información nunca se comparte con otros negocios.
          </p>
        </div>
      </div>
    );
  }

  if (!link) {
    return null;
  }

  // Permission items per C.2 wireframe (exact labels from D_UX_FLOW_2026-04-19.md)
  const permissionItems = [
    {
      key: 'allowAiPropose',
      label: 'Proponerte turnos',
      description: 'El asistente puede sugerirte horarios para reservar',
    },
    {
      key: 'allowDirectBooking',
      label: 'Reservar directamente',
      description: 'El negocio puede confirmar turnos sin tu aprobación previa',
    },
    {
      key: 'allowCancel',
      label: 'Cancelar turnos',
      description: 'El negocio puede cancelar turnos confirmados en tu nombre',
    },
    {
      key: 'allowReschedule',
      label: 'Reprogramar turnos',
      description: 'El negocio puede mover tus turnos a otros horarios',
    },
    {
      key: 'allowShareHistory',
      label: 'Compartir historial de visitas',
      description: 'El negocio puede ver tu historial de turnos con ellos',
    },
    {
      key: 'allowReminderSend',
      label: 'Recordatorios por WhatsApp',
      description: 'El negocio puede enviarte notificaciones sobre tus turnos',
    },
    {
      key: 'allowPaymentCollection',
      label: 'Cobros a través de VINDA',
      description: 'El negocio puede procesar pagos de tus turnos a través de la plataforma',
    },
  ];

  return (
    <div className="bp-page">
      <Link to="/consumer/businesses" className="bp-back-link">
        <ArrowLeft size={16} /> Mis negocios
      </Link>

      <div className="bp-header">
        {link.companyLogoUrl && (
          <img
            src={link.companyLogoUrl}
            alt={link.companyName}
            className="bp-logo"
          />
        )}
        <div>
          <h1 className="bp-title">Permisos con {link.companyName}</h1>
          <p className="bp-subtitle">@{link.companyUsername}</p>
        </div>
      </div>

      {/* Quick actions */}
      {/* GAP-03: "Personalizar" button removed — was permanently disabled (R-41: visible-but-nonfunctional banned) */}
      <div className="bp-actions">
        <Button onClick={handleActivateAll} disabled={saving} variant="primary">
          Activar todo
        </Button>
        {/* GAP-04: Ley 25.326 Art.14 — consumer right to revoke consent at any time */}
        <Button
          onClick={() => setShowRevokeModal(true)}
          disabled={saving}
          variant="outline"
          className="bp-revoke-btn"
        >
          Desvincularme
        </Button>
      </div>

      {/* Privacy note per C.2 wireframe */}
      <Card className="bp-privacy-notice">
        <Lock size={18} />
        <p>
          <strong>{link.companyName}</strong> NO puede ver tus turnos con otros negocios.
          Solo accede a la información que vos autorizás.
        </p>
      </Card>

      {/* Permission toggles */}
      <div className="bp-permissions-list">
        {permissionItems.map((item) => (
          <Card key={item.key} className="bp-permission-item">
            <div className="bp-permission-content">
              <div className="bp-permission-info">
                <label htmlFor={`toggle-${item.key}`} className="bp-permission-label">
                  {item.label}
                </label>
                <p className="bp-permission-description">{item.description}</p>
              </div>
              <label className="bp-toggle">
                <input
                  id={`toggle-${item.key}`}
                  type="checkbox"
                  checked={permissions[item.key]}
                  onChange={() => handleToggle(item.key)}
                  disabled={saving}
                />
                <span className="bp-toggle-slider"></span>
              </label>
            </div>
          </Card>
        ))}
      </div>

      {/* Additional info */}
      <div className="bp-info-footer">
        <Info size={16} />
        <p>
          Podés cambiar estos permisos en cualquier momento. Los cambios se aplican de inmediato.
        </p>
      </div>

      {/* Revoke confirmation modal — Ley 25.326 Art.14 disclosure requires this action to be accessible */}
      {showRevokeModal && (
        <div className="bp-modal-overlay" role="dialog" aria-modal="true" aria-labelledby="revoke-modal-title">
          <div className="bp-modal">
            <h2 id="revoke-modal-title" className="bp-modal-title">
              ¿Desvincularte de {link.companyName}?
            </h2>
            <p className="bp-modal-body">
              Se eliminarán todos tus permisos con este negocio. El historial de turnos no se borra.
              Podés volverte a vincular en cualquier momento.
            </p>
            <div className="bp-modal-actions">
              <Button
                onClick={() => setShowRevokeModal(false)}
                disabled={revoking}
                variant="outline"
              >
                Cancelar
              </Button>
              <Button
                onClick={handleRevokeConfirm}
                disabled={revoking}
                variant="danger"
              >
                {revoking ? 'Desvinculando...' : 'Sí, desvincularme'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default BusinessPermissions;
