import React, { useState, useEffect, useRef, useCallback } from 'react';
import Modal from '../ui/Modal';
import Button from '../ui/Button';
import LoadingSpinner from '../ui/LoadingSpinner';
import { coordinatorVerifyAPI } from '../../services/api/companySettingsAPI';
import { showToast } from '../../utils/showToast';

/**
 * Modal de verificación del WhatsApp del coordinador via OTP 6 dígitos (Meta Cloud API).
 *
 * Q-Coordinator-Verify 2026-05-29.
 *
 * Flujo UX:
 *   1. Al abrirse, llama POST send-code → backend manda OTP al WA del candidato.
 *   2. Muestra "Mandamos el código al WhatsApp +549*****5678" + 6 cajitas.
 *   3. Owner ingresa código → auto-submit en última cajita → POST verify-code.
 *   4. Si OK: showToast + onVerified(response) + onClose.
 *   5. Si KO: error inline criollo + clear cajitas + retry.
 *
 * Pattern espejo de VerifyEmail.jsx pero embebido en modal:
 *   - Auto-paste distribution (autofill Chrome dumpea los 6 chars en box 0 → distribuye).
 *   - Auto-advance al siguiente box.
 *   - Auto-submit al llenarse la última.
 *   - Cooldown visible en botón "Reenviar".
 *   - Mobile-first: inputMode=numeric abre numpad iOS/Android.
 *   - Mensajes en criollo: "Te quedan 2 intentos", "El código venció".
 *
 * Props:
 *   isOpen           — modal visibility.
 *   onClose          — cierre sin verificar (usuario cancela).
 *   onVerified       — callback(response) cuando verify exitoso. response.coordinatorWhatsappVerified=true.
 *   companyId        — para los endpoints.
 *   selectedUserId   — userId del candidato seleccionado en el dropdown.
 *   phoneOverride    — número alternativo en E.164 (si el owner editó el input WA).
 *   candidateName    — nombre del candidato para mostrar en el header del modal.
 */
const NUM_DIGITS = 6;

