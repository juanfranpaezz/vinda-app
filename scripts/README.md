# VINDA — Scripts de Base de Datos y Deploy

Scripts en este directorio se ejecutan en el VPS (`deploy@216.238.120.91`).
El directorio se monta en el container MySQL como `/opt/vinda-scripts` (read-only).

---

## Scripts disponibles

| Script | Propósito |
|--------|-----------|
| `backup-db.sh` | Backup diario desde el host — push a GitHub + retención 30 días |
| `restore-mysql.sh` | Restaurar backup con confirmación y backup previo automático |
| `restore-db.sh` | Versión anterior de restore (conservada por compatibilidad) |
| `reset-db.sh` | Vaciar la BD (datos de testing, reset limpio) |
| `backup-mysql.sh` | Backup desde DENTRO del container MySQL |
| `backup-weekly-external.sh` | Copiar backup a directorio externo / NAS |
| `deploy.sh` | Deploy completo (pull + up + healthcheck) |

---

## backup-db.sh — Backup diario (principal)

Hace `mysqldump` vía `docker exec`, guarda en `/home/deploy/backups/`, pushea a GitHub.

```bash
# Ejecución manual
bash /home/deploy/scripts/backup-db.sh

# Verificar conectividad sin hacer dump (monitoring)
bash /home/deploy/scripts/backup-db.sh --test

# Ver backups locales
ls -lh /home/deploy/backups/vinda_*.sql.gz
```

**Cron (3am todos los días):**
```cron
0 3 * * * bash /home/deploy/scripts/backup-db.sh >> /var/log/vinda-backup.log 2>&1
```

**Exit codes:**
- `0` — OK (dump + push exitosos)
- `1` — Error crítico (container no corre, credenciales faltantes, dump falló)
- `2` — Dump OK pero push a GitHub falló (backup local disponible)

**Variables de entorno adicionales (opcionales):**
```bash
RETENTION_DAYS=30           # días a conservar localmente (default: 30)
GITHUB_BACKUP_DIR=/home/deploy/vinda-db-backups  # repo local de GitHub
GIT_SSH_KEY=~/.ssh/id_backup   # SSH key para push a GitHub
```

---

## Configurar push a GitHub (repo vinda-db-backups)

El script pushea automáticamente si `GITHUB_BACKUP_DIR` es un repo git inicializado.

### Setup inicial en el VPS

```bash
ssh deploy@216.238.120.91

# 1. Generar SSH key para el repo de backups (sin passphrase para cron)
ssh-keygen -t ed25519 -C "vinda-backup@vps" -f ~/.ssh/id_backup -N ""
cat ~/.ssh/id_backup.pub
# → Agregar esta clave en GitHub: repo vinda-db-backups > Settings > Deploy keys (con Write access)

# 2. Clonar el repo de backups
cd /home/deploy
git clone git@github.com:juanfranpaezz/vinda-db-backups.git
# Si ya existe el repo vacío, init manual:
#   mkdir -p /home/deploy/vinda-db-backups
#   cd /home/deploy/vinda-db-backups
#   git init
#   git remote add origin git@github.com:juanfranpaezz/vinda-db-backups.git

# 3. Configurar git en el VPS (necesario para commits de cron)
git config --global user.email "backup@vinda.app"
git config --global user.name "VINDA Backup Bot"

# 4. Test: verificar que todo funciona
bash /home/deploy/scripts/backup-db.sh --test
bash /home/deploy/scripts/backup-db.sh

# 5. Instalar el cron
crontab -e
# Agregar:
# 0 3 * * * bash /home/deploy/scripts/backup-db.sh >> /var/log/vinda-backup.log 2>&1

# 6. Crear el log file con permisos
sudo touch /var/log/vinda-backup.log
sudo chown deploy:deploy /var/log/vinda-backup.log
```

### Verificar que los backups llegan a GitHub

```bash
# Ver últimos commits del repo de backups
cd /home/deploy/vinda-db-backups && git log --oneline -5

# Ver log del cron
tail -50 /var/log/vinda-backup.log
```

---

## restore-mysql.sh — Restaurar un backup

**Hace backup del estado actual ANTES de restaurar** (por seguridad).
Detiene el backend durante la restauración para evitar escrituras concurrentes.
Verifica que el archivo sea un gzip válido antes de proceder.

