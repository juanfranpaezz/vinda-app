# Runbook — Disaster Recovery: Recreate Admin Account in Production

**Created:** 2026-05-09 (post Ola 1 security quick-wins, commit `dd57c566`)
**Audience:** CEO + DevOps en escenarios DR cuando la DB de producción se pierde o reinicia.

---

## Why this runbook exists

Hasta el commit `dd57c566` (Ola 1 security 2026-05-09), `AdminSeeder.java` corría en todos los profiles incluyendo prod, con dos comportamientos:

1. Si `vindaappteam@gmail.com` no existía → la creaba con `ADMIN_SEED_PASSWORD` (env var) o un fallback `"REDACTED_DEV_ADMIN_PASSWORD"` si la env var faltaba.
2. Si existía → auto-promoción a ADMIN + sync de password.

Esa lógica era el **self-healing path** post-DR: si por error la DB de prod se borraba, el próximo arranque del backend recreaba el admin solo.

**El fix W1-H-02 (audit 2026-05-08)** anotó `AdminSeeder` con `@Profile("!prod")`. La razón es defensa-en-profundidad: si por error de config el deploy de prod arranca con profile distinto a `prod` y `ADMIN_SEED_PASSWORD` no está seteado, el seeder ya no genera una cuenta con password conocida (`REDACTED_DEV_ADMIN_PASSWORD`).

**Trade-off:** en prod ya no existe self-healing automático del admin. Si la DB se pierde, **el procedimiento manual abajo es la única forma de recrear la cuenta**.

Este runbook reemplaza el self-healing automático por un procedimiento explícito y auditable.

---

## When to apply

Aplicar este runbook **solo** si:

- La DB de producción fue dropeada/reseteada (incidente DR, migración mayor, primer deploy a un nuevo VPS).
- `vindaappteam@gmail.com` no existe en la tabla `user_accounts` post-recovery.
- O la cuenta existe pero el password se perdió y necesitás resetearlo sin login funcional.

**No aplicar** si:

- El admin existe y solo olvidaste la password → usá `/auth/forgot-password` (flujo standard).
- Estás en local/dev → `AdminSeeder` corre automáticamente con fallback `"REDACTED_DEV_ADMIN_PASSWORD"` para `test@gmail.com`/equivalente o leyendo `ADMIN_SEED_PASSWORD`.

---

## Pre-requisitos

- SSH al VPS prod con user `deploy@216.238.120.91` (o lo que esté en `~/.ssh/config`).
- Acceso al container `vinda-db` via `docker exec`.
- Una password elegida para el admin (mínimo 12 caracteres, mezcla mayúsculas/minúsculas/dígitos/símbolos). Anotala en un lugar seguro — no la vas a poder recuperar de la DB.
- Una herramienta para generar bcrypt hash: Python con `bcrypt` library, o Node.js con `bcryptjs`, o el container `vinda-backend` mismo.

---

## Procedimiento

### 1. Generar bcrypt hash de la password

Tres opciones, elegí la más cómoda. **No uses tools online** — exponen la password por la red.

#### Opción A — Python (en tu máquina local)

```bash
pip install bcrypt
python3 -c "import bcrypt; print(bcrypt.hashpw(b'TU_PASSWORD_NUEVA_AQUI', bcrypt.gensalt(rounds=10)).decode())"
```

Output ejemplo: `$2b$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy`

#### Opción B — Node.js (si tenés Node instalado)

```bash
npx -y bcryptjs hash 'TU_PASSWORD_NUEVA_AQUI' 10
```

#### Opción C — Container `vinda-backend` (si está UP)

Si el backend prod está corriendo (DR parcial, solo perdiste la cuenta admin pero el resto de la DB existe), podés generar el hash adentro del container:

```bash
ssh deploy@216.238.120.91 "docker exec vinda-backend java -cp /app/BOOT-INF/classes:/app/BOOT-INF/lib/* -e 'BCryptPasswordEncoder().encode(\"TU_PASSWORD\")' "
```

(Si ese flag `-e` no existe en la JVM, usá Opción A o B).

**Verificá** que el hash empieza con `$2a$10$`, `$2b$10$` o `$2y$10$` — si no, es un hash inválido para Spring Security.

### 2. Backup de la DB antes de tocar nada

```bash
ssh deploy@216.238.120.91 'docker exec vinda-db mysqldump -u root -p"$MYSQL_ROOT_PASSWORD" vinda_prod > ~/backups/vinda_prod_pre_admin_recovery_$(date +%Y%m%d_%H%M%S).sql'
```

