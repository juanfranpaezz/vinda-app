import React, { useState, useEffect, useRef } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { Lock } from 'lucide-react';
import { consumerAuthAPI } from '../../api/consumerAuthAPI';
import { showToast } from '../../utils/showToast';
import { useAuth } from '../../state/AuthContext';
import Card from '../../components/ui/Card';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import './PhoneOtpVerify.css';

const PhoneOtpVerify = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { login } = useAuth();
  const [loading, setLoading] = useState(false);
  const [otpCode, setOtpCode] = useState('');

  // Get identity data from navigation state — all three fields are needed for resend (GAP-02 fix)
  const phone = location.state?.phone;
  const email = location.state?.email;
  const fullName = location.state?.fullName;

  // 60s client-side cooldown to prevent OTP bombing (complements MF-1 server rate limit)
  const [resendCooldown, setResendCooldown] = useState(0);
  const [resendLoading, setResendLoading] = useState(false);
  const cooldownRef = useRef(null);

  useEffect(() => {
    // Redirect if no phone in state (direct navigation without registration)
    if (!phone) {
      showToast('Por favor completá el registro primero', 'error');
      navigate('/consumer/register');
    }
  }, [phone, navigate]);

  // Tick down the resend cooldown every second
  useEffect(() => {
    if (resendCooldown <= 0) return;
    cooldownRef.current = setInterval(() => {
      setResendCooldown((prev) => {
        if (prev <= 1) {
          clearInterval(cooldownRef.current);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => clearInterval(cooldownRef.current);
  }, [resendCooldown]);

  const handleResend = async () => {
    if (resendCooldown > 0 || resendLoading) return;

    setResendLoading(true);
    try {
      // Re-use the same registerStart endpoint — backend detects existing phone and re-sends OTP
      // without re-creating the account (ConsumerAuthServiceImpl existingByPhone path, lines 104-126)
      await consumerAuthAPI.registerStart(email, fullName, phone);
      showToast('Código reenviado', 'success');
      // Start 60s cooldown after a successful resend (client-side OTP bombing guard)
      setResendCooldown(60);
      setOtpCode('');
    } catch (err) {
      const message = err.response?.data?.message || err.message || 'No se pudo reenviar el código';
      showToast(message, 'error');
    } finally {
      setResendLoading(false);
    }
  };

  const handleSubmit = async (e) => {
    e.preventDefault();

    // Client-side validation
    if (!/^\d{6}$/.test(otpCode)) {
      showToast('El código debe tener 6 dígitos', 'error');
      return;
    }

    setLoading(true);
    try {
      const response = await consumerAuthAPI.verifyOtp(phone, otpCode);

      if (response.error) {
        showToast(response.error, 'error');
        return;
      }

      // Store JWT token and login user
      login(response.token, response.refreshToken, response);

      showToast('¡Cuenta verificada!', 'success');

      // Navigate to consumer home
      navigate('/consumer/home');
    } catch (err) {
      const message = err.response?.data?.error || err.message || 'Código inválido';
      showToast(message, 'error');
    } finally {
      setLoading(false);
    }
  };

  const maskPhone = (phoneNumber) => {
    if (!phoneNumber || phoneNumber.length < 4) return '****';
    return `***${phoneNumber.slice(-4)}`;
  };

  return (
    <div className="otp-verify-page">
      <Card className="otp-verify-card">
        <h1 className="otp-verify-title">Verificar código</h1>
        <p className="otp-verify-subtitle">
          Ingresá el código de 6 dígitos enviado a {maskPhone(phone)}
        </p>

        <form onSubmit={handleSubmit} className="otp-verify-form">
          <div className="form-group">
            <label htmlFor="otpCode">
              <Lock size={16} />
              Código OTP
            </label>
            <input
              type="text"
              id="otpCode"
              name="otpCode"
              value={otpCode}
              onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
              placeholder="123456"
              maxLength={6}
              required
              disabled={loading}
              autoComplete="one-time-code"
              inputMode="numeric"
            />
            <small className="form-hint">
              El código expira en 10 minutos
            </small>
          </div>

          <button
            type="submit"
            className="btn-primary btn-full-width"
            disabled={loading || otpCode.length !== 6}
          >
            {loading ? <LoadingSpinner size="small" /> : 'Verificar'}
          </button>
        </form>

        <div className="otp-verify-footer">
          <p>
            ¿No recibiste el código?{' '}
            {/* Button calls resend directly — no re-navigation to /register (GAP-02 fix) */}
            <button
              type="button"
              className="btn-link"
              onClick={handleResend}
              disabled={resendCooldown > 0 || resendLoading}
            >
              {resendLoading
                ? 'Enviando...'
                : resendCooldown > 0
                  ? `Reenviar (${resendCooldown}s)`
                  : 'Reenviar'}
            </button>
          </p>
        </div>
      </Card>
    </div>
  );
};

export default PhoneOtpVerify;