```bash
# Ver backups disponibles
ls -lh /home/deploy/backups/vinda_*.sql.gz

# Restaurar (pide confirmación: escribir CONFIRMO)
bash /home/deploy/scripts/restore-mysql.sh /home/deploy/backups/vinda_2026-04-07_03-00.sql.gz

# Restaurar desde GitHub (bajar primero)
cd /home/deploy/vinda-db-backups && git pull
bash /home/deploy/scripts/restore-mysql.sh /home/deploy/vinda-db-backups/vinda_2026-04-07_03-00.sql.gz
```

**Flujo interno:**
1. Backup automático del estado actual → `vinda_pre-restore_FECHA.sql.gz`
2. Detener container `vinda-backend`
3. Drop + recrear `vinda_db`
4. Restaurar dump
5. Si falla: rollback automático al backup previo
6. Reiniciar `vinda-backend`

---

## reset-db.sh — Vaciar la base de datos

Borra TODAS las tablas. Útil para limpiar datos de testing.
**Hace backup automático** antes de borrar.
Luego reinicia el backend para que Hibernate recree el schema limpio.

```bash
# Via SSH (interactivo — pide CONFIRMO)
ssh -t deploy@216.238.120.91 "bash /home/deploy/scripts/reset-db.sh"
```

> Nota: el flag `-t` en SSH es necesario para la confirmación interactiva.

---

## Estrategia de versiones y deploy

### Flujo normal de deploy

```
1. [AUTO] backup-db.sh  →  guarda estado actual + pushea a GitHub
2. docker compose pull  →  baja la nueva imagen
3. docker compose up -d →  reinicia containers
4. Hibernate ddl-auto   →  aplica cambios de schema (alter table, add column, etc.)
```

El script `deploy.sh` en el VPS ya integra el backup pre-deploy.

### Flujo de rollback

Si el deploy sale mal:

```bash
ssh deploy@216.238.120.91

# 1. Revertir código
cd /home/deploy/Vinda_new
docker compose stop backend
# Bajar imagen anterior o usar tag específico

# 2. Restaurar BD al estado pre-deploy
bash /home/deploy/scripts/restore-mysql.sh /home/deploy/backups/vinda_pre-deploy_FECHA.sql.gz

# 3. Levantar todo
docker compose up -d
```

> IMPORTANTE: Si Hibernate ya corrió y modificó el schema, el rollback de BD es obligatorio
> o el backend viejo falla al conectarse.

---

## Estructura de archivos en el VPS

```
/home/deploy/
├── .env                         # Credenciales (nunca al repo)
├── deploy.sh                    # Script de deploy principal
├── Vinda_new/
│   ├── docker-compose.yml       # Stack de producción
│   └── .env                     # Variables del compose
├── scripts/
│   ├── backup-db.sh             # Backup diario (host → local + GitHub)
│   ├── restore-mysql.sh         # Restauración con seguridad
│   ├── reset-db.sh              # Reset limpio (testing)
│   ├── backup-mysql.sh          # Backup desde dentro del container
│   └── README.md                # Este archivo
├── backups/                     # Backups locales (últimos 30 días)
│   └── vinda_*.sql.gz
└── vinda-db-backups/            # Repo git → juanfranpaezz/vinda-db-backups
    └── vinda_*.sql.gz

/var/log/
└── vinda-backup.log             # Log del cron de backup
```

---

## Variables de entorno requeridas

Los scripts leen `COMPOSE_DIR/.env` (default: `/home/deploy/Vinda_new/.env`):

```env
DB_ROOT_PASSWORD=tu_root_password_aqui   # requerido para dump/restore
DB_PASSWORD=tu_app_password_aqui         # fallback si no hay root password
DB_USERNAME=vinda
```

Los scripts prefieren `DB_ROOT_PASSWORD` (privilegios completos para dump/restore).

---

## Monitoring

```bash
# Ver estado del último backup
tail -20 /var/log/vinda-backup.log

# Verificar conectividad (sin dump)
bash /home/deploy/scripts/backup-db.sh --test

# Cuántos backups locales hay y espacio usado
ls -lh /home/deploy/backups/vinda_*.sql.gz | wc -l
du -sh /home/deploy/backups/

# Verificar cron instalado
crontab -l | grep backup

# Ver últimos pushes a GitHub
cd /home/deploy/vinda-db-backups && git log --oneline -10
```
