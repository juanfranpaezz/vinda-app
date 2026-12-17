# 🔄 Comando: Retro

## Propósito
Hacer una retrospectiva de una fase completada para mejorar el proceso.

## Cuándo Usar
- Después de completar una fase grande
- Cuando algo salió mal y querés aprender
- Al final de un sprint/milestone
- Cuando el usuario pide "hagamos retro"

## Ejecución

### 1. Revisar la fase

#### Leer plan original:
`.planning/plans/phase-XX.md`
- ¿Se cumplió el objetivo?
- ¿Los pasos fueron los correctos?
- ¿Los criterios de éxito eran buenos?

#### Leer STATE.md y summary:
- ¿Qué decisiones técnicas se tomaron?
- ¿Hubo bloqueadores?
- ¿Cuánto tiempo tomó vs. estimado?

### 2. Clasificar aprendizajes

#### 🎯 Qué funcionó bien:
- Patrones de código efectivos
- Herramientas/comandos útiles
- Decisiones técnicas acertadas
- Procesos que aceleraron el trabajo

#### 🚧 Qué salió mal:
- Bloqueadores no anticipados
- Decisiones técnicas que hubo que revertir
- Tests que fallaron inesperadamente
- Tiempo subestimado

#### 💡 Qué aprendimos:
- Conocimiento nuevo del dominio
- Patrones a evitar en el futuro
- Mejoras para el proceso GSD
- Refactorings necesarios

### 3. Acciones de mejora

Para cada problema identificado, proponer acción concreta:
```markdown
**Problema**: Tests desactualizados causaron confusión
**Acción**: Agregar paso "actualizar tests" en template de fase
**Responsable**: Incluir en próxima fase
```

### 4. Generar documento de retro

Crear `.planning/retros/phase-XX-retro.md`:
```markdown
# 🔄 Retrospectiva: Fase X - [Nombre]

**Fecha**: YYYY-MM-DD
**Fase**: [Número y nombre]
**Duración**: [Tiempo estimado vs real]

## 🎯 Qué Funcionó Bien
- [Item 1]
- [Item 2]

## 🚧 Qué Salió Mal
- [Item 1 con contexto]
- [Item 2 con contexto]

## 💡 Aprendizajes
- [Insight 1]
- [Insight 2]

## 🔧 Acciones de Mejora
1. [Acción concreta 1]
2. [Acción concreta 2]

## 📊 Métricas
- Archivos creados: X
- Archivos modificados: Y
- Tests agregados: Z
- Bugs encontrados: W
```

### 5. Actualizar reglas/templates si aplica

Si hay mejora de proceso:
- Actualizar `.cursor/rules/gsd.mdc`
- Actualizar templates en `.planning/templates/`
- Documentar en STATE.md

### 6. Compartir con usuario

Resumen de 5-10 líneas con:
- Principales aprendizajes
- Acciones concretas
- Mejoras aplicadas al proceso

## Verificación
- [ ] Retro document creado en `.planning/retros/`
- [ ] Clasificados: positivos, negativos, aprendizajes
- [ ] Al menos 2 acciones de mejora concretas
- [ ] Actualizadas reglas/templates si aplica

## Salida Esperada
Documento de retro que sirva para:
- No repetir errores
- Replicar lo que funcionó bien
- Mejorar continuamente el proceso GSD

