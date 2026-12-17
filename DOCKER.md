# Docker — VINDA (producción)

## Archivos

| Archivo | Rol |
|--------|-----|
| `docker-compose.yml` | Backend (Spring Boot) + MySQL 8 + frontend (nginx) + Caddy (TLS + reverse proxy). **Orden de arranque:** `db` healthy → `backend` healthy → `frontend` healthy → `caddy` (espera frontend + backend healthy). Healthchecks en los cuatro servicios. |
| `backend/Dockerfile` | Multi-stage: Maven `package` + JRE 17 Alpine |
| `frontend/Dockerfile` | Multi-stage: `npm ci` + build Vite + nginx |
| `Caddyfile` | Dominios `vinda.app` / `staging.vinda.app` → proxy a servicios |

## Variables de entorno (obligatorias para `docker compose up`)

Definir en `.env` en la raíz del repo (no commitear secretos):

- `DB_PASSWORD` — usuario app MySQL (`vinda`)
- `DB_ROOT_PASSWORD` — root MySQL
- `JWT_SECRET` — secreto firmado JWT (longitud adecuada en prod)

Opcionales:

- `DB_USERNAME` (default `vinda`)
- `CORS_ALLOWED_ORIGINS`, `WS_ALLOWED_ORIGINS`
- `MAIL_*` si se usa email real

## Stack local (sin Caddy, sin TLS)

Para probar imágenes en la máquina sin depender de `vinda.app`:

1. Copiá `.env.example` → `.env` y reemplazá los `CHANGE_ME`.
2. Orígenes CORS/WS para el navegador: en `.env` podés usar  
   `CORS_ALLOWED_ORIGINS=http://localhost:8081` y `WS_ALLOWED_ORIGINS=http://localhost:8081`.
3. Desde la raíz del repo:

```bash
docker compose -f docker-compose.local.yml up -d --build
```

4. Abrí **http://localhost:8081** (el frontend nginx proxea `/api` y `/ws` al backend).  
   MySQL queda en **localhost:3307** (puerto externo) para no chocar con un MySQL local en 3306.  
   El build del frontend local usa los mismos **build args** que prod: `VITE_API_BASE_URL` (default `/api`) y `VITE_WS_URL` (opcional).

## Comandos útiles

```bash
# Solo validar imagen backend (desde raíz)
docker build -t vinda-backend ./backend

# Levantar stack (requiere .env y Caddyfile alineado a tu dominio)
docker compose up -d --build
```

## Flyway (migraciones SQL)

- Dependencias y carpeta `backend/src/main/resources/db/migration/` están listas.
- Por defecto **`spring.flyway.enabled=false`** (dev/test) y **`FLYWAY_ENABLED=false`** en prod; el esquema sigue gestionado por **Hibernate `ddl-auto=update`**.
- Hay un script inicial **`V20260325120000__baseline_noop.sql`** (`SELECT 1`) para que, al activar Flyway, exista al menos una versión registrada antes de agregar DDL real.
- **Activar Flyway en prod (cuando el esquema esté cerrado para migraciones):**  
  `FLYWAY_ENABLED=true`, y pasar **`spring.jpa.hibernate.ddl-auto=validate`** (por variable de entorno o perfil dedicado).  
  En una **base ya poblada por Hibernate** sin historial Flyway, usá **`spring.flyway.baseline-on-migrate=true`** la primera vez o ejecutá `flyway baseline` contra esa BD antes de migraciones nuevas.
- Generar **baseline real** desde tu MySQL: `mysqldump -u ... --no-data vinda_db > schema.sql` y partir de ahí versiones `V2__...` (revisión manual multi-tenant recomendada).

## Checklist: primer deploy en VPS (Semana 3 — A2/A4/A10)

Orden sugerido; ajustá según tu proveedor (ej. Vultr + Cloudflare).

1. **Servidor:** Ubuntu LTS, Docker Engine + plugin Compose instalados; firewall: abrir **80**, **443** (SSH aparte).
2. **Repo en el servidor:** `git clone` del repo (o artefactos + compose); **nunca** commitear `.env`.
3. **`.env` en la raíz del repo** (mismas claves que en local extendido):
   - `DB_PASSWORD`, `DB_ROOT_PASSWORD`, `JWT_SECRET` (obligatorios).
   - `CORS_ALLOWED_ORIGINS`, `WS_ALLOWED_ORIGINS` = `https://vinda.app` (y `https://www.vinda.app` si aplica), separados por coma si hay varios.
   - **SMTP real:** `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` (reset de contraseña y mails operativos).
