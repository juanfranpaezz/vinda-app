# @summarize - Resumen de Sesión

Genera resumen ejecutivo de la sesión de desarrollo.

## Uso
```
@summarize
```

## Output

### Formato
```markdown
# Resumen de Sesión - [Fecha]

## 🎯 Misión
[Descripción breve de la misión]

## ✅ Completado
- Cambio 1 (archivo/módulo)
- Cambio 2 (archivo/módulo)
- ...

## 📝 Archivos Modificados
- `path/to/file1.ext` - [razón]
- `path/to/file2.ext` - [razón]
- ...

## ✅ QA Ejecutado
- Tests automáticos: X/Y pasados
- Checklist manual: completado
- Edge cases verificados: [lista]

## ⚠️ Pendientes
- Pendiente 1
- Pendiente 2

## 🚨 Riesgos Identificados
- Riesgo 1
- Riesgo 2

## 🚀 Próximos Pasos
1. Paso 1
2. Paso 2
```

## Actualiza
- `.planning/changelog.md` (resumen breve)
- `.planning/commit_drafts.md` (mensaje de commit si aplica)

