package com.vinda.vinda.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado tras un registro exitoso (OWNER, CONSUMER+phone o CONSUMER+email).
 *
 * Carga útil intencionalmente mínima ({@code userId}): el listener corre en otro hilo
 * via {@code @Async + @TransactionalEventListener(AFTER_COMMIT)} y debe recargar la entidad
 * desde su propio EntityManager para evitar LazyInitializationException de una entidad
 * detachada del thread original.
 *
 * Por qué evento + AFTER_COMMIT en vez de llamada directa: si la lógica downstream
 * (ej. crear notificaciones in-app) corre dentro de la misma transacción de registro,
 * inserta filas con FK al user_account aún no commiteado → MySQL toma shared lock sobre
 * la fila padre → la inner @Transactional(REQUIRES_NEW) espera que la outer commitee →
 * outer espera que la inner termine para retornar → deadlock circular → Lock wait timeout
 * exceeded a los 50s. Producción 2026-05-16 18:30 confirma este patrón. AFTER_COMMIT
 * garantiza que la fila user_account ya está visible cuando arranca el listener.
 */
@Getter
public class UserRegisteredEvent extends ApplicationEvent {

    private final Long userId;

    public UserRegisteredEvent(Object source, Long userId) {
        super(source);
        this.userId = userId;
    }
}