4. **Build frontend producción:** el código usa **`VITE_API_BASE_URL`** y **`VITE_WS_URL`** (ver `frontend/src/utils/api.js` y `notificationWebSocket.js`). Con el **nginx** del contenedor frontend, mismo origen suele ser **`VITE_API_BASE_URL=/api`** y **`VITE_WS_URL`** con la URL pública del SockJS (ej. `https://vinda.app/ws` o `wss://vinda.app/ws`). Pasá **`--build-arg`** al `docker build` del servicio `frontend` si los defaults del `Dockerfile` no alcanzan.
5. **`Caddyfile`:** dominios y correo ACME alineados a tu DNS; certificados en volumen `caddy-data`.
6. **DNS:** registros A/AAAA al VPS; en Cloudflare, modo proxy naranja + SSL **Full (strict)** cuando Caddy sirva HTTPS válido.
7. **Levantar:** `docker compose up -d --build` desde la raíz; esperar health de MySQL y backend.
8. **Verificar:** `https://vinda.app` carga SPA; registro/login; `/api` vía mismo origen o CORS según diseño actual.
9. **Flyway (cuando cierres esquema):** ver sección Flyway arriba — activar con cuidado en BD ya poblada (`baseline-on-migrate` la primera vez).

## Backups MySQL (A7)

Scripts en el repo (ejecutables en Linux; en Windows usar Git Bash o solo desplegar en VPS):

| Archivo | Uso |
|---------|-----|
| `scripts/backup-mysql.sh` | Dentro del contenedor **db**: `mysqldump` + gzip, nombre `vinda_backup_YYYY-MM-DD_HHMMSS.sql.gz`, retención 14 días en `BACKUP_DIR` (default `/backups`). |
| `scripts/backup-weekly-external.sh` | En el **host** del VPS: copia el `.sql.gz` más reciente desde `./backups` hacia `EXTERNAL_BACKUP_DIR` (opcional). |

`docker-compose.yml` y `docker-compose.local.yml` montan `./scripts` en **`/opt/vinda-scripts`** (solo lectura) y `./backups` en **`/backups`**.

### Variables (`backup-mysql.sh`)

| Variable | Default | Notas |
|----------|---------|--------|
| `BACKUP_DIR` | `/backups` | Coincide con el volumen del compose. |
| `DB_HOST` | `127.0.0.1` | Dentro del contenedor MySQL. |
| `DB_PORT` | `3306` | |
| `DB_USER` | `MYSQL_USER` o `vinda` | |
| `DB_NAME` | `MYSQL_DATABASE` o `vinda_db` | |
| `DB_PASSWORD` | `MYSQL_PASSWORD` | El contenedor ya recibe la contraseña del usuario app vía compose; no hace falta `docker exec -e` salvo override. |

### Cron en el VPS (ejemplos)

Ajustá rutas de log y contenedor (`vinda-db` en prod, `vinda-db-local` en local).

```cron
# Diario 3:00 — backup dentro del contenedor MySQL
0 3 * * * docker exec vinda-db bash /opt/vinda-scripts/backup-mysql.sh >> /var/log/vinda-backup.log 2>&1

# Domingo 4:00 — copia del último backup a disco externo/NAS (en el host; BACKUP_DIR = carpeta del repo)
0 4 * * 0 BACKUP_DIR=/ruta/al/repo/VINDA/backups EXTERNAL_BACKUP_DIR=/mnt/nas/vinda-backups /ruta/al/repo/VINDA/scripts/backup-weekly-external.sh >> /var/log/vinda-backup.log 2>&1
```

**No ejecutar** los scripts desde el agente CI; el fundador configura cron y permisos en el servidor.

## Deploy automático (GitHub Actions)

Workflow: **`.github/workflows/deploy.yml`**

