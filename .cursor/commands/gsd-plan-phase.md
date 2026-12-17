# 📋 Comando: Planear Fase

## Propósito
Crear un plan detallado para una fase nueva antes de ejecutar.

## Cuándo Usar
- Antes de empezar una feature grande (> 10 archivos afectados)
- Cuando la tarea tiene múltiples dependencias
- Si el usuario pide "planear X" explícitamente

## Ejecución

### 1. Leer contexto
- `.planning/STATE.md` → estado actual
- `.planning/ROADMAP.md` → qué fases existen
- Identificar número de fase siguiente

### 2. Analizar request del usuario
- Objetivo principal
- Módulos afectados
- Dependencias técnicas
- Riesgos potenciales

### 3. Crear plan en `.planning/plans/phase-XX.md`
Usar template de `.planning/templates/phase-plan.md`:
- Objetivo claro
- Lista de entregables
- Criterio de completitud
- Pasos de implementación (con subtareas)
- Riesgos y mitigaciones
- Métricas de éxito

### 4. Actualizar ROADMAP.md
Agregar fase nueva a la lista con estado "🔄 EN PROGRESO"

### 5. Actualizar STATE.md
- Sección "🔄 En Progreso" → nueva fase
- Sección "➡️ Próximos Pasos" → primeros pasos del plan

## Verificación
- [ ] Plan creado en `.planning/plans/phase-XX.md`
- [ ] ROADMAP.md actualizado
- [ ] STATE.md actualizado
- [ ] Plan tiene criterios de éxito claros

## Salida Esperada
Plan estructurado de 1-2 páginas con pasos accionables y checklist.

