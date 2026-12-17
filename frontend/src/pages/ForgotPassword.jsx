import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { yupResolver } from '@hookform/resolvers/yup';
import * as yup from 'yup';
import { AlertCircle } from 'lucide-react';
import Input from '../components/ui/Input';
import LoadingButton from '../components/ui/LoadingButton';
import AuthLogo from '../components/auth/AuthLogo';
import './Auth.css';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api';

const schema = yup.object({
  email: yup.string().email('Email inválido').required('Ingresá tu email'),
});

const ForgotPassword = () => {
  const [sent, setSent] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const { register, handleSubmit, formState: { errors } } = useForm({
    resolver: yupResolver(schema),
    mode: 'onBlur',
  });

  const onSubmit = async (data) => {
    setError('');
    setLoading(true);
    try {
      const res = await fetch(`${API_BASE_URL}/auth/forgot-password`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: data.email.trim().toLowerCase() }),
      });
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.message || 'Error al enviar la solicitud');
      }
      setSent(true);
    } catch (e) {
      setError(e.message || 'No se pudo enviar el email. Verificá tu conexión e intentá nuevamente.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="auth-page">
      <div className="auth-card">
        <div className="auth-brand">
          <AuthLogo />
          <span className="auth-brand__wordmark">VINDA</span>
        </div>

        {sent ? (
          <>
            <h2 className="auth-title">Revisá tu email</h2>
            <p className="auth-subtitle">
              Si la cuenta existe, te enviamos un enlace para restablecer tu contraseña.
              Revisá tu bandeja de entrada (y spam).
            </p>
          </>
        ) : (
          <>
            <h2 className="auth-title">Recuperar contraseña</h2>
            <p className="auth-subtitle">
              Ingresá el email con el que te registraste y te enviaremos un enlace para crear una nueva contraseña.
            </p>

            {error && (
              <div className="auth-error" role="alert">
                <AlertCircle size={18} aria-hidden />
                <span>{error}</span>
              </div>
            )}

            <form onSubmit={handleSubmit(onSubmit)} style={{ display: 'flex', flexDirection: 'column', gap: '1rem' }}>
              <Input
                label="Email"
                type="email"
                placeholder="tu-email@ejemplo.com"
                error={errors.email?.message}
                {...register('email')}
              />
              <LoadingButton type="submit" loading={loading}>
                Enviar enlace
              </LoadingButton>
            </form>
          </>
        )}

        <div className="auth-footer">
          <p>
            <Link to="/login" className="auth-link">Volver a iniciar sesión</Link>
          </p>
        </div>
      </div>
    </div>
  );
};

export default ForgotPassword;