(Ajustar nombre de DB y user según `.env` actual del VPS).

### 3. Insertar admin en `user_accounts`

Conectate a MySQL en el container DB:

```bash
ssh deploy@216.238.120.91
docker exec -it vinda-db mysql -u root -p"$MYSQL_ROOT_PASSWORD" vinda_prod
```

Ejecutá el INSERT (reemplazando `<HASH_BCRYPT>` por el output del paso 1):

```sql
INSERT INTO user_accounts (
    email,
    password_hash,
    full_name,
    role,
    is_active,
    email_verified,
    email_verified_at,
    created_at,
    updated_at
) VALUES (
    'vindaappteam@gmail.com',
    '<HASH_BCRYPT>',
    'Admin VINDA',
    'ADMIN',
    TRUE,
    TRUE,
    NOW(),
    NOW(),
    NOW()
);
```

**Schema reference** (replicado de `AdminSeeder.java:98-106`):

| Campo | Valor |
|---|---|
| `email` | `vindaappteam@gmail.com` (literal — NO cambiar; `SEC-FIX-2026-04-18` post brute-force) |
| `password_hash` | bcrypt hash del paso 1 |
| `full_name` | `Admin VINDA` |
| `role` | `ADMIN` (enum `AccountRole`) |
| `is_active` | `TRUE` |
| `email_verified` | `TRUE` |
| `email_verified_at` | `NOW()` |
| `created_at`/`updated_at` | `NOW()` |

### 4. Verificar el insert

```sql
SELECT id, email, role, is_active, email_verified, email_verified_at FROM user_accounts WHERE email = 'vindaappteam@gmail.com';
```

Debe retornar 1 row con `role=ADMIN`, `is_active=1`, `email_verified=1`.

### 5. Probar login post-recovery

```bash
curl -X POST https://vinda.app/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"vindaappteam@gmail.com","password":"TU_PASSWORD_NUEVA_AQUI"}'
```

Esperado: HTTP 200 con `accessToken` + `refreshToken` en el body.

Si retorna 401 → el hash bcrypt está mal generado o no matchea. Re-generá hash y `UPDATE user_accounts SET password_hash = '<NUEVO_HASH>' WHERE email = 'vindaappteam@gmail.com';`.

### 6. Login en `/admin` (web)

Navegá a `https://vinda.app/login` con la password nueva. Verificá que el dashboard admin carga.

### 7. Limpiar

- Eliminá la password en plaintext de cualquier nota temporal (history del shell incluido). En Linux: `history -c && history -w`.
- El backup de la DB queda en `~/backups/` por si necesitás rollback.

---

## Rollback si algo sale mal

```bash
ssh deploy@216.238.120.91
docker exec -i vinda-db mysql -u root -p"$MYSQL_ROOT_PASSWORD" vinda_prod < ~/backups/vinda_prod_pre_admin_recovery_<TIMESTAMP>.sql
```

(Esto revierte la DB completa al momento del backup — usá con criterio.)

---

## Cross-references

- `backend/src/main/java/com/vinda/vinda/config/AdminSeeder.java` — fuente original del seeder, ahora `@Profile("!prod")`.
- `backend/src/main/java/com/vinda/vinda/model/enums/AccountRole.java` — enum `ADMIN/OWNER/USER/...`.
- `.planning/AUDIT_LAURA_BATCH_2026-05-08/W1_SECURITY.md` — finding W1-H-02 que motivó el `@Profile("!prod")`.
- Commit `dd57c566` — Ola 1 fix aplicado.
- `SEC-FIX-2026-04-18` (en comentarios del seeder) — incidente brute-force que cambió el email predecible `admin@vinda.com` → `vindaappteam@gmail.com`.

---

## Mejora futura (post-V1.0)

Considerar:

- **Bootstrap endpoint protegido por token de un solo uso**: en vez de SQL manual, exponer `/api/admin/bootstrap` que solo es accesible con un secret rotativo guardado en password manager.
- **Backup automático de la cuenta admin en el VPS**: rotated nightly junto con backup completo de DB.
- **Documentar este procedimiento en el README operacional** del VPS para que esté visible al onboardear DevOps nuevo.

---

*Last updated: 2026-05-09 (creado tras CEO directive sesión 2026-05-08 noche).*
