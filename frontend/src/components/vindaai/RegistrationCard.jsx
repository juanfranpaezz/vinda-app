import React, { useState } from 'react';
import { authAPI } from '../../services/api/authAPI';

/**
 * Inline registration form rendered inside a VINDA AI chat bubble.
 * Validates fields, calls register API, and reports success/error.
 *
 * @param {object} props
 * @param {function} props.onSuccess - Called with { email, password } after successful registration
 * @param {function} props.onError - Called with error message string
 */
const RegistrationCard = ({ onSuccess, onError }) => {
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [phone, setPhone] = useState('');
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState({});
  const [serverError, setServerError] = useState('');

  const validate = () => {
    const newErrors = {};
    if (!fullName.trim() || fullName.trim().length < 2) {
      newErrors.fullName = 'Nombre completo es obligatorio (min. 2 caracteres)';
    }
    if (!email.trim()) {
      newErrors.email = 'El email es obligatorio';
    } else if (!/\S+@\S+\.\S+/.test(email)) {
      newErrors.email = 'Formato de email inválido';
    }
    if (!password) {
      newErrors.password = 'La contraseña es obligatoria';
    } else if (password.length < 8) {
      newErrors.password = 'Mínimo 8 caracteres';
    }
    // Phone is required by backend
    if (!phone.trim()) {
      newErrors.phone = 'El teléfono es obligatorio';
    }
    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setServerError('');

    if (!validate()) return;

    setLoading(true);
    try {
      await authAPI.register({
        fullName: fullName.trim(),
        email: email.trim().toLowerCase(),
        password,
        phone: phone.trim(),
        role: 'CLIENT',
      });

      // Registration successful — pass credentials for auto-login
      onSuccess?.({ email: email.trim().toLowerCase(), password });
    } catch (err) {
      const message =
        err?.message ||
        err?.error ||
        'Error al crear la cuenta. Intentá de nuevo.';
      setServerError(message);
      onError?.(message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="vindaai-registration-card">
      <div className="vindaai-registration-card__header">
        Crear cuenta VINDA
      </div>
      <form
        className="vindaai-registration-card__body"
        onSubmit={handleSubmit}
        noValidate
      >
        <div className="vindaai-registration-card__field">
          <label
            className="vindaai-registration-card__label"
            htmlFor="vindaai-reg-name"
          >
            Nombre completo
          </label>
          <input
            id="vindaai-reg-name"
            className={`vindaai-registration-card__input${errors.fullName ? ' vindaai-registration-card__input--error' : ''}`}
            type="text"
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            onBlur={validate}
            placeholder="Juan Pérez"
            disabled={loading}
            autoComplete="name"
          />
          {errors.fullName && (
            <span className="vindaai-registration-card__error" role="alert">
              {errors.fullName}
            </span>
          )}
        </div>

        <div className="vindaai-registration-card__field">
          <label
            className="vindaai-registration-card__label"
            htmlFor="vindaai-reg-email"
          >
            Email
          </label>
          <input
            id="vindaai-reg-email"
            className={`vindaai-registration-card__input${errors.email ? ' vindaai-registration-card__input--error' : ''}`}
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            onBlur={validate}
            placeholder="tu@email.com"
            disabled={loading}
            autoComplete="email"
          />
          {errors.email && (
            <span className="vindaai-registration-card__error" role="alert">
              {errors.email}
            </span>
          )}
        </div>

        <div className="vindaai-registration-card__field">
          <label
            className="vindaai-registration-card__label"
            htmlFor="vindaai-reg-password"
          >
            Contraseña
          </label>
          <input
            id="vindaai-reg-password"
            className={`vindaai-registration-card__input${errors.password ? ' vindaai-registration-card__input--error' : ''}`}
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            onBlur={validate}
            placeholder="Mínimo 8 caracteres"
            disabled={loading}
            autoComplete="new-password"
          />
          {errors.password && (
            <span className="vindaai-registration-card__error" role="alert">
              {errors.password}
            </span>
          )}
        </div>

        <div className="vindaai-registration-card__field">
          <label
            className="vindaai-registration-card__label"
            htmlFor="vindaai-reg-phone"
          >
            Teléfono
          </label>
          <input
            id="vindaai-reg-phone"
            className={`vindaai-registration-card__input${errors.phone ? ' vindaai-registration-card__input--error' : ''}`}
            type="tel"
            value={phone}
            onChange={(e) => setPhone(e.target.value)}
            onBlur={validate}
            placeholder="+54 11 1234-5678"
            disabled={loading}
            autoComplete="tel"
          />
          {errors.phone && (
            <span className="vindaai-registration-card__error" role="alert">
              {errors.phone}
            </span>
          )}
        </div>

        {serverError && (
          <div className="vindaai-registration-card__server-error" role="alert">
            {serverError}
          </div>
        )}

        <button
          className="vindaai-registration-card__submit"
          type="submit"
          disabled={loading}
        >
          {loading ? 'Creando cuenta...' : 'Crear cuenta'}
        </button>
      </form>
    </div>
  );
};

export default RegistrationCard;
