/**
 * ProfessionalSettingsPage
 *
 * Settings page for professionals. Currently contains the "Integraciones" tab
 * with Google Calendar OAuth connect/disconnect.
 *
 * Route: /professional/settings (or reached via /settings/integrations after GCal callback)
 *
 * Query params handled:
 *   ?gcal=success  → toast "conectado exitosamente" + clean URL
 *   ?gcal=error    → toast "error al conectar" + clean URL
 *
 * The backend's OAuth callback redirects to /settings/integrations?gcal=...
 * Since we mount this page at both paths, it catches the callback regardless.
 */
import React, { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import GoogleCalendarConnect from '../../components/settings/GoogleCalendarConnect';
import { getGCalAvailability } from '../../services/api/gcalAPI';
import './ProfessionalSettingsPage.css';

const TABS = [
  { id: 'integrations', label: 'Integraciones' },
];

const ProfessionalSettingsPage = () => {
  const [activeTab, setActiveTab] = useState('integrations');
  const [searchParams, setSearchParams] = useSearchParams();
  // R-41: gcalAvailable starts as null (loading) then resolves to true/false.
  // null = don't render yet (avoids flash of button before we know if creds exist).
  const [gcalAvailable, setGcalAvailable] = useState(null);
  const { currentCompany } = useAuth();

  // Read the GCal callback query param once, then clean the URL so a refresh
  // doesn't re-trigger the toast (mirrors MercadoPagoConnect pattern)
  const gcalParam = searchParams.get('gcal');
  useEffect(() => {
    if (gcalParam) {
      // Give GoogleCalendarConnect a tick to mount before we clear the param
      const timer = setTimeout(() => {
        setSearchParams({}, { replace: true });
      }, 100);
      return () => clearTimeout(timer);
    }
  }, [gcalParam, setSearchParams]);

  // R-41: Check once on mount whether Google OAuth2 creds are configured server-side.
  // Public endpoint — no auth needed. If the check fails (network/server error),
  // default to hiding the card (fail-closed: don't show a broken flow).
  useEffect(() => {
    getGCalAvailability()
      .then((data) => setGcalAvailable(data?.available === true))
      .catch(() => setGcalAvailable(false));
  }, []);

  const companyId = currentCompany?.companyId;

  return (
    <div className="prof-settings">
      <div className="prof-settings__header">
        <h1 className="prof-settings__title">Configuración</h1>
      </div>

      {/* Tab bar */}
      <div className="prof-settings__tabs">
        {TABS.map((tab) => (
          <button
            key={tab.id}
            className={`prof-settings__tab${activeTab === tab.id ? ' prof-settings__tab--active' : ''}`}
            onClick={() => setActiveTab(tab.id)}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {/* Tab content */}
      <div className="prof-settings__content">
        {activeTab === 'integrations' && (
          <div className="prof-settings__section">
            {/* Only show "Calendarios externos" section when Google OAuth creds are configured.
                R-41: gcalAvailable === false means GOOGLE_CLIENT_ID is absent/TBD in backend.
                gcalAvailable === null means the check is still loading — show nothing to avoid flash. */}
            {gcalAvailable === true && (
              <>
                <div className="prof-settings__section-title">Calendarios externos</div>
                <p className="prof-settings__section-desc">
                  Conectá calendarios externos para sincronizar tus turnos automáticamente.
                </p>

                {companyId ? (
                  <GoogleCalendarConnect
                    companyId={companyId}
                    queryParam={gcalParam}
                  />
                ) : (
                  <div className="prof-settings__no-company">
                    No hay empresa seleccionada. Seleccioná una empresa para gestionar integraciones.
                  </div>
                )}
              </>
            )}

            {/* When gcalAvailable is null (loading) or false (not configured), show nothing.
                This intentionally leaves the "Integraciones" tab without content in those states.
                If more integrations are added in the future, they go here alongside the gcal block. */}
          </div>
        )}
      </div>
    </div>
  );
};

export default ProfessionalSettingsPage;
