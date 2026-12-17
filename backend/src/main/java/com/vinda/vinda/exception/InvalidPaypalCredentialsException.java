package com.vinda.vinda.exception;

/**
 * Lanzada cuando un owner intenta conectar su cuenta PayPal Business pero las
 * credenciales (clientId + clientSecret + paypalMode) no validan contra la API
 * de PayPal: respuesta HTTP 401 al endpoint /v1/oauth2/token.
 *
 * Distinta de {@link PaypalAuthException} (que aplica a operaciones runtime —
 * crear orden, capturar, verificar webhook). Esta excepción es específica del
 * flujo de configuración inicial (POST /api/integrations/paypal/connect).
 *
 * Mensaje user-facing en castellano por R-11 (errores user-facing en castellano).
 *
 * Causas raíz típicas:
 *   - El owner copió mal el clientId o el secret desde el panel PayPal Developer.
 *   - El owner eligió modo LIVE pero pegó credenciales SANDBOX (o viceversa).
 *   - La app PayPal fue eliminada o suspendida en el panel del owner.
 */
public class InvalidPaypalCredentialsException extends RuntimeException {

    public InvalidPaypalCredentialsException(String message) {
        super(message);
    }

    public InvalidPaypalCredentialsException(String message, Throwable cause) {
        super(message, cause);
    }
}
