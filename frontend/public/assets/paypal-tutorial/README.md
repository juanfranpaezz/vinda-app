# Capturas del tutorial PayPal — Pendiente entrega CEO / diseñador

Esta carpeta debe contener **7 capturas reales** del flujo de PayPal Developer,
una por cada paso del tutorial que se muestra en `PaypalTutorialModal.jsx`.

## Archivos esperados

| Archivo        | Paso | Descripción                                                              |
|----------------|------|--------------------------------------------------------------------------|
| `paso-1.png`   | 1    | Pantalla de inicio de sesión / dashboard de PayPal Developer             |
| `paso-2.png`   | 2    | Sección "Apps & Credentials" en el panel lateral                         |
| `paso-3.png`   | 3    | Selector Sandbox / Live con el modo elegido                              |
| `paso-4.png`   | 4    | Formulario "Create App" con nombre y tipo "Merchant"                     |
| `paso-5.png`   | 5    | App creada con Client ID visible y botón "Show" del Secret               |
| `paso-6.png`   | 6    | Formulario de conexión en VINDA con los campos completados               |
| `paso-7.png`   | 7    | Estado final de VINDA con badge verde "PayPal conectado"                 |

## Especificaciones técnicas recomendadas

- Formato: PNG
- Resolución recomendada: 1200 x 675 px (16:9) o similar
- Peso máximo: 300 KB por imagen (comprimir con TinyPNG o similar)
- Sin datos personales ni credenciales reales visibles en las capturas

## Comportamiento del componente mientras no existan estas imágenes

`PaypalTutorialModal.jsx` detecta automáticamente si la imagen no existe (error 404
al cargar el `<img>`) y muestra un placeholder con borde discontinuo y la leyenda
"Captura del paso N — pendiente entrega CEO/diseñador". El modal es completamente
funcional con los placeholders — solo falta el contenido visual.

## Cómo agregar las capturas

1. Tomar las capturas en PayPal Developer Sandbox (sin credenciales reales).
2. Comprimir a <300 KB cada una.
3. Nombrarlas exactamente como se indica en la tabla de arriba.
4. Copiar a esta carpeta.
5. El componente las cargará automáticamente en la próxima actualización del frontend.

---

*Referencia: plan partitioned-crafting-hummingbird.md — Bloque D7.*
*Decisión CEO 2026-05-10: capturas reales esperan entrega manual, no bloqueant el lanzamiento V1.0.*
