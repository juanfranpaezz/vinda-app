import React, { useState, useEffect } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, Download, Trash2, X } from 'lucide-react';
import { clientAPI } from '../../services/api/clientAPI';
import { accountAPI } from '../../services/api/accountAPI';
import { useAuth } from '../../state/AuthContext';
import { showToast } from '../../utils/showToast';
import Button from '../../components/ui/Button';
import Input from '../../components/ui/Input';
import Card from '../../components/ui/Card';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem, safeSetItem, safeRemoveItem } from '../../utils/safeLocalStorage';
import './AccountSettingsPage.css';

const AccountSettingsPage = () => {
  const { logout, user } = useAuth();
  const [currentPw, setCurrentPw] = useState('');
  const [newPw, setNewPw] = useState('');
  const [newPw2, setNewPw2] = useState('');
  const [emailPw, setEmailPw] = useState('');
  const [newEmail, setNewEmail] = useState('');
  const [deactivatePw, setDeactivatePw] = useState('');
  const [busy, setBusy] = useState(false);

  // Data rights state (Ley 25.326 Arts. 14-16)
  const [deleteScheduledAt, setDeleteScheduledAt] = useState(null); // ISO string or null
  const [showDeleteConfirm, setShowDeleteConfirm] = useState(false);
  const [exportBusy, setExportBusy] = useState(false);
  const [deleteBusy, setDeleteBusy] = useState(false);

  // Check if there is a pending deletion on mount (e.g., user refreshes the page)
  useEffect(() => {
    // The backend returns the scheduled date in the response to delete-request.
    // We persist it in localStorage so the banner survives page refresh.
    const stored = safeGetItem('vinda_delete_scheduled_at');
    if (stored) {
      setDeleteScheduledAt(stored);
    }
  }, []);

  const onChangePassword = async (e) => {
    e.preventDefault();
    if (newPw.length < 8) {
      showToast('La nueva contraseña debe tener al menos 8 caracteres', 'error');
      return;
    }
    if (newPw !== newPw2) {
      showToast('Las contraseñas nuevas no coinciden', 'error');
      return;
    }
    setBusy(true);
    try {
      await clientAPI.changeAccountPassword({ currentPassword: currentPw, newPassword: newPw });
      showToast('Contraseña actualizada', 'success');
      setCurrentPw('');
      setNewPw('');
      setNewPw2('');
    } catch (err) {
      showToast(err.message || 'No se pudo cambiar la contraseña', 'error');
    } finally {
      setBusy(false);
    }
  };

  const onChangeEmail = async (e) => {
    e.preventDefault();
    setBusy(true);
    try {
      const trimmed = newEmail.trim();
      await clientAPI.changeAccountEmail({ currentPassword: emailPw, newEmail: trimmed });
      showToast('Correo actualizado.', 'success');
      try {
        const raw = safeGetItem('vinda_user');
        if (raw) {
          const u = JSON.parse(raw);
          u.email = trimmed.toLowerCase();
          safeSetItem('vinda_user', JSON.stringify(u));
        }
      } catch {
        /* ignore parse errors — safeSet/Get handle storage errors */
      }
      setEmailPw('');
      setNewEmail('');
    } catch (err) {
      showToast(err.message || 'No se pudo cambiar el correo', 'error');
    } finally {
      setBusy(false);
    }
  };

  const onDeactivate = async (e) => {
    e.preventDefault();
    if (!window.confirm('¿Dar de baja tu cuenta? No podrás iniciar sesión hasta que soporte reactive la cuenta.')) {
      return;
    }
    setBusy(true);
    try {
      await clientAPI.deactivateAccount({ currentPassword: deactivatePw });
      showToast('Cuenta desactivada', 'success');
      await logout();
      window.location.href = '/login';
    } catch (err) {
      showToast(err.message || 'No se pudo completar la baja', 'error');
    } finally {
      setBusy(false);
    }
  };

  // ── Data Rights handlers (Ley 25.326 Arts. 14-16) ────────────────────────

  const onExportData = async () => {
    setExportBusy(true);
    try {
      // Backend returns the JSON blob with Content-Disposition: attachment
      const blob = await accountAPI.exportMyData();
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `vinda-mis-datos-${new Date().toISOString().split('T')[0]}.json`;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      URL.revokeObjectURL(url);
      showToast('Tus datos se descargaron correctamente', 'success');
    } catch (err) {
      showToast(err.message || 'No se pudo exportar los datos', 'error');
    } finally {
      setExportBusy(false);
    }
  };

  const onRequestDelete = async () => {
    setDeleteBusy(true);
    try {
      const data = await accountAPI.requestAccountDeletion();
      const scheduled = data?.scheduledDeleteAt || null;
      setDeleteScheduledAt(scheduled);
      // Persist so the banner survives page refresh until user cancels or 30 days pass
      if (scheduled) {
        safeSetItem('vinda_delete_scheduled_at', scheduled);
      }
      setShowDeleteConfirm(false);
      showToast('Solicitud registrada. Tu cuenta se eliminará en 30 días.', 'success');
    } catch (err) {
      showToast(err.message || 'No se pudo registrar la solicitud', 'error');
    } finally {
      setDeleteBusy(false);
    }
  };

  const onCancelDelete = async () => {
    setDeleteBusy(true);
    try {
      await accountAPI.cancelAccountDeletion();
      setDeleteScheduledAt(null);
      safeRemoveItem('vinda_delete_scheduled_at');
      showToast('Solicitud de eliminación cancelada', 'success');
    } catch (err) {
      showToast(err.message || 'No se pudo cancelar la solicitud', 'error');
    } finally {
      setDeleteBusy(false);
    }
  };

  // Format scheduled-delete date for display (ISO → localized)
  const formatDeleteDate = (isoString) => {
    if (!isoString) return '';
    try {
      return new Date(isoString).toLocaleDateString('es-AR', {
        year: 'numeric', month: 'long', day: 'numeric',
      });
    } catch {
      return isoString;
    }
  };

  const isAdmin = user?.role === 'ADMINISTRATOR';

  return (
    <div className="asp-page">
      <Link to="/client/profile" className="asp-back-link">
        <ArrowLeft size={16} /> Volver al perfil
      </Link>
      <h1 className="asp-title">Cuenta y seguridad</h1>
      <p className="asp-subtitle">
        Correo actual: <strong>{user?.email}</strong>
      </p>

      {/* [UX-LOCK] Pending-delete banner — visible once delete-request fires until cancelled or 30d elapsed. Art.16 grace period UX. */}
      {deleteScheduledAt && (
        <div className="asp-delete-banner" role="alert">
          <span>
            Tu cuenta está programada para eliminarse el <strong>{formatDeleteDate(deleteScheduledAt)}</strong>.
            Podés cancelar esta solicitud antes de esa fecha.
          </span>
          <Button
            variant="outline"
            className="asp-delete-banner__cancel"
            onClick={onCancelDelete}
            disabled={deleteBusy}
          >
            <X size={14} /> Cancelar eliminación
          </Button>
        </div>
      )}

      {isAdmin ? (
        <Card className="asp-card--admin">
          <p className="asp-admin-note">Los administradores de plataforma gestionan la cuenta por otros medios.</p>
        </Card>
      ) : (
        <>
          <Card className="asp-card">
            <h2 className="asp-section-title">Cambiar contraseña</h2>
            <form onSubmit={onChangePassword} className="asp-form">
              <Input type="password" label="Contraseña actual" value={currentPw} onChange={(ev) => setCurrentPw(ev.target.value)} required />
              <Input type="password" label="Nueva contraseña" value={newPw} onChange={(ev) => setNewPw(ev.target.value)} required />
              <Input type="password" label="Repetir nueva contraseña" value={newPw2} onChange={(ev) => setNewPw2(ev.target.value)} required />
              <Button type="submit" disabled={busy}>Guardar contraseña</Button>
            </form>
          </Card>

          <Card className="asp-card">
            <h2 className="asp-section-title asp-section-title--mb">Cambiar correo</h2>
            <p className="asp-section-note">
              El envío de correo de verificación queda pendiente de activación transaccional (MVP: cambio inmediato).
            </p>
            <form onSubmit={onChangeEmail} className="asp-form">
              <Input type="password" label="Contraseña actual" value={emailPw} onChange={(ev) => setEmailPw(ev.target.value)} required />
              <Input type="email" label="Nuevo correo" value={newEmail} onChange={(ev) => setNewEmail(ev.target.value)} required />
              <Button type="submit" disabled={busy}>Actualizar correo</Button>
            </form>
          </Card>

          {/* ── Tus derechos (Ley 25.326 Arts. 14-16) ────────────────────── */}
          <Card className="asp-card">
            <h2 className="asp-section-title">Tus datos personales</h2>
            <p className="asp-section-note">
              Tenés derecho a exportar todos tus datos o solicitar la eliminación de tu cuenta
              según la <strong>Ley 25.326 Arts. 14 y 16</strong>.
              Podés ejercer estos derechos gratuitamente una vez cada 6 meses,
              o escribiendo a <a href="mailto:privacy@vinda.app">privacy@vinda.app</a>.
            </p>

            <div className="asp-rights-actions">
              <div className="asp-rights-item">
                <div className="asp-rights-item__info">
                  <strong>Exportar mis datos</strong>
                  <p>Descargá un archivo JSON con tu perfil, historial de turnos y registros de consentimiento.</p>
                </div>
                <Button
                  variant="outline"
                  onClick={onExportData}
                  disabled={exportBusy}
                  className="asp-rights-item__btn"
                >
                  <Download size={16} />
                  {exportBusy ? 'Preparando...' : 'Exportar mis datos'}
                </Button>
              </div>

              {!deleteScheduledAt ? (
                <div className="asp-rights-item asp-rights-item--danger">
                  <div className="asp-rights-item__info">
                    <strong>Eliminar mi cuenta</strong>
                    <p>
                      Tu cuenta y datos personales se eliminarán luego de un período de gracia de
                      <strong> 30 días</strong>. Durante ese tiempo podés cancelar la solicitud.
                      Los datos de facturación se conservan 10 años por obligación legal (AFIP).
                    </p>
                  </div>
                  {!showDeleteConfirm ? (
                    <Button
                      variant="outline"
                      onClick={() => setShowDeleteConfirm(true)}
                      className="asp-rights-item__btn asp-rights-item__btn--danger"
                    >
                      <Trash2 size={16} />
                      Eliminar mi cuenta
                    </Button>
                  ) : (
                    <div className="asp-delete-confirm">
                      <p className="asp-delete-confirm__text">
                        ¿Confirmar solicitud de eliminación? Tendrás 30 días para cancelarla.
                      </p>
                      <div className="asp-delete-confirm__actions">
                        <Button
                          variant="outline"
                          onClick={() => setShowDeleteConfirm(false)}
                          disabled={deleteBusy}
                        >
                          Cancelar
                        </Button>
                        <Button
                          onClick={onRequestDelete}
                          disabled={deleteBusy}
                          className="asp-btn--danger-confirm"
                        >
                          {deleteBusy ? 'Procesando...' : 'Sí, solicitar eliminación'}
                        </Button>
                      </div>
                    </div>
                  )}
                </div>
              ) : (
                <div className="asp-rights-item asp-rights-item--pending">
                  <div className="asp-rights-item__info">
                    <strong>Eliminación programada</strong>
                    <p>
                      Tu cuenta se eliminará el <strong>{formatDeleteDate(deleteScheduledAt)}</strong>.
                      Podés cancelar esta solicitud antes de esa fecha.
                    </p>
                  </div>
                  <Button
                    variant="outline"
                    onClick={onCancelDelete}
                    disabled={deleteBusy}
                    className="asp-rights-item__btn"
                  >
                    <X size={16} />
                    Cancelar eliminación
                  </Button>
                </div>
              )}
            </div>
          </Card>

          <Card className="asp-card--danger">
            <h2 className="asp-section-title--danger">Dar de baja la cuenta</h2>
            <p className="asp-section-note--danger">
              Desactivá tu acceso. Si sos titular de un negocio, resolvé la continuidad operativa antes de continuar.
            </p>
            <form onSubmit={onDeactivate} className="asp-form">
              <Input type="password" label="Contraseña para confirmar" value={deactivatePw} onChange={(ev) => setDeactivatePw(ev.target.value)} required />
              <Button type="submit" variant="outline" disabled={busy} className="asp-btn--danger">
                Desactivar mi cuenta
              </Button>
            </form>
          </Card>
        </>
      )}
    </div>
  );
};

export default AccountSettingsPage;
