-- Reports reviewed before this migration have no recorded reviewer.
ALTER TABLE trust_report
    ADD COLUMN reviewed_by UUID REFERENCES member_account (id),
    ADD COLUMN reviewed_at TIMESTAMPTZ;
