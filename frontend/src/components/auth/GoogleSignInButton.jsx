import React, { useEffect, useRef, useState } from 'react';
import './GoogleSignInButton.css';

const GOOGLE_CLIENT_ID = import.meta.env.VITE_GOOGLE_CLIENT_ID;

/**
 * Botón "Continuar con Google" usando Google Identity Services (GIS).
 * Se oculta automáticamente si no hay VITE_GOOGLE_CLIENT_ID configurado.
 *
 * Props:
 *   onSuccess(credential: string) — callback con el ID token de Google
 *   onError(error: Error) — callback en caso de error
 *   loading: boolean — deshabilitar el botón mientras se procesa
 */
const GoogleSignInButton = ({ onSuccess, onError, loading = false }) => {
  const buttonRef = useRef(null);
  const [gisReady, setGisReady] = useState(false);

  useEffect(() => {
    if (!GOOGLE_CLIENT_ID) return;

    // Esperar a que el script GIS esté disponible (max 10 reintentos × 500ms = 5 segundos)
    const MAX_RETRIES = 10;
    let attempts = 0;
    const checkGis = () => {
      if (window.google?.accounts?.id) {
        setGisReady(true);
        return;
      }
      attempts += 1;
      if (attempts < MAX_RETRIES) {
        setTimeout(checkGis, 500);
      } else {
        console.warn('[GoogleSignInButton] GIS no cargó después de', MAX_RETRIES, 'intentos');
      }
    };
    checkGis();
  }, []);

  useEffect(() => {
    if (!gisReady || !buttonRef.current || !GOOGLE_CLIENT_ID) return;

    try {
      window.google.accounts.id.initialize({
        client_id: GOOGLE_CLIENT_ID,
        callback: (response) => {
          if (response.credential) {
            onSuccess(response.credential);
          } else {
            onError(new Error('No se recibió credencial de Google'));
          }
        },
        auto_select: false,
        cancel_on_tap_outside: true,
      });

      window.google.accounts.id.renderButton(buttonRef.current, {
        type: 'standard',
        theme: 'outline',
        size: 'large',
        text: 'continue_with',
        shape: 'rectangular',
        logo_alignment: 'left',
        width: buttonRef.current.offsetWidth || 360,
        locale: 'es_AR',
      });
    } catch (err) {
      console.error('[GoogleSignInButton] Error inicializando GIS:', err);
    }
  }, [gisReady, onSuccess, onError]);

  // Si no hay Client ID configurado, no renderizar nada
  if (!GOOGLE_CLIENT_ID) return null;

  return (
    <div
      style={{
        width: '100%',
        opacity: loading ? 0.6 : 1,
        pointerEvents: loading ? 'none' : 'auto',
        transition: 'opacity 0.2s',
      }}
      aria-label="Continuar con Google"
    >
      {/* GIS renderiza el botón oficial de Google dentro de este div */}
      <div ref={buttonRef} className="gsb-btn-ref" />
      {/* Fallback si GIS no cargó aún */}
      {!gisReady && (
        <button
          disabled
          className="gsb-fallback"
        >
          <GoogleLogo />
          Continuar con Google
        </button>
      )}
    </div>
  );
};

// SVG oficial del logo de Google (4 colores)
const GoogleLogo = () => (
  <svg width="18" height="18" viewBox="0 0 18 18" xmlns="http://www.w3.org/2000/svg" aria-hidden>
    <path d="M17.64 9.2c0-.637-.057-1.251-.164-1.84H9v3.481h4.844c-.209 1.125-.843 2.078-1.796 2.717v2.258h2.908c1.702-1.567 2.684-3.875 2.684-6.615z" fill="#4285F4"/>
    <path d="M9 18c2.43 0 4.467-.806 5.956-2.184l-2.908-2.258c-.806.54-1.837.86-3.048.86-2.344 0-4.328-1.584-5.036-3.711H.957v2.332A8.997 8.997 0 0 0 9 18z" fill="#34A853"/>
    <path d="M3.964 10.707A5.41 5.41 0 0 1 3.682 9c0-.593.102-1.17.282-1.707V4.961H.957A8.996 8.996 0 0 0 0 9c0 1.452.348 2.827.957 4.039l3.007-2.332z" fill="#FBBC05"/>
    <path d="M9 3.58c1.321 0 2.508.454 3.44 1.345l2.582-2.58C13.463.891 11.426 0 9 0A8.997 8.997 0 0 0 .957 4.961L3.964 6.293C4.672 4.166 6.656 3.58 9 3.58z" fill="#EA4335"/>
  </svg>
);

export default GoogleSignInButton;
