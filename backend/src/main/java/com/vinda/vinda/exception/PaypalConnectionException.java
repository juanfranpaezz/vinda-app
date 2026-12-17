package com.vinda.vinda.exception;

/**
 * Lanzada cuando la API de PayPal no está disponible (timeout, 5xx, network
 * error) o devuelve un 4xx distinto de 401 durante el flujo de conexión inicial.
 *
 * Distinta de {@link InvalidPaypalCredentialsException} (401 = credenciales
 * malas, no se reintenta) y de {@link PaypalRetriableException} (operaciones
 * runtime ya cargadas). Esta es específica del onboarding y se muestra al owner
 * con mensaje "intentá de nuevo en unos minutos".
 *
 * Mensaje user-facing en castellano por R-11.
 */
public class PaypalConnectionException extends RuntimeException {

    public PaypalConnectionException(String message) {
        super(message);
    }

    public PaypalConnectionException(String message, Throwable cause) {
        super(message, cause);
    }
}
