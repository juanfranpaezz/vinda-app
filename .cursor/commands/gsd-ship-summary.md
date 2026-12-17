# 📦 Comando: Ship Summary

## Propósito
Generar un resumen ejecutivo de lo entregado en una sesión o fase, listo para compartir.

## Cuándo Usar
- Al completar una fase grande
- Fin de sesión de trabajo larga
- Antes de handoff a otro developer
- Cuando el usuario pide "resumí lo que hicimos"

## Ejecución

### 1. Recopilar información

#### De STATE.md:
- Última sección "✅ Último Hecho"
- Decisiones técnicas tomadas

#### De plan de fase (si existe):
- Objetivo original
- Checklist de entregables

#### De git (si corresponde):
```bash
git status
git diff --stat
```

### 2. Estructurar summary

Usar template `.planning/templates/summary.md`:
- Fecha y fase
- Objetivo de la sesión
- Logros específicos (con archivos)
- Decisiones técnicas tomadas
- Bloqueadores/pendientes
- Próximos pasos sugeridos
- Cómo verificar

### 3. Crear archivo summary

Guardar en `.planning/summaries/YYYY-MM-DD-[nombre-corto].md`

Ejemplo: `.planning/summaries/2026-01-25-gsd-kit-setup.md`

### 4. Generar versión corta para chat

Crear resumen de 10-15 líneas para mostrar al usuario:
```markdown
## 📦 Resumen de Entrega - [Fase X]

### ✅ Completado:
- [Item 1]
- [Item 2]
- [Item 3]

### 📁 Archivos clave:
- `archivo1` - [qué hace]
- `archivo2` - [qué hace]

### 🧪 Verificar con:
```bash
[comandos]
```

### ➡️ Siguiente:
[Acción sugerida]

**Detalles completos**: `.planning/summaries/YYYY-MM-DD-nombre.md`
```

### 5. Actualizar STATE.md

Marcar fase como completada y referenciar el summary.

## Verificación
- [ ] Summary generado en `.planning/summaries/`
- [ ] Summary tiene todas las secciones del template
- [ ] Versión corta mostrada al usuario
- [ ] STATE.md actualizado con referencia al summary

## Salida Esperada
- Archivo summary detallado guardado
- Resumen ejecutivo mostrado al usuario
- Usuario sabe:
  - Qué se entregó
  - Dónde encontrar los archivos
  - Cómo verificar
  - Qué hacer después

