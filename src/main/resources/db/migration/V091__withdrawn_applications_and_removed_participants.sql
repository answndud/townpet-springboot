-- An applicant may take back an unanswered application. Applying again reuses the same row.
ALTER TABLE volunteer_application
    DROP CONSTRAINT volunteer_application_status_ck,
    ADD CONSTRAINT volunteer_application_status_ck
        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'WITHDRAWN'));

-- Whom the host removed, so that they cannot simply join again.
CREATE TABLE gathering_removal (
    gathering_id UUID NOT NULL REFERENCES gathering(id) ON DELETE CASCADE,
    member_id UUID NOT NULL REFERENCES member_account(id) ON DELETE CASCADE,
    removed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT gathering_removal_pk PRIMARY KEY (gathering_id, member_id)
);