const CoordinatorWhatsappVerifyModal = ({
  isOpen,
  onClose,
  onVerified,
  companyId,
  selectedUserId,
  phoneOverride,
  candidateName,
}) => {
  // ── State ──────────────────────────────────────────────────────────────────
  const [digits, setDigits] = useState(() => Array(NUM_DIGITS).fill(''));
  const inputRefs = useRef([]);

  // Sending OTP state (loading mientras llamamos a send-code al mount).
  const [sending, setSending] = useState(false);
  // Submitting OTP state (al verificar el código ingresado).
  const [submitting, setSubmitting] = useState(false);

  // Send response data — para mostrar maskedPhone + cooldown + expiresAt.
  const [maskedPhone, setMaskedPhone] = useState('');
  const [cooldownSec, setCooldownSec] = useState(0);

  // Error inline (criollo).
  const [errorMsg, setErrorMsg] = useState('');

  // ── Send OTP al abrir modal (o al pedir resend) ────────────────────────────
  // useCallback para que no se re-cree en cada render y se vuelva a disparar el useEffect.
  const sendOtp = useCallback(async () => {
    setSending(true);
    setErrorMsg('');
    try {
      const resp = await coordinatorVerifyAPI.sendCode(companyId, {
        userId: selectedUserId,
        // Solo mandar phoneOverride si tiene valor — sino backend usa User.phone.
        ...(phoneOverride && phoneOverride.trim() !== '' && { phoneOverride: phoneOverride.trim() }),
      });
      setMaskedPhone(resp.maskedPhone || '');
      // Backend devuelve cooldownSeconds en SENT y COOLDOWN — usamos ese valor en ambos casos
      // para que el botón "Reenviar" muestre el countdown correcto.
      setCooldownSec(resp.cooldownSeconds || 60);
      if (resp.status === 'COOLDOWN') {
        // El owner pidió resend dentro de los 60s — no es error, solo aviso.
        showToast(`Esperá ${resp.cooldownSeconds}s antes de pedir otro código`, 'info');
      } else {
        showToast('Te mandamos el código por WhatsApp', 'success');
      }
      // Focus primer box al volver del fetch.
      setTimeout(() => inputRefs.current[0]?.focus(), 50);
    } catch (err) {
      // Errores típicos:
      //   - 400 "El coordinador seleccionado no tiene WhatsApp cargado" → corregir override
      //   - 400 "El WhatsApp debe estar en formato +5491112345678" → corregir override
      //   - 500 Meta error → mensaje genérico
      setErrorMsg(err?.message || 'No pudimos mandar el código. Intentá de nuevo.');
    } finally {
      setSending(false);
    }
  }, [companyId, selectedUserId, phoneOverride]);

  // Mount: send OTP automaticamente. Reset state al cerrarse.
  useEffect(() => {
    if (isOpen) {
      // Reset state ANTES de pedir el nuevo código (en caso de re-apertura).
      setDigits(Array(NUM_DIGITS).fill(''));
      setErrorMsg('');
      sendOtp();
    } else {
      // Cleanup al cerrar: limpiar cajitas/errores para no leak entre aperturas.
      setDigits(Array(NUM_DIGITS).fill(''));
      setErrorMsg('');
      setMaskedPhone('');
      setCooldownSec(0);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isOpen]);

  // ── Resend cooldown timer ──────────────────────────────────────────────────
  useEffect(() => {
    if (cooldownSec <= 0) return undefined;
    const interval = setInterval(() => {
      setCooldownSec((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(interval);
  }, [cooldownSec]);

  // ── Submit OTP ─────────────────────────────────────────────────────────────
  const submitCode = useCallback(async (codeStr) => {
    if (!/^\d{6}$/.test(codeStr)) {
      setErrorMsg('El código debe tener exactamente 6 dígitos.');
      return;
    }
    setSubmitting(true);
    setErrorMsg('');
    try {
      const resp = await coordinatorVerifyAPI.verifyCode(companyId, { code: codeStr });
      showToast('WhatsApp verificado correctamente', 'success');
      // Notificar al parent ANTES de cerrar — así el parent puede refetchar el cfg y mostrar badge.
      if (onVerified) onVerified(resp);
      onClose();
    } catch (err) {
      // Backend devuelve mensajes criollos: "Código incorrecto. Te quedan 3 intentos."
      // "El código venció. Pedí uno nuevo." "Demasiados intentos fallidos. Pedí un código nuevo."
      const msg = err?.message || 'No pudimos verificar el código. Intentá de nuevo.';
      setErrorMsg(msg);
      // Clear cajitas + focus primero para retry inmediato (salvo si está quemado).
      const isBurned = msg.toLowerCase().includes('demasiados') || msg.toLowerCase().includes('pedí un código nuevo');
      if (!isBurned) {
        setDigits(Array(NUM_DIGITS).fill(''));
        setTimeout(() => inputRefs.current[0]?.focus(), 50);
      }
    } finally {
      setSubmitting(false);
    }
  }, [companyId, onVerified, onClose]);

  // ── Per-box handlers (copied pattern from VerifyEmail) ─────────────────────
  const distributePaste = (digitsString, startIndex) => {
    const next = [...digits];
    for (let i = 0; i < digitsString.length && (startIndex + i) < NUM_DIGITS; i++) {
      next[startIndex + i] = digitsString[i];
    }
    setDigits(next);
    const firstEmpty = next.findIndex((d) => d === '');
    const focusIndex = firstEmpty === -1 ? NUM_DIGITS - 1 : firstEmpty;
    inputRefs.current[focusIndex]?.focus();
    inputRefs.current[focusIndex]?.select();
    const finalCode = next.join('');
    if (finalCode.length === NUM_DIGITS && next.every((d) => d !== '')) {
      inputRefs.current[focusIndex]?.blur();
      submitCode(finalCode);
    }
  };

  const handleDigitChange = (index, rawValue) => {
    const filtered = (rawValue || '').replace(/\D/g, '');
    if (filtered.length === 0) {
      const next = [...digits];
      next[index] = '';
      setDigits(next);
      return;
    }
    if (filtered.length > 1) {
      distributePaste(filtered, index);
      return;
    }
    const next = [...digits];
    next[index] = filtered;
    setDigits(next);
    if (index < NUM_DIGITS - 1) {
      inputRefs.current[index + 1]?.focus();
      inputRefs.current[index + 1]?.select();
    } else {
      const finalCode = next.join('');
      if (finalCode.length === NUM_DIGITS) {
        inputRefs.current[index]?.blur();
        submitCode(finalCode);
      }
    }
  };

  const handleKeyDown = (index, e) => {
    // Backspace en box vacío → mover focus al anterior (UX estándar OTP).
    if (e.key === 'Backspace' && digits[index] === '' && index > 0) {
      e.preventDefault();
      inputRefs.current[index - 1]?.focus();
      const next = [...digits];
      next[index - 1] = '';
      setDigits(next);
    }
  };

  // ── Render ─────────────────────────────────────────────────────────────────
  const boxStyle = {
    width: '2.75rem',
    height: '3.25rem',
    textAlign: 'center',
    fontSize: 'var(--text-xl)',
    fontWeight: 'var(--font-bold)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    background: 'var(--color-bg-elevated)',
    color: 'var(--color-text)',
  };

  const footer = (
    <div style={{ display: 'flex', gap: '0.5rem', justifyContent: 'flex-end' }}>
      <Button onClick={onClose} variant="ghost" disabled={submitting}>
        Cancelar
      </Button>
      <Button
        onClick={sendOtp}
        variant="secondary"
        disabled={cooldownSec > 0 || sending || submitting}
      >
        {cooldownSec > 0 ? `Reenviar en ${cooldownSec}s` : 'Reenviar código'}
      </Button>
    </div>
  );

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={`Verificar WhatsApp${candidateName ? ` — ${candidateName}` : ''}`}
      footer={footer}
    >
      <div style={{ padding: '1.5rem', display: 'flex', flexDirection: 'column', gap: '1rem' }}>
        {sending && (
          <div style={{ display: 'flex', justifyContent: 'center', padding: '1.5rem' }}>
            <LoadingSpinner />
            <span style={{ marginLeft: '0.75rem', color: 'var(--color-text-muted)' }}>
              Enviando código por WhatsApp…
            </span>
          </div>
        )}

        {!sending && (
          <>
            <p style={{ color: 'var(--color-text)', margin: 0 }}>
              {maskedPhone
                ? <>Te mandamos un código de 6 dígitos a <strong>{maskedPhone}</strong>. Ingresalo abajo para confirmar.</>
                : 'Ingresá el código de 6 dígitos que te mandamos por WhatsApp.'}
            </p>

            {/* 6 cajitas */}
            <div
              role="group"
              aria-label="Código de verificación de 6 dígitos"
              style={{
                display: 'flex',
                gap: '0.5rem',
                justifyContent: 'center',
                flexWrap: 'wrap',
              }}
            >
              {digits.map((d, i) => (
                <input
                  key={i}
                  ref={(el) => { inputRefs.current[i] = el; }}
                  type="text"
                  inputMode="numeric"
                  pattern="[0-9]*"
                  autoComplete="one-time-code"
                  maxLength={1}
                  value={d}
                  onChange={(e) => handleDigitChange(i, e.target.value)}
                  onKeyDown={(e) => handleKeyDown(i, e)}
                  disabled={submitting}
                  aria-label={`Dígito ${i + 1} de 6`}
                  style={boxStyle}
                />
              ))}
            </div>

            {submitting && (
              <div style={{ display: 'flex', justifyContent: 'center', alignItems: 'center', gap: '0.5rem' }}>
                <LoadingSpinner />
                <span style={{ color: 'var(--color-text-muted)' }}>Verificando…</span>
              </div>
            )}

            {errorMsg && (
              <div
                role="alert"
                style={{
                  color: 'var(--color-error)',
                  background: 'var(--color-error-bg, #fef2f2)',
                  padding: '0.75rem',
                  borderRadius: 'var(--radius-sm)',
                  fontSize: 'var(--text-sm)',
                }}
              >
                {errorMsg}
              </div>
            )}

            <p style={{ color: 'var(--color-text-muted)', fontSize: 'var(--text-xs)', margin: 0 }}>
              ¿No te llegó? Esperá unos segundos y pedí un reenvío. El código vence en 10 minutos.
            </p>
          </>
        )}
      </div>
    </Modal>
  );
};

export default CoordinatorWhatsappVerifyModal;
