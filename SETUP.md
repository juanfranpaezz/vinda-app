# Guía de Configuración y Ejecución — VINDA

**Última actualización:** Febrero 2026

---

## Requisitos

| Software | Versión mínima |
|----------|----------------|
| Java (JDK) | 17 |
| Maven | 3.8+ |
| Node.js | 18+ |
| MySQL | 8.0+ |

Redis es **opcional** en desarrollo (se usa cache in-memory por defecto).

### Instalación rápida en Windows

```powershell
winget install EclipseAdoptium.Temurin.17.JDK
winget install -e --id Apache.Maven
winget install -e --id OpenJS.NodeJS.LTS

# Verificar
java -version   # debe mostrar "17.x.x"
mvn -v          # debe mostrar "3.x.x"
node -v         # debe mostrar "v18.x.x" o superior
```

### Configurar JAVA_HOME (si es necesario)

```powershell
$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.x.x-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

---

## Base de datos (MySQL)

```sql
CREATE DATABASE vinda_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

El schema lo genera Hibernate automáticamente al iniciar el backend (`ddl-auto=update`). **No hay scripts SQL de migración.**

Si necesitás resetear el schema desde cero (por cambios incompatibles en entities):

```sql
DROP DATABASE vinda_db;
CREATE DATABASE vinda_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

Luego reiniciar el backend — Hibernate recrea todas las tablas.

---

## Backend

### Variables de entorno

El `application.properties` tiene defaults para desarrollo. Solo es **obligatorio** configurar la password de MySQL si no es `root1234`:

```powershell
# PowerShell (sesión actual)
$env:SPRING_DATASOURCE_PASSWORD = "tu_password_mysql"

# Opcional — solo si querés cambiar la URL completa
$env:SPRING_DATASOURCE_URL = "jdbc:mysql://localhost:3306/vinda_db?createDatabaseIfNotExist=true&useSSL=false&serverTimezone=America/Argentina/Buenos_Aires&allowPublicKeyRetrieval=true"

# Para producción — CRÍTICO: JWT secret mínimo 32 caracteres
$env:JWT_SECRET = (openssl rand -base64 32)

# Para habilitar email (recordatorios)
$env:MAIL_HOST = "smtp.gmail.com"
$env:MAIL_USERNAME = "tu_email@gmail.com"
$env:MAIL_PASSWORD = "tu_app_password"
```

### Compilar y ejecutar

```powershell
cd backend

# Opción 1: Compilar y ejecutar (omitir tests para ir más rápido)
mvn clean install -DskipTests
mvn spring-boot:run

# Opción 2: Solo ejecutar (si ya compiló)
mvn spring-boot:run
```

**URLs:**
- API: `http://localhost:8080/api`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Health: `http://localhost:8080/actuator/health`

---

## Frontend

### Variables de entorno

Copiar el archivo de ejemplo:

```powershell
cd frontend
Copy-Item .env.example .env
```

Contenido de `.env` (valores por defecto para desarrollo local):

```env
VITE_API_BASE_URL=http://localhost:8080/api
VITE_WS_URL=ws://localhost:8080/ws
```

Solo hay que cambiarlos si el backend no corre en `localhost:8080`.

### Instalar y ejecutar

```powershell
cd frontend
npm install
npm run dev
```

Frontend disponible en `http://localhost:3000`.

### Build de producción

```powershell
npm run build
# Output en frontend/dist/
```

---

## Puertos por defecto

| Servicio | Puerto |
|----------|--------|
| Backend | 8080 |
| Frontend (dev) | 3000 |
| MySQL | 3306 |
| Swagger UI | 8080/swagger-ui.html |
| Actuator | 8080/actuator/health |

---

## Testing

### Backend

```powershell
cd backend
mvn test
```

Los tests de integración requieren MySQL corriendo. Para tests unitarios rápidos:

```powershell
mvn test -Dtest="*Unit*,*Service*"
```

### Frontend

Tests en progreso. Para ejecutar los disponibles:

```powershell
cd frontend
npm test
```

---

## Troubleshooting frecuente

### "ApplicationContext failure" al iniciar backend

Causa: variable de entorno no configurada.

```powershell
$env:SPRING_DATASOURCE_PASSWORD = "tu_password"
mvn spring-boot:run
```

### "Port 8080 already in use"

```powershell
# Ver qué proceso usa el puerto
netstat -ano | findstr :8080

# Matar el proceso (usar PID del resultado anterior)
taskkill /PID <PID> /F
```

### "Access Denied" en MySQL

```sql
-- Verificar usuario y permisos
SHOW GRANTS FOR 'root'@'localhost';

-- Otorgar permisos si es necesario
GRANT ALL PRIVILEGES ON vinda_db.* TO 'root'@'localhost';
FLUSH PRIVILEGES;
```

### Frontend no conecta al backend

Verificar que `VITE_API_BASE_URL` en `frontend/.env` apunta al puerto correcto del backend (8080 por defecto).

---

## Configuración de producción

Para producción, cambiar en `application.properties` o usar variables de entorno:

```properties
# Cambiar a validate para no auto-modificar schema
spring.jpa.hibernate.ddl-auto=validate

# JWT secret seguro (mínimo 32 chars)
jwt.secret=${JWT_SECRET}

# Redis para caché distribuido (con múltiples instancias)
spring.cache.type=redis
spring.redis.host=${REDIS_HOST:localhost}
spring.redis.port=${REDIS_PORT:6379}

# Logging menos verboso
logging.level.com.vinda=INFO
logging.level.org.springframework.web=WARN
```

---

## Referencia de documentación

| Archivo | Descripción |
|---------|-------------|
| [README.md](README.md) | Overview del proyecto y funcionalidades |
| [CHANGELOG.md](CHANGELOG.md) | Historial de cambios y correcciones |
| [ROADMAP_IMPLEMENTACION_VINDA_V1.0.md](ROADMAP_IMPLEMENTACION_VINDA_V1.0.md) | Especificación técnica completa |