- **Cuándo corre:** solo en **push** a la rama **`main`** (no en PRs). Usa `concurrency` para no encolar varios deploys seguidos.
- **Qué hace:** conecta por **SSH** al VPS, en `VPS_REMOTE_PATH` hace `git fetch` + `git reset --hard origin/main` usando el **`GITHUB_TOKEN`** del workflow (HTTPS `x-access-token`), y luego **`docker compose up -d --build`** (reconstruye backend/frontend en el servidor; no hace falta registry de imágenes).
- **Requisito en el servidor:** repo git clonado en `VPS_REMOTE_PATH` con rama `main`, `.env` de producción presente, Docker instalado. El `origin` puede apuntar a `https://github.com/OWNER/REPO.git`; el workflow sobrescribe la URL del remoto en cada deploy para autenticar con el token (no hace falta deploy key en el VPS ni PAT extra en secrets).
- **Timeout:** el paso SSH usa `command_timeout: 45m` porque el primer `--build` puede tardar bastante.
- **Estado verificado (2026-03-28):** El workflow usa **`actions/checkout@v5`** (Node 24). El fundador confirmó ejecuciones **en verde** en GitHub Actions; el job SSH completa `git reset --hard origin/main` y `docker compose up -d --build` en `VPS_REMOTE_PATH`.

### Secrets (GitHub → repo → **Settings** → **Secrets and variables** → **Actions**)

| Secret | Obligatorio | Descripción |
|--------|-------------|-------------|
| `VPS_HOST` | Sí | IP o hostname del VPS. |
| `VPS_USER` | Sí | Usuario SSH (ej. `ubuntu`, `deploy`). |
| `VPS_SSH_KEY` | Sí | Clave **privada** PEM (contenido completo, multilínea). |
| `VPS_PORT` | Solo si ≠ 22 | Agregá la clave `port` en `deploy.yml` y este secret si el SSH del VPS no es el puerto por defecto. |
| `VPS_REMOTE_PATH` | Sí | Ruta absoluta en el VPS donde está el repo o al menos `docker-compose.yml` (ej. `/home/ubuntu/Vinda`). |

**Flujo recomendado:** abrir PR → pasan **Backend CI** / **Frontend CI** (y validación PR) → merge a `main` → se dispara **Deploy to VPS**. Los workflows de CI ya incluyen **`main`** en `push.branches`; un push que solo toque docs puede no ejecutar backend/frontend por **paths** — es intencional; para cambios de app, conviene que el merge incluya rutas que disparen CI.

## Flyway (migraciones de esquema DB)

La dependencia ya está en el `pom.xml` y hay migraciones en `backend/src/main/resources/db/migration/`.

**Estado actual:** deshabilitado por defecto (`spring.flyway.enabled=false`). Hibernate `ddl-auto=update` gestiona el schema.

### Activación para producción

1. **Primer deploy** — con `FLYWAY_ENABLED=false` (default), Hibernate crea todas las tablas.
2. **Después del primer deploy**, agregar en `.env` del VPS:
   ```env
   FLYWAY_ENABLED=true
   HIBERNATE_DDL_AUTO=validate
   ```
3. Flyway se activa con `baseline-on-migrate=true` + `baseline-version=20260325120000` (el baseline noop). Marca la DB existente como "ya versionada" y solo aplica migraciones posteriores.
4. **A partir de ahí**, cualquier cambio de schema va en un nuevo archivo `V{timestamp}__{descripcion}.sql` en `db/migration/`.

### Cómo crear una migración

```bash
# Formato: V{YYYYMMDDHHMMSS}__{descripcion_en_snake_case}.sql
# Ejemplo:
echo "ALTER TABLE user_accounts ADD COLUMN phone VARCHAR(20);" > backend/src/main/resources/db/migration/V20260401120000__add_phone_to_user_accounts.sql
```

### Migraciones actuales

| Versión | Archivo | Descripción |
|---------|---------|-------------|
| V20260325120000 | `baseline_noop.sql` | Baseline (marker, no modifica nada) |
| V20260325180000 | `create_password_reset_tokens.sql` | Tabla para "Olvidé mi contraseña" |

## Notas

- **SMTP:** En `prod`, si `MAIL_USERNAME` / `MAIL_PASSWORD` están vacíos, la app arranca igual (solo email deshabilitado; ver `ConfigurationValidator`). En producción real conviene configurar SMTP.
- Perfil Spring `prod` en contenedor; `CACHE_TYPE=simple` y `REDIS_HEALTH_ENABLED=false` en compose evitan Redis obligatorio en el stack Docker actual.
- Healthchecks: backend `/actuator/health` (exponer solo internamente; Caddy bloquea `/actuator/*` en ejemplo).
