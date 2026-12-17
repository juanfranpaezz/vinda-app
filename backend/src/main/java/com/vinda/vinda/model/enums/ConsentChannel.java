package com.vinda.vinda.model.enums;

/**
 * Canal a través del cual se registró un evento de consentimiento.
 *
 * Requerido por Ley 25.326 Art. 6: el consentimiento debe ser libre, expreso e informado,
 * y el responsable debe poder acreditar el medio por el cual se obtuvo.
 * Este campo cumple el requisito de trazabilidad del canal de obtención.
 */
public enum ConsentChannel {

    /**
     * Consentimiento otorgado desde la aplicación móvil o web del consumidor (pantalla de permisos).
     */
    APP,

    /**
     * Consentimiento otorgado vía mensaje de WhatsApp (template de consentimiento aprobado por Meta).
     * Solo válido si existe un ConsentRecord previo con el template `vinda_consent_walkin` aprobado.
     */
    WHATSAPP,

    /**
     * Consentimiento otorgado desde la interfaz web (deep-link vinda://permissions/:username).
     */
    WEB,

    /**
     * Consentimiento registrado vía llamada directa a la API (integraciones de terceros o tests).
     * Requiere autenticación JWT del consumidor; no puede ser llamado por el negocio en su nombre.
     */
    API,

    /**
     * Acción del sistema (auto-revocación por ausencia >72h, expiración de sesión, etc.).
     * recordedByUserId = null cuando el sistema actúa como agente.
     *
     * AUTO_REVOKED es un estado final en V1: si un consumidor abandona por 72h,
     * se crea un ConsentRecord SYSTEM/REVOKE. El re-engagement requiere un nuevo GRANT
     * (no se puede reactivar el link existente — se crea uno nuevo).
     * Razón: evitar que negocios "reactiven" consents sin acción explícita del consumidor.
     */
    SYSTEM
}
