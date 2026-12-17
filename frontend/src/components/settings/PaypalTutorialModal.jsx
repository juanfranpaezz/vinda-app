/**
 * PaypalTutorialModal
 *
 * Modal con tutorial de 7 pasos para que el owner obtenga sus credenciales
 * de PayPal Developer y pueda conectar su cuenta.
 *
 * Decisiones de diseño:
 * - CEO Q10=A (2026-05-10): tutorial inline con capturas paso a paso.
 * - DECISIÓN CEO 2026-05-10: capturas reales esperan entrega manual del CEO o diseñador.
 *   Las imágenes se cargan desde /assets/paypal-tutorial/paso-N.png cuando estén disponibles.
 *   Mientras no existan, se muestra un placeholder con borde discontinuo y leyenda clara.
 * - Reutiliza Modal.jsx existente del sistema de diseño VINDA — no inventamos modal propio.
 * - D6 (Bloque D plan partitioned-crafting-hummingbird).
 */
import React, { useState, useCallback } from 'react';
import Modal from '../ui/Modal';
import './PaypalTutorialModal.css';

/** Total de pasos del tutorial. Ajustar aquí si el CEO entrega más capturas. */
const TOTAL_PASOS = 7;

/**
 * Contenido de cada paso del tutorial.
 * Copy en castellano, aproximadamente 30-50 palabras por paso.
 * Las imágenes son placeholders hasta que el CEO/diseñador entregue las capturas reales.
 */
const PASOS = [
  {
    titulo: 'Acceder a PayPal Developer',
    texto:
      'Entrá a https://developer.paypal.com/dashboard/ con tu cuenta de PayPal Business. Si todavía no tenés una cuenta Business, hacé el upgrade desde paypal.com → tu cuenta → tipo de cuenta → Business. Es gratis y tarda menos de 5 minutos.',
    // Ruta relativa a /public. Imagen real pendiente entrega CEO/diseñador.
    imagen: '/assets/paypal-tutorial/paso-1.png',
    altImagen: 'Captura del dashboard de PayPal Developer',
  },
  {
    titulo: 'Ir a Apps & Credentials',
    texto:
      'Una vez dentro del panel de PayPal Developer, andá al menú lateral "Apps & Credentials". Ahí vas a ver las aplicaciones que tenés creadas. Si es tu primera vez, la lista va a estar vacía.',
    imagen: '/assets/paypal-tutorial/paso-2.png',
    altImagen: 'Captura de la sección Apps & Credentials',
  },
  {
    titulo: 'Elegir el modo de trabajo',
    texto:
      'Elegí si querés crear la app en modo Sandbox (pruebas, sin plata real) o Live (cobros reales). Para empezar y grabar demos, te recomendamos Sandbox. Después podés crear otra app en Live cuando estés lista para cobrar de verdad.',
    imagen: '/assets/paypal-tutorial/paso-3.png',
    altImagen: 'Captura del selector Sandbox / Live en PayPal Developer',
  },
  {
    titulo: 'Crear una nueva aplicación',
    texto:
      'Hacé clic en el botón "Create App". Ponele un nombre descriptivo a tu aplicación, por ejemplo "VINDA Cobros". En el campo de tipo de app, seleccioná "Merchant" (vendedor). Después hacé clic en "Create App" para confirmar.',
    imagen: '/assets/paypal-tutorial/paso-4.png',
    altImagen: 'Captura del formulario de creación de app en PayPal Developer',
  },
  {
    titulo: 'Copiar el Client ID y el Client Secret',
    texto:
      'Una vez creada la app, vas a ver el "Client ID" arriba y el "Secret" abajo (tenés que hacer clic en "Show" para verlo). Copiá ambos en un lugar seguro. El Secret solo se muestra una vez — si lo perdés, tenés que generar uno nuevo.',
    imagen: '/assets/paypal-tutorial/paso-5.png',
    altImagen: 'Captura del Client ID y Secret en la app de PayPal Developer',
  },
  {
    titulo: 'Pegar las credenciales en VINDA',
    texto:
      'Volvé a esta pantalla de VINDA y pegá el Client ID y el Secret en los campos del formulario. Acordate de elegir el mismo modo (Sandbox o Live) que usaste para crear la app. Si los modos no coinciden, la conexión va a fallar.',
    imagen: '/assets/paypal-tutorial/paso-6.png',
    altImagen: 'Captura del formulario de conexión PayPal en VINDA',
  },
  {
    titulo: '¡Listo para cobrar en dólares!',
    texto:
      'Si todo está bien, vas a ver el badge verde "PayPal conectado" y el indicador del modo (SANDBOX o LIVE). Tus clientes del exterior ya pueden pagarte en dólares. Si te da error, revisá que el modo coincida con las credenciales que copiaste.',
    imagen: '/assets/paypal-tutorial/paso-7.png',
    altImagen: 'Captura de VINDA con PayPal conectado exitosamente',
  },
];

