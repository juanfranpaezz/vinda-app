import React, { useEffect, useState, useRef } from 'react';
import { Link } from 'react-router-dom';
import { CheckCircle, Circle, ChevronRight } from 'lucide-react';
import Card from '../ui/Card';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import ErrorMessage from '../ui/ErrorMessage';
import { getPaymentReadiness } from '../../services/api/paymentAPI';
import './PaymentReadinessCard.css';

/**
 * Widget "Tu negocio está N% listo para cobrar".
 *
 * [UX-LOCK] P3=A — al llegar al 100%, la tarjeta se oculta con animación de salida
 * (opacity + max-height → 0) durante ~600ms, luego se desmonta completamente.
 * Decisión CEO confirmada 2026-05-10. Ver plan partitioned-crafting-hummingbird.md Bloque F.
 *
 * Fallback silencioso: si el endpoint no existe todavía (backend F corriendo en paralelo),
 * el componente devuelve null sin montar nada visible. No es un error crítico.
 */
const PaymentReadinessCard = ({ companyId }) => {
  const [data, setData]       = useState(null);   // {percent, items}
  const [loading, setLoading] = useState(true);
  const [error, setError]     = useState(false);

  // Controla la animación de salida cuando percent === 100.
  // "idle" | "exiting" | "exited"
  const [exitState, setExitState] = useState('idle');
  const exitTimerRef = useRef(null);

  const load = async () => {
    setLoading(true);
    setError(false);
    try {
      const result = await getPaymentReadiness();
      // El backend puede devolver la data directamente o envuelta en { data: ... } por axios.
      // Normalizamos: tomamos result.data si existe, si no result directamente.
      const payload = result?.data ?? result;
      if (payload && typeof payload.percent === 'number') {
        setData(payload);
      } else {
        // Respuesta inesperada — fallback silencioso (backend aún no implementado).
        setData(null);
      }
    } catch {
      // Silent fallback: el widget no se muestra si el endpoint falla.
      // Esto cubre el caso de race condition con F backend corriendo en paralelo.
      setData(null);
      setError(true);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (!companyId) return;
    load();
    // Limpiar temporizador de animación de salida si el componente se desmonta antes.
    return () => { if (exitTimerRef.current) clearTimeout(exitTimerRef.current); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [companyId]);

  // Disparar animación de salida cuando los datos llegan al 100%.
  useEffect(() => {
    if (data?.percent === 100 && exitState === 'idle') {
      // Pequeño delay para que el usuario vea el 100% un instante antes de ocultar.
      exitTimerRef.current = setTimeout(() => {
        setExitState('exiting');
        // Después del tiempo de la transición CSS (~600ms), marcar como desmontado.
        exitTimerRef.current = setTimeout(() => {
          setExitState('exited');
        }, 650);
      }, 800);
    }
  }, [data?.percent, exitState]);

  // --- Estados de renderizado ---

  // Si el backend no está listo todavía, no montamos nada (fallback silencioso).
  if (!loading && (error || data === null)) return null;

  // Animación completada: el componente se retira del DOM.
  if (exitState === 'exited') return null;

  // Mientras carga: spinner compacto.
  if (loading) {
    return (
      <div className="prc-wrapper">
        <Card className="prc-card">
          <LoadingSpinnerBlock size="sm" minHeight="80px" />
        </Card>
      </div>
    );
  }

  const { percent, items = [] } = data;

  return (
    // La clase "prc-wrapper--exiting" activa la transición CSS de salida.
    <div className={`prc-wrapper${exitState === 'exiting' ? ' prc-wrapper--exiting' : ''}`}>
      <Card className="prc-card">

        {/* Encabezado: porcentaje y título */}
        <div className="prc-header">
          <div className="prc-percent" aria-label={`${percent} por ciento listo`}>
            {percent}%
          </div>
          <h2 className="prc-title">
            Tu negocio está listo para cobrar
          </h2>
        </div>

        {/* Barra de progreso */}
        {/* Ancho dinámico via variable CSS inline — evita style={width: string} arbitrario */}
        <div
          className="prc-progress-track"
          role="progressbar"
          aria-valuenow={percent}
          aria-valuemin={0}
          aria-valuemax={100}
        >
          <div
            className="prc-progress-fill"
            style={{ '--prc-progress-width': `${percent}%` }}
          />
        </div>

        {/* Lista de items */}
        {items.length > 0 && (
          <ul className="prc-items" aria-label="Pasos para estar listo para cobrar">
            {items.map((item) => {
              const inner = (
                <div className="prc-item__inner">
                  <span
                    className={`prc-item__icon ${item.done ? 'prc-item__icon--done' : 'prc-item__icon--pending'}`}
                    aria-hidden="true"
                  >
                    {item.done
                      ? <CheckCircle size={18} />
                      : <Circle size={18} />
                    }
                  </span>
                  <span className={`prc-item__label ${item.done ? 'prc-item__label--done' : ''}`}>
                    {item.label}
                  </span>
                  {/* Flecha solo si el item no está completo y tiene enlace destino */}
                  {!item.done && item.ctaLink && (
                    <ChevronRight size={14} className="prc-item__chevron" aria-hidden="true" />
                  )}
                </div>
              );

              return (
                <li key={item.key} className="prc-item">
                  {/* Item clickeable solo si está pendiente y tiene enlace */}
                  {!item.done && item.ctaLink ? (
                    <Link to={item.ctaLink} className="prc-item__link">
                      {inner}
                    </Link>
                  ) : (
                    inner
                  )}
                </li>
              );
            })}
          </ul>
        )}

      </Card>
    </div>
  );
};

export default PaymentReadinessCard;
