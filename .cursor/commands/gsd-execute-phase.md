# ⚡ Comando: Ejecutar Fase

## Propósito
Ejecutar un plan de fase completo con autonomía, verificando cada paso.

## Cuándo Usar
- Después de crear plan con `gsd-plan-phase`
- Cuando el usuario dice "ejecutá la fase X"
- Para retomar una fase pausada

## Ejecución

### 1. Leer plan de fase
Abrir `.planning/plans/phase-XX.md` y cargar:
- Objetivo
- Entregables
- Pasos de implementación
- Criterio de completitud

### 2. Por cada paso del plan:

#### 2.1. Pre-check
- Verificar que dependencias previas estén OK
- Identificar archivos a modificar/crear

#### 2.2. Ejecutar
- Crear/editar archivos necesarios
- Aplicar cambios según paso

#### 2.3. Verificar
- Si hay tests: correrlos
- Si hay build: verificar que compila
- Si hay lint: verificar que pasa

#### 2.4. Marcar completado
- Actualizar checklist en plan de fase
- Si falla: documentar en STATE.md y continuar o detener según gravedad

### 3. Después de todos los pasos:

#### 3.1. Verificación final
- Ejecutar suite completa de tests (si existe)
- Build completo (backend + frontend)
- Verificar que criterios de "Done" se cumplen

#### 3.2. Actualizar documentación
- Marcar fase como ✅ COMPLETADA en ROADMAP.md
- Actualizar STATE.md:
  - "✅ Último Hecho" → resumen de fase
  - "➡️ Próximos Pasos" → siguiente fase o mejoras
- Generar summary en `.planning/summaries/YYYY-MM-DD.md`

### 4. Entregar al usuario:
- Lista de archivos creados/modificados
- Comandos para verificar
- Siguiente fase sugerida

## Manejo de Errores
Si un paso falla:
1. Intentar auto-corregir (hasta 3 veces)
2. Si persiste: documentar en STATE.md como "🚧 Bloqueador"
3. Preguntar al usuario solo si es crítico y no hay alternativa

## Verificación
- [ ] Todos los pasos del plan ejecutados
- [ ] Tests pasan (si existen)
- [ ] Build exitoso
- [ ] Plan de fase marcado como completado
- [ ] ROADMAP.md actualizado
- [ ] STATE.md actualizado
- [ ] Summary generado (opcional)

## Salida Esperada
Fase completa ejecutada con:
- Código funcional
- Verificaciones pasadas
- Documentación actualizada
- Usuario sabe qué hacer después

