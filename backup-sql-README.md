# vinda-sql-backup

Private repository for automated daily MySQL backups of the VINDA production database.

## What this repo contains

| Path | Description |
|------|-------------|
| `backups/vinda_YYYY-MM-DD_HH-MM-SS.sql.gz` | Compressed MySQL dumps, one per day |
| `README.md` | This file |

Backups are created automatically every day at 03:00 AM (VPS local time) by a cron job running on the Vultr VPS (`deploy@216.238.120.91`).

## Backup details

| Property | Value |
|----------|-------|
| Database | `vinda` (MySQL 8) |
| Format | gzip-compressed SQL dump (`.sql.gz`) |
| Retention | 30 days (older files are deleted before each push) |
| Schedule | Daily at 03:00 AM server time |
| Encryption | None — repo is private; credentials are NOT stored here |

## How to restore a backup

1. Download the desired `.sql.gz` file from the `backups/` directory.

2. Decompress it:
   ```bash
   gunzip vinda_2026-04-03_03-00-00.sql.gz
   ```

3. Restore into MySQL:
   ```bash
   mysql -u vinda -p vinda < vinda_2026-04-03_03-00-00.sql
   ```
   Enter the database password when prompted.

4. Verify the restore:
   ```bash
   mysql -u vinda -p -e "SHOW TABLES;" vinda
   ```

## How it works (technical)

The `backup-sql.sh` script on the VPS:

1. Reads `DB_USERNAME` and `DB_PASSWORD` from `/home/deploy/.env`
2. Runs `mysqldump --single-transaction` (non-blocking, consistent snapshot)
3. Pipes through `gzip -9` (maximum compression)
4. Saves to `/home/deploy/vinda-sql-backup/backups/`
5. Deletes files older than 30 days
6. Commits and pushes to this repo via a GitHub Personal Access Token

## Security notes

- This repo is **private** — never make it public
- The `.env` file with DB credentials lives only on the VPS, never in this repo
- Backup files contain raw database data — treat them as sensitive
- The GitHub PAT used by the bot has **only `repo` scope** (read/write to this repo only)

## Monitoring

Check the backup log on the VPS:
```bash
tail -50 /var/log/vinda-backup.log
```

Check the last successful backup date:
```bash
ls -lt /home/deploy/vinda-sql-backup/backups/ | head -5
```

## Setup

See [VPS_BACKUP_SETUP.md](https://github.com/juanfranpaezz/vinda-sql-backup) in the VINDA planning docs for the full installation guide.
