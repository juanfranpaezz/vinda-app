package com.vinda.vinda.model.enums;

/**
 * Tipo de acción registrada en un ConsentRecord.
 *
 * ConsentRecord es inmutable (@Immutable Hibernate): cada cambio de consentimiento
 * se registra como una nueva fila con la acción correspondiente — nunca se hace UPDATE.
 * Revocación = INSERT nueva fila con action=REVOKE (Ley 25.326 Art. 8: revocación sin efecto retroactivo).
 */
public enum ConsentAction {

    /**
     * El consumidor otorgó consentimiento para una o más permissions.
     * newValue = true, oldValue = null (primera vez) o false (re-grant tras revocación).
     */
    GRANT,

    /**
     * El consumidor revocó un consentimiento previamente otorgado.
     * newValue = false, oldValue = true.
     * Implica: CompanyConsumerLink.activeConsentVersion se pone null y link pasa a inactivo.
     */
    REVOKE,

    /**
     * El consumidor actualizó una permission puntual sin revocar el consentimiento base.
     * Ejemplo: desactivar allowShareHistory manteniendo allowDirectBooking activo.
     * newValue = valor nuevo, oldValue = valor anterior.
     */
    UPDATE
}
