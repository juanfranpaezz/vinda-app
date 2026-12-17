# 🚀 Comando: Nuevo Proyecto GSD

## Propósito
Inicializar estructura GSD completa en un proyecto desde cero.

## Cuándo Usar
- Al empezar un proyecto nuevo sin documentación
- Cuando querés adoptar GSD en un proyecto existente sin estructura

## Ejecución

### 1. Crear estructura `.planning/`
```
.planning/
├── PROJECT.md
├── REQUIREMENTS.md
├── ROADMAP.md
├── STATE.md
├── plans/
├── summaries/
└── templates/
```

### 2. Poblar documentos base
- PROJECT.md: qué es el proyecto, stack, módulos
- REQUIREMENTS.md: requisitos técnicos/funcionales
- ROADMAP.md: fases con criterios Done
- STATE.md: estado inicial

### 3. Crear regla GSD
- `.cursor/rules/gsd.mdc` con algoritmo de trabajo

### 4. Crear comandos básicos
- `.cursor/commands/` con al menos 4 comandos esenciales

### 5. Documentar
- `README_GSD_CURSOR.md` con guía rápida

## Verificación
- [ ] Estructura `.planning/` completa
- [ ] 4 documentos base poblados
- [ ] Regla `gsd.mdc` creada
- [ ] Al menos 4 comandos creados
- [ ] README_GSD_CURSOR.md existe

## Salida Esperada
Usuario tiene kit GSD completo y puede empezar a dar prompts normales.

