-- When deploy/backup-portfolio.sh last finished, for the operator console. One row at most.
CREATE TABLE last_backup (
    only_row BOOLEAN NOT NULL DEFAULT TRUE,
    finished_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT last_backup_pk PRIMARY KEY (only_row),
    CONSTRAINT last_backup_only_row_ck CHECK (only_row)
);
