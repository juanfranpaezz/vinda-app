package com.vinda.vinda.model.dto.payment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Respuesta del endpoint GET /api/owner/payment-readiness.
 *
 * Indica qué tan "lista para cobrar" está la empresa del owner autenticado.
 * Se calcula sobre 4 items: plan activo + MP conectado + PayPal conectado + ≥1 servicio con precio.
 *
 * Voto CEO Q5=A (2026-05-10): NO almacenar CBU — el % se deriva siempre en runtime,
 * nunca se persiste en la base de datos. Calcular en cada request es aceptable porque
 * los 4 checks son O(1) (boolean de Company + EXISTS subquery en dos tablas indexadas).
 *
 * El frontend lo usa para renderizar la tarjeta de progreso "Configurá tus pagos".
 * Voto CEO P3=A: la tarjeta se oculta con animación cuando percent llega a 100.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentReadinessDTO {

    /**
     * Porcentaje de items completados sobre el total de 4 items.
     * Rango: 0, 25, 50, 75 o 100.
     * Entero — el frontend no necesita decimales para una barra de progreso de 4 pasos.
     */
    private int percent;

    /**
     * Lista de los 4 items de configuración de pagos.
     * Orden estable: PLAN → MP → PAYPAL → SERVICE_PRICE.
     * El orden importa porque el frontend los muestra como checklist en ese orden.
     */
    private List<ReadinessItemDTO> items;

    /**
     * Un ítem individual de la lista de configuración.
     * Anidado en el DTO padre para mantener el contrato cohesivo:
     * cliente sabe que ReadinessItemDTO solo existe en el contexto de PaymentReadinessDTO.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReadinessItemDTO {

        /**
         * Clave técnica del item.
         * Valores posibles: "PLAN", "MP", "PAYPAL", "SERVICE_PRICE".
         * El frontend puede usar la key para decidir ícono / navegación sin depender del label.
         */
        private String key;

        /**
         * Etiqueta en castellano para mostrar al owner en la UI.
         * Ejemplo: "Tu plan está activo", "MercadoPago conectado".
         */
        private String label;

        /**
         * TRUE si este item ya fue configurado por el owner.
         * FALSE si todavía falta configurarlo.
         */
        private boolean done;

        /**
         * Ruta a la que navegar si el owner hace clic en este item (aún incompleto).
         * NULL si no hay acción directa (caso raro — todos los items tienen CTA en V1.0).
         *
         * Por qué String y no una constante: el frontend conoce las rutas de navegación;
         * el backend solo devuelve el string. Evita acoplamiento de rutas SPA en Java.
         */
        private String ctaLink;
    }
}