/**
 * Componente de imagen de un paso. Intenta cargar la imagen real; si no existe,
 * muestra un placeholder con leyenda clara (decisión CEO 2026-05-10).
 */
const ImagenPaso = ({ src, alt, numeroPaso }) => {
  const [error, setError] = useState(false);

  return (
    <div className="ptm-imagen-wrapper" aria-label={alt}>
      {!error ? (
        <img
          src={src}
          alt={alt}
          className="ptm-imagen"
          onError={() => setError(true)}
          loading="lazy"
        />
      ) : (
        // Placeholder hasta que el CEO entregue la captura real
        <div className="ptm-imagen-placeholder" aria-label={`Captura del paso ${numeroPaso} — imagen pendiente`}>
          <span className="ptm-imagen-placeholder-num">{numeroPaso}</span>
          <span className="ptm-imagen-placeholder-texto">
            Captura del paso {numeroPaso} — pendiente entrega CEO/diseñador
          </span>
        </div>
      )}
    </div>
  );
};

const PaypalTutorialModal = ({ isOpen, onClose }) => {
  // Índice del paso actual (0-based internamente, mostrado como 1-based al usuario)
  const [pasoActual, setPasoActual] = useState(0);

  const irAPasoAnterior = useCallback(() => {
    setPasoActual((prev) => Math.max(0, prev - 1));
  }, []);

  const irAPasoSiguiente = useCallback(() => {
    setPasoActual((prev) => Math.min(TOTAL_PASOS - 1, prev + 1));
  }, []);

  // Al cerrar el modal, volvemos siempre al primer paso para la próxima apertura
  const handleClose = useCallback(() => {
    // Reseteo diferido para que no se vea el salto visual mientras se cierra la animación
    setTimeout(() => setPasoActual(0), 200);
    onClose();
  }, [onClose]);

  const paso = PASOS[pasoActual];
  const esPrimero = pasoActual === 0;
  const esUltimo = pasoActual === TOTAL_PASOS - 1;

  return (
    <Modal
      isOpen={isOpen}
      onClose={handleClose}
      title="Cómo sacar tus credenciales de PayPal Developer"
    >
      <div className="ptm-contenido">

        {/* Indicador de progreso */}
        <div className="ptm-progreso" aria-label={`Paso ${pasoActual + 1} de ${TOTAL_PASOS}`}>
          <span className="ptm-progreso-texto">
            Paso {pasoActual + 1} de {TOTAL_PASOS}
          </span>
          <div className="ptm-progreso-barra" role="progressbar" aria-valuenow={pasoActual + 1} aria-valuemin={1} aria-valuemax={TOTAL_PASOS}>
            {PASOS.map((_, i) => (
              <button
                key={i}
                className={`ptm-progreso-punto${i === pasoActual ? ' ptm-progreso-punto--activo' : ''}${i < pasoActual ? ' ptm-progreso-punto--hecho' : ''}`}
                onClick={() => setPasoActual(i)}
                aria-label={`Ir al paso ${i + 1}`}
                title={PASOS[i].titulo}
              />
            ))}
          </div>
        </div>

        {/* Número grande del paso */}
        <div className="ptm-paso-header">
          <span className="ptm-paso-numero" aria-hidden="true">{pasoActual + 1}</span>
          <h4 className="ptm-paso-titulo">{paso.titulo}</h4>
        </div>

        {/* Imagen del paso (real o placeholder) */}
        <ImagenPaso
          src={paso.imagen}
          alt={paso.altImagen}
          numeroPaso={pasoActual + 1}
        />

        {/* Texto explicativo */}
        <p className="ptm-paso-texto">{paso.texto}</p>

        {/* Navegación entre pasos */}
        <div className="ptm-navegacion">
          {/* Anterior — oculto en el primer paso */}
          {!esPrimero ? (
            <button
              className="ptm-btn ptm-btn--secundario"
              onClick={irAPasoAnterior}
              aria-label="Paso anterior"
            >
              ← Anterior
            </button>
          ) : (
            <div /> /* Espaciador para mantener flex justify-content */
          )}

          {/* Siguiente o Cerrar en el último paso */}
          {!esUltimo ? (
            <button
              className="ptm-btn ptm-btn--primario"
              onClick={irAPasoSiguiente}
              aria-label="Siguiente paso"
            >
              Siguiente →
            </button>
          ) : (
            <button
              className="ptm-btn ptm-btn--primario ptm-btn--cerrar"
              onClick={handleClose}
              aria-label="Cerrar el tutorial"
            >
              ¡Entendido, cerrar!
            </button>
          )}
        </div>

      </div>
    </Modal>
  );
};

export default PaypalTutorialModal;
