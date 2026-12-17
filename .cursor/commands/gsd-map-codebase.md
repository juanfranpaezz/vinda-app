# 🗺️ Comando: Mapear Codebase

## Propósito
Hacer un mapeo rápido del repo para entender estructura sin leer todo el código.

## Cuándo Usar
- Primera vez que trabajás en un proyecto existente
- Después de mucho tiempo sin tocar el proyecto
- Cuando necesitás contexto general antes de una tarea grande

## Ejecución

### 1. Listar estructura raíz
```bash
ls -la
```
Identificar: backend/, frontend/, docs/, scripts/, config/

### 2. Detectar stack
Buscar:
- `pom.xml` → Maven/Java
- `package.json` → Node.js/npm
- `build.gradle` → Gradle
- `requirements.txt` → Python
- `go.mod` → Go

### 3. Leer archivos clave (primeras 50 líneas)
- README.md
- package.json / pom.xml (dependencias)
- Estructura de carpetas principales

### 4. Identificar módulos
Backend:
- Carpetas: entity/, model/, repository/, service/, controller/, dto/
- Contar archivos por módulo

Frontend:
- Carpetas: components/, pages/, services/, state/, hooks/
- Contar componentes principales

### 5. Detectar docs existentes
- Buscar `.md` files
- Listar en `docs/` si existe

### 6. Actualizar STATE.md
Agregar sección "📊 Estructura del Repo" con resumen.

## Verificación
- [ ] Stack identificado
- [ ] Módulos principales listados
- [ ] Docs existentes encontrados
- [ ] STATE.md actualizado con resumen

## Salida Esperada
Resumen ejecutivo de 10-15 líneas sobre:
- Qué es el proyecto
- Stack tecnológico
- Módulos principales
- Dónde está la documentación

