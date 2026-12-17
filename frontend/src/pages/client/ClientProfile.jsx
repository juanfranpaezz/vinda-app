import React, { useState, useEffect, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useClient } from '../../state/ClientContext';
import './ClientProfile.css';
import { useAuth } from '../../state/AuthContext';
import { useFamilyContext } from '../../state/FamilyContext';
import { ClientAPI, clientAPI } from '../../services/api/clientAPI';
import Input from '../../components/ui/Input';
import Button from '../../components/ui/Button';
import Card from '../../components/ui/Card';
import ConvertToProfessionalModal from '../../components/ConvertToProfessionalModal';
import { formatDate } from '../../utils/dateUtils';
import LoadingSpinner, { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { useAIScreenContext } from '../../hooks/useAIScreenContext';

const ClientProfile = () => {
  useAIScreenContext({ screen: 'profile' });
  const navigate = useNavigate();
  const { profile, updateProfile } = useClient();
  const { isProfessional } = useAuth();
  const { familyMembers } = useFamilyContext();
  const [familyBannerDismissed, setFamilyBannerDismissed] = useState(false);
  const [formData, setFormData] = useState({
    fullName: '',
    email: '',
    phone: '',
    birthDate: '',
  });
  const [isEditing, setIsEditing] = useState(false);
  const [message, setMessage] = useState('');
  const [showConvertModal, setShowConvertModal] = useState(false);
  const [strikes, setStrikes] = useState([]);
  const [strikesLoading, setStrikesLoading] = useState(true);

  // Phone verification state
  const [phoneVerified, setPhoneVerified] = useState(false);
  const [verifySending, setVerifySending] = useState(false);
  const [verifyCodeSent, setVerifyCodeSent] = useState(false);
  const [verifyCode, setVerifyCode] = useState('');
  const [verifyConfirming, setVerifyConfirming] = useState(false);
  const [verifyMessage, setVerifyMessage] = useState('');
  const [verifyError, setVerifyError] = useState('');

  useEffect(() => {
    if (profile) {
      setFormData({
        fullName: profile.fullName || '',
        email: profile.email || '',
        phone: profile.phone || '',
        birthDate: profile.birthDate || '',
      });
      setPhoneVerified(profile.phoneVerified === true);
    }
  }, [profile]);

  useEffect(() => {
    let cancelled = false;
    ClientAPI.getStrikes()
      .then((data) => {
        if (!cancelled && Array.isArray(data)) setStrikes(data);
      })
      .catch(() => {
        if (!cancelled) setStrikes([]);
      })
      .finally(() => {
        if (!cancelled) setStrikesLoading(false);
      });
    return () => { cancelled = true; };
  }, []);

  const handleChange = (e) => {
    setFormData({
      ...formData,
      [e.target.name]: e.target.value,
    });
  };

  const handleSendVerifyCode = useCallback(async () => {
    setVerifySending(true);
    setVerifyError('');
    setVerifyMessage('');
    try {
      const res = await clientAPI.sendPhoneVerificationCode();
      const data = res.data || res;
      if (data.error) {
        setVerifyError(data.error);
      } else {
        setVerifyCodeSent(true);
        setVerifyMessage(data.message || 'Codigo enviado a tu WhatsApp.');
      }
    } catch (err) {
      const errData = err.response?.data || err;
      setVerifyError(errData.error || errData.message || 'Error al enviar el codigo.');
    } finally {
      setVerifySending(false);
    }
  }, []);

  const handleConfirmVerifyCode = useCallback(async () => {
    if (!verifyCode || verifyCode.length < 6) {
      setVerifyError('Ingresa el codigo de 6 digitos.');
      return;
    }
    setVerifyConfirming(true);
    setVerifyError('');
    setVerifyMessage('');
    try {
      const res = await clientAPI.confirmPhoneVerificationCode(verifyCode.trim());
      const data = res.data || res;
      if (data.error) {
        setVerifyError(data.error);
      } else {
        setPhoneVerified(true);
        setVerifyCodeSent(false);
        setVerifyCode('');
        setVerifyMessage(data.message || 'Telefono verificado correctamente.');
      }
    } catch (err) {
      const errData = err.response?.data || err;
      setVerifyError(errData.error || errData.message || 'Error al verificar el codigo.');
    } finally {
      setVerifyConfirming(false);
    }
  }, [verifyCode]);

  const handleSave = async () => {
    try {
      await updateProfile(formData);
      setIsEditing(false);
      setMessage('Perfil actualizado correctamente');
      setTimeout(() => setMessage(''), 3000);
    } catch (error) {
      setMessage('Error al actualizar perfil: ' + (error.message || 'Error desconocido'));
      setTimeout(() => setMessage(''), 5000);
    }
  };

  if (!profile) {
    return (
      <div className="cp-page">
        <Card>
          <LoadingSpinnerBlock minHeight="200px" />
        </Card>
      </div>
    );
  }

  const showFamilyBanner = familyMembers?.length === 0 && !familyBannerDismissed;

  return (
    <div className="cp-page">
      <h1 className="cp-title">Mi Perfil</h1>

      {showFamilyBanner && (
        <div className="cp-family-banner">
          <div>
            <strong className="cp-family-banner__title">¿Reservás turnos para alguien más?</strong>
            <p className="cp-family-banner__desc">
              Agregá familiares para gestionar sus turnos desde tu cuenta.
            </p>
          </div>
          <div className="cp-family-banner__actions">
            <Link to="/client/family-members" className="cp-family-banner__link">
              Ver familiares
            </Link>
            <button type="button" onClick={() => setFamilyBannerDismissed(true)} aria-label="Cerrar" className="cp-family-banner__close">×</button>
          </div>
        </div>
      )}

      {message && <div className="cp-message">{message}</div>}

      <div className="cp-quick-nav">
        <Link to="/client/family-members" className="cp-quick-nav__link cp-quick-nav__link--family">
          Mis familiares
        </Link>
        <Link to="/client/friends" className="cp-quick-nav__link cp-quick-nav__link--friends">
          Mis amigos
        </Link>
        <Link to="/client/coordination" className="cp-quick-nav__link cp-quick-nav__link--coordination">
          Buscar hueco
        </Link>
        <Link to="/client/calendar-colors" className="cp-quick-nav__link cp-quick-nav__link--colors">
          Colores del calendario
        </Link>
      </div>

      <Card
        title="Datos Personales"
        actions={
          !isEditing && (
            <Button onClick={() => setIsEditing(true)}>Editar</Button>
          )
        }
      >
        <form>
          <Input
            label="Nombre completo"
            name="fullName"
            value={formData.fullName}
            onChange={handleChange}
            disabled={!isEditing}
            required
          />
          <Input
            label="Email"
            type="email"
            name="email"
            value={formData.email}
            onChange={handleChange}
            disabled={true}
          />
          <p className="cp-email-note">
            Para cambiar tu email, andá a{' '}
            <Link to="/client/account">
              Configuración de cuenta
            </Link>
          </p>
          <Input
            label="Telefono"
            type="tel"
            name="phone"
            value={formData.phone}
            onChange={handleChange}
            disabled={!isEditing}
          />

          {/* Phone verification section */}
          {formData.phone && !isEditing && (
            <div className="cp-phone-verify">
              {phoneVerified ? (
                <span className="cp-phone-badge cp-phone-badge--verified">
                  Verificado
                </span>
              ) : (
                <>
                  <span className="cp-phone-badge cp-phone-badge--unverified">
                    No verificado
                  </span>
                  {!verifyCodeSent ? (
                    <Button
                      variant="secondary"
                      onClick={handleSendVerifyCode}
                      disabled={verifySending}
                    >
                      {verifySending ? 'Enviando...' : 'Verificar telefono'}
                    </Button>
                  ) : (
                    <div className="cp-verify-code-row">
                      <input
                        type="text"
                        className="cp-verify-code-input"
                        value={verifyCode}
                        onChange={(e) => setVerifyCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                        placeholder="000000"
                        maxLength={6}
                        inputMode="numeric"
                        autoComplete="one-time-code"
                      />
                      <Button
                        variant="primary"
                        onClick={handleConfirmVerifyCode}
                        disabled={verifyConfirming || verifyCode.length < 6}
                      >
                        {verifyConfirming ? 'Verificando...' : 'Confirmar'}
                      </Button>
                      <Button
                        variant="secondary"
                        onClick={handleSendVerifyCode}
                        disabled={verifySending}
                      >
                        Reenviar
                      </Button>
                    </div>
                  )}
                </>
              )}
            </div>
          )}
          {verifyError && <p className="cp-verify-msg cp-verify-msg--error">{verifyError}</p>}
          {verifyMessage && !verifyError && <p className="cp-verify-msg cp-verify-msg--success">{verifyMessage}</p>}

          <Input
            label="Fecha de nacimiento"
            type="date"
            name="birthDate"
            value={formData.birthDate}
            onChange={handleChange}
            disabled={!isEditing}
          />

          {isEditing && (
            <div className="cp-form-actions">
              <Button onClick={handleSave}>Guardar cambios</Button>
              <Button
                variant="secondary"
                onClick={() => {
                  setIsEditing(false);
                  setFormData({
                    fullName: profile.fullName || '',
                    email: profile.email || '',
                    phone: profile.phone || '',
                    birthDate: profile.birthDate || '',
                  });
                }}
              >
                Cancelar
              </Button>
            </div>
          )}
        </form>
      </Card>

      <Card title="Penalizaciones" className="cp-card--mt">
        {strikesLoading ? (
          <div className="cp-strikes-loading">
            <LoadingSpinner size="sm" />
          </div>
        ) : strikes.length === 0 ? (
          <p className="cp-strikes-empty">
            No tenés penalizaciones activas.
          </p>
        ) : (
          <ul className="cp-strikes-list">
            {strikes.map((s) => (
              <li key={s.companyId} className="cp-strikes-list__item">
                <strong>{s.companyName}</strong>: tenés {s.strikeCount} penalización{s.strikeCount !== 1 ? 'es' : ''}
                {s.maxStrikes > 0 && ` (límite: ${s.maxStrikes})`}.
                {s.resetAt && (
                  <span className="cp-strikes-list__reset">
                    Se resetea el {formatDate(s.resetAt)}.
                  </span>
                )}
              </li>
            ))}
          </ul>
        )}
      </Card>

      {!isProfessional && (
        <Card className="cp-card--mt">
          {/* FIX-F-CRIT-A (CR-3 Marketing 2026-05-22): voseo criollo argentino. */}
          <h2 className="cp-pro-title">¿Sos profesional?</h2>
          <p className="cp-pro-desc">
            Si también sos profesional y querés gestionar tu agenda y clientes, podés convertirte en profesional.
          </p>
          <Button
            variant="primary"
            onClick={() => setShowConvertModal(true)}
          >
            Convertirme en profesional
          </Button>
        </Card>
      )}

      <ConvertToProfessionalModal
        isOpen={showConvertModal}
        onClose={() => setShowConvertModal(false)}
        onSuccess={async (data) => {
          const response = await ClientAPI.convertToProfessional(data);
          // Recargar la página para actualizar el estado de autenticación
          window.location.reload();
        }}
      />
    </div>
  );
};

export default ClientProfile;
