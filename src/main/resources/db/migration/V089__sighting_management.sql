-- The access audit points at a report, so a removed one stays as a row that nobody can open.
ALTER TABLE lost_found_sighting_report
    ADD COLUMN hidden_at TIMESTAMPTZ,
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
