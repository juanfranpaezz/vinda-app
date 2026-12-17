import React, { useState } from 'react';
import { Link, useSearchParams, useNavigate } from 'react-router-dom';
import { useForm } from 'react-hook-form';
import { yupResolver } from '@hookform/resolvers/yup';
import * as yup from 'yup';
import Input from '../components/ui/Input';
import LoadingButton from '../components/ui/LoadingButton';
import AuthLogo from '../components/auth/AuthLogo';
import { showToast } from '../utils/showToast';
import './Auth.css';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api';

const schema = yup.object({
  newPassword: yup.string().min(8, 'Mínimo 8 caracteres').required('Ingresá una contraseña'),
  confirmPassword: yup.string()
    .oneOf([yup.ref('newPassword')], 'Las contraseñas no coinciden')
    .required('Confirmá tu contraseña'),
});

const ResetPassword = () => {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const token = searchParams.get('token');

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [done, setDone] = useState(false);

  const { register, handleSubmit, formState: { errors } } = useForm({
    resolver: yupResolver(schema),
    mode: 'onBlur',
  });

  const onSubmit = async (data) => {
    setError('');
    setLoading(true);
    try {
      const res = await fetch(`${API_BASE_URL}/auth/reset-password`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ token, newPassword: data.newPassword }),
      });
      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        throw new Error(body.message || 'No se pudo restablecer la contraseña');
      }
      setDone(true);
      showToast('Contraseña actualizada correctamente', 'success');
      setTimeout(() => navigate('/login'), 3000);
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  if (!token) {
    return (
      <div className="auth-page">
        <div className="auth-card">
          <div className="auth-brand"><AuthLogo /><span className="auth-brand__wordmark">VINDA</span></div>
          <h2 className="auth-title">Enlace inválido</h2>
          <p className="auth-subtitle">El enlace no contiene un token válido. Solicitá uno nuevo desde la pantalla de recuperación.</p>
          <div className="auth-footer">
            <Link to="/forgot-password" className="auth-link">Solicitar nuevo enlace</Link>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div className="auth-page">
      <div className="auth-card">
        <div className="auth-brand"><AuthLogo /><span className="auth-brand__wordmark">VINDA</span></div>

        {done ? (
          <>
            <h2 className="auth-title">Contraseña actualizada</h2>
            <p className="auth-subtitle">Ya podés iniciar sesión con tu nueva contraseña. Redirigiendo...</p>
          </>
        ) : (
          <>
            <h2 className="auth-title">Nueva contraseña</h2>
            <p className="auth-subtitle">Ingresá tu nueva contraseña.</p>

            {error && <p className="auth-field-error">{error}</p>}

            <form onSubmit={handleSubmit(onSubmit)} className="auth-form--col">
              <Input
                label="Nueva contraseña"
                type="password"
                placeholder="Mínimo 8 caracteres"
                error={errors.newPassword?.message}
                {...register('newPassword')}
              />
              <Input
                label="Confirmar contraseña"
                type="password"
                placeholder="Repetí tu contraseña"
                error={errors.confirmPassword?.message}
                {...register('confirmPassword')}
              />
              <LoadingButton type="submit" loading={loading}>
                Restablecer contraseña
              </LoadingButton>
            </form>
          </>
        )}

        <div className="auth-footer">
          <Link to="/login" className="auth-link">Volver a iniciar sesión</Link>
        </div>
      </div>
    </div>
  );
};

export default ResetPassword;
