package com.vinda.vinda.exception;

/**
 * Lanzada cuando un usuario logueado intenta crear una empresa pero ya tiene un
 * UserRoleAssignment(OWNER) activo (BRK-004 V1.0: 1 user = 1 empresa).
 *
 * <p>HTTP Status: 409 Conflict (E2 / Q6=A — refactor flujo único 2026-05-06).
 *
 * <p>El frontend mapea este 409 a copy "Ya sos dueño de tu empresa. Ir al panel →"
 * y redirige al panel owner sin desloguear.
 *
 * <p>Diferencia con InvalidEntityException 409 idempotente: aquí NO retornamos los
 * datos de la empresa existente — el usuario ya está logueado y el frontend puede
 * obtenerlos del JWT (companies[]). Mensaje genérico, no IDs internos en el body.
 */
public class OwnerAlreadyExistsException extends RuntimeException {

    public OwnerAlreadyExistsException(String message) {
        super(message);
    }
}
