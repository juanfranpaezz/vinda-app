package com.vinda.vinda.exception;

/**
 * Lanzada cuando un usuario logueado intenta crear una empresa sin haber verificado su email.
 *
 * <p>HTTP Status: 412 Precondition Failed (E1 / Q5=A — refactor flujo único 2026-05-06).
 *
 * <p>Diferencia con UnauthorizedException (401): el usuario ESTÁ autenticado, pero no
 * cumple un pre-requisito de negocio (email confirmado). El frontend usa el 412 para
 * mostrar un CTA "Reenviar email de verificación" sin desloguear al usuario.
 */
public class EmailNotVerifiedException extends RuntimeException {

    public EmailNotVerifiedException(String message) {
        super(message);
    }
}
