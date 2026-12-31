-- A post its author deleted stays for the operators' reports. It also counts as hidden, so every
-- list already leaves it out, and the constraint keeps anyone from making it public again.
ALTER TABLE market_listing
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT market_listing_deleted_hidden_ck CHECK (deleted_at IS NULL OR hidden_at IS NOT NULL);
ALTER TABLE adoption_listing
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT adoption_listing_deleted_hidden_ck CHECK (deleted_at IS NULL OR hidden_at IS NOT NULL);
ALTER TABLE lost_found_alert
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT lost_found_alert_deleted_hidden_ck CHECK (deleted_at IS NULL OR hidden_at IS NOT NULL);
ALTER TABLE gathering
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT gathering_deleted_hidden_ck CHECK (deleted_at IS NULL OR hidden_at IS NOT NULL);
ALTER TABLE care_request
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT care_request_deleted_hidden_ck CHECK (deleted_at IS NULL OR hidden_at IS NOT NULL);
ALTER TABLE volunteer_opportunity
    ADD COLUMN deleted_at TIMESTAMPTZ,
    ADD CONSTRAINT volunteer_opportunity_deleted_hidden_ck CHECK (deleted_at IS NULL OR hidden_at IS NOT NULL);
