-- Guests may write to the operators, so a request can come without a member.
ALTER TABLE correction_request
    ALTER COLUMN member_id DROP NOT NULL,
    ADD COLUMN kind VARCHAR(20) NOT NULL DEFAULT 'CORRECTION',
    ADD COLUMN handled_by UUID REFERENCES member_account (id),
    ADD COLUMN handled_at TIMESTAMPTZ,
    ADD CONSTRAINT correction_request_kind_ck CHECK (kind IN ('CORRECTION', 'INQUIRY'));

-- The searched words, without who searched. Rows are deleted after 30 days like before.
ALTER TABLE search_event ADD COLUMN query_text VARCHAR(80);

-- The site a visit came from, host name only.
ALTER TABLE acquisition_event ADD COLUMN referrer_host VARCHAR(120);
