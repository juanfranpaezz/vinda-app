import React, { useState } from 'react';
import { selfEnrollProfessional } from '../../services/api/professionalManagementAPI';
import { showConfirm } from '../../utils/showConfirm';
import { showToast } from '../../utils/showToast';
import LoadingSpinner from '../ui/LoadingSpinner';

/**
 * Botón de auto-promoción: permite al dueño sumarse como profesional de su propia empresa.
 *
 * Se renderiza solo cuando isCurrentUser && isOwner && !isProfessional (condición evaluada
 * en DashboardTeam.jsx antes de montar este componente — la guarda vive en el padre).
 *
 * Comportamiento (Q4=B — confirmación simple):
 *   1. El dueño hace clic en "Agregar mi perfil profesional".
 *   2. Se muestra confirmación vía showConfirm global (mismo patrón que DashboardTeam).
 *   3. Si confirma: POST /owner/companies/{companyId}/self-enroll-professional (F1-BE-2).
 *   4. El backend crea ProfessionalProfile con nombre/foto del UserAccount + duración 30 min.
 *   5. Se llama onSuccess() para que DashboardTeam refresque la lista.
 *   6. Se muestra toast de éxito.
 *
 * El endpoint backend aún no existe (lo crea F1-BE-2 en Bloque 3b) — el cliente API
 * ya está declarado en professionalManagementAPI.selfEnrollProfessional().
 *
 * @param {number} companyId - ID de la empresa (obligatorio para el POST)
 * @param {Function} onSuccess - Callback para refrescar la lista de equipo (loadData en DT)
 */
const OwnerSelfEnrollButton = ({ companyId, onSuccess }) => {
  const [loading, setLoading] = useState(false);

  const handleClick = async () => {
    // showConfirm retorna Promise<boolean> — mismo patrón de confirmación que handleCancelInvitation
    const confirmed = await showConfirm(
      '¿Querés sumarte como profesional?\nLos clientes podrán reservar turnos con vos. Podés configurar bio, horarios y servicios después desde tu perfil.',
      {
        title: '¿Sumarte como profesional?',
        confirmText: 'Sí, sumarme',
        cancelText: 'Cancelar',
        danger: false,
      }
    );

    if (!confirmed) return;

    setLoading(true);
    try {
      await selfEnrollProfessional(companyId);
      // GAP-3 (commit b86abbf4): el JWT actual del dueño no incluye el rol PROFESSIONAL
      // recién agregado. Se renueva automáticamente al cerrar y volver a abrir sesión.
      showToast('¡Listo! Ya sos parte del equipo como profesional. Cerrá sesión y volvé a entrar para acceder a tu agenda.', 'success');
      // Refrescar la lista de equipo en DashboardTeam
      onSuccess?.();
    } catch (err) {
      // Error genérico amigable — el dueño no necesita detalles técnicos del fallo
      showToast('No pudimos sumarte como profesional. Intentá de nuevo o contactá soporte.', 'error');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="owner-self-enroll" style={styles.container}>
      <p style={styles.description}>
        Aún no tenés perfil profesional.<br />
        Si atendés clientes, podés sumarte como profesional de tu propio equipo.
      </p>
      <button
        onClick={handleClick}
        disabled={loading || !companyId}
        aria-label="Agregar mi perfil profesional"
        style={{
          ...styles.button,
          /* Desactivar si companyId es null/undefined (contexto no cargó todavía) o durante loading */
          opacity: (loading || !companyId) ? 0.7 : 1,
          cursor: (loading || !companyId) ? 'not-allowed' : 'pointer',
        }}
      >
        {loading ? (
          /* Spinner inline pequeño durante el POST — no bloquea toda la pantalla */
          <span style={styles.loadingInner}>
            <LoadingSpinner size="sm" />
            <span>Procesando...</span>
          </span>
        ) : (
          <span style={styles.buttonInner}>
            {/* ✚ como texto plano — no emoji gráfico, compatible con todos los SO */}
            <span aria-hidden="true">✚</span>
            <span>Agregar mi perfil profesional</span>
          </span>
        )}
      </button>
    </div>
  );
};

/**
 * Estilos inline con tokens de diseño.
 * Se usan inline (no clase CSS) porque el componente es autocontenido y pequeño.
 * Tokens de tokens.css — NUNCA hex hardcodeados. R-46: decisión justificada.
 */
const styles = {
  container: {
    marginTop: '8px',
    padding: '10px 12px',
    borderRadius: 'var(--radius-md)',
    border: '1px dashed var(--color-border)',
    background: 'var(--color-surface)',
  },
  description: {
    margin: '0 0 10px',
    fontSize: '13px',
    lineHeight: '1.5',
    color: 'var(--color-text-secondary)',
  },
  button: {
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    gap: '6px',
    padding: '8px 14px',
    minHeight: 'var(--min-touch-target)', /* WCAG: mínimo 44px de touch target */
    borderRadius: 'var(--radius-sm)',
    border: '1px solid var(--color-primary)',
    background: 'transparent',
    color: 'var(--color-primary)',
    fontSize: '13px',
    fontWeight: 600,
    transition: 'var(--transition-fast)',
    /* Diseño ghost (outline) — no CTA primario: el dueño puede ignorarlo si no atiende clientes */
  },
  buttonInner: {
    display: 'flex',
    alignItems: 'center',
    gap: '6px',
  },
  loadingInner: {
    display: 'flex',
    alignItems: 'center',
    gap: '8px',
  },
};

export default OwnerSelfEnrollButton;
