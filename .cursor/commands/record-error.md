# @record-error - Registrar Error Recurrente

Documenta un error recurrente nuevo en `.planning/errors.md`.

## Uso
```
@record-error [descripción breve del error]
```

## Template
Agrega a `.planning/errors.md`:

```markdown
## N. [Nombre del Error]
**Síntoma**: [Qué se observa cuando ocurre]
**Causa**: [Por qué ocurre]
**Prevención**: [Cómo evitarlo]

**Ejemplo incorrecto**:
[código/comando que causa el error]

**Ejemplo correcto**:
[código/comando que lo evita]
```

## Ejemplo Real
```
@record-error NullPointerException en isActive de Service
```

Resultado en `.planning/errors.md`:
```markdown
## 6. NullPointerException en isActive
**Síntoma**: NPE al filtrar servicios activos/inactivos
**Causa**: Backend retorna null en lugar de false para isActive
**Prevención**: Normalizar isActive en frontend con Boolean()

**Ejemplo incorrecto**:
if (service.isActive) { ... }

**Ejemplo correcto**:
if (Boolean(service.isActive)) { ... }
```

