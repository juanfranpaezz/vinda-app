# @gsd - Get Shit Done Mode

Ejecuta el workflow GSD 2.0 completo para VINDA.

## Uso
```
@gsd [descripción breve de la tarea]
```

## Comportamiento
1. Lee `.planning/{errors,context,mission}.md`
2. Analiza código relevante profundamente
3. Propone plan detallado (formato A-D)
4. Solicita confirmación única: "¿Este plan es el camino?"
5. Ejecuta en lotes chicos (1-3 archivos)
6. Valida con tests automáticos + manual
7. Actualiza `.planning/{plan,decisions,qa,changelog,commit_drafts}.md`
8. Entrega resumen final (máx 6 bullets)

## Reglas Críticas
- Read-first: leer mucho antes de escribir
- Cambios mínimos y óptimos
- NO `&&`/`||` (PowerShell 5.1)
- NO commits/push
- 1 sola confirmación por sesión
- Edge cases obligatorios (multi-tenant/calendario/turnos)

Ver `.cursor/rules/vinda-os-vnext.mdc` y `CLAUDE.md` para detalles completos.

