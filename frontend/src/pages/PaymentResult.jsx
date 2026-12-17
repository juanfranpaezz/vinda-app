import React, { useEffect, useState } from 'react';
import { useSearchParams, useNavigate } from 'react-router-dom';
import './PaymentResult.css';

/**
 * Handles the redirect back from MercadoPago Checkout Pro.
 *
 * MercadoPago redirects to:
 *   /booking/payment/success?appointmentId=X&payment_id=Y&status=approved
 *   /booking/payment/failure?appointmentId=X
 *   /booking/payment/pending?appointmentId=X
 *
 * For remaining-balance payments (LF-2), MP redirects to:
 *   /booking/payment/remaining/success?appointmentId=X
 *   /booking/payment/remaining/failure?appointmentId=X
 *   /booking/payment/remaining/pending?appointmentId=X
 *
 * The `result` prop determines which screen to show: 'success' | 'failure' | 'pending'
 * The `paymentType` prop distinguishes seña ('default') vs cobro restante ('remaining').
 * Defaults to 'default' (seña) for backwards compatibility with existing routes.
 */
const PaymentResult = ({ result, paymentType = 'default' }) => {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const appointmentId = searchParams.get('appointmentId');
  const [countdown, setCountdown] = useState(8);

  // Auto-redirect to appointments list after countdown.
  // CAT04-006: do NOT auto-redirect on failure — user needs time to read and
  // decide whether to retry. Auto-redirect on failure caused confusion and
  // made the "retry" button unreachable before the timer fired.
  useEffect(() => {
    if (result === 'failure') return; // no auto-redirect for failed payments
    const timer = setInterval(() => {
      setCountdown((prev) => {
        if (prev <= 1) {
          clearInterval(timer);
          navigate('/client/agenda', { replace: true });
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => clearInterval(timer);
  }, [navigate, result]);

  // P0 LF-2 callback routes missing — detected by smoke-test-plan 2026-05-08, CEO directive.
  // paymentType='remaining' → cobro saldo 65%. paymentType='default' → seña inicial.
  const isRemaining = paymentType === 'remaining';

  const config = {
    success: {
      icon: '',
      title: '¡Pago exitoso!',
      subtitle: isRemaining
        ? 'Tu pago restante fue acreditado correctamente.'
        : 'Tu seña fue acreditada correctamente.',
      detail: isRemaining
        ? 'El saldo de tu turno está saldado. Te enviamos un comprobante por email.'
        : 'Tu turno está confirmado y pagado. Te enviamos un comprobante por email.',
      colorClass: 'payment-result--success',
    },
    pending: {
      icon: '',
      title: 'Pago pendiente',
      subtitle: 'Tu pago está siendo procesado.',
      detail: 'Esto puede demorar unos minutos. Te avisaremos por email cuando se confirme.',
      colorClass: 'payment-result--pending',
    },
    failure: {
      icon: '',
      title: 'Pago no completado',
      subtitle: 'No pudimos procesar tu pago.',
      detail: isRemaining
        ? 'El saldo de tu turno no fue cobrado. Podés intentarlo nuevamente desde "Mis turnos".'
        : 'Tu turno fue reservado pero la seña no fue cobrada. Podés intentarlo nuevamente desde "Mis turnos".',
      colorClass: 'payment-result--failure',
    },
  };

  const { icon, title, subtitle, detail, colorClass } = config[result] ?? config.failure;

  return (
    <div className={`payment-result ${colorClass}`}>
      <div className="payment-result__card">
        <div className="payment-result__icon">{icon}</div>
        <h1 className="payment-result__title">{title}</h1>
        <p className="payment-result__subtitle">{subtitle}</p>
        <p className="payment-result__detail">{detail}</p>

        {appointmentId && (
          <p className="payment-result__ref">
            Turno <strong>#{appointmentId}</strong>
          </p>
        )}

        <div className="payment-result__actions">
          <button
            className="btn-primary"
            onClick={() => navigate('/client/agenda', { replace: true })}
          >
            Ver mis turnos
          </button>
          {result === 'failure' && (
            // CAT04-006: retry must navigate to agenda with state flag so the
            // agenda page can surface the "Pagar seña" CTA for the specific
            // appointment. Previously both buttons went to the same destination,
            // making retry functionally identical to "Ver mis turnos".
            // R-phase T20 BLOCKER-2: retryPaymentForAppointmentId state is written but
            // AgendaView.jsx has no consumer — button text changed to describe actual
            // behaviour until the consumer is implemented.
            <button
              className="btn-secondary"
              onClick={() =>
                navigate('/client/agenda', {
                  replace: true,
                  state: { retryPaymentForAppointmentId: appointmentId },
                })
              }
            >
              Ver mis turnos
            </button>
          )}
        </div>

        {result !== 'failure' && (
          <p className="payment-result__countdown">
            Redirigiendo en {countdown}s…
          </p>
        )}
      </div>
    </div>
  );
};

export default PaymentResult;
