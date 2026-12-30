-- The publisher answers each application. A declined one gives its place back.
ALTER TABLE volunteer_application
  ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  ADD CONSTRAINT volunteer_application_status_ck CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED'));

CREATE INDEX volunteer_application_member_ix ON volunteer_application (applicant_member_id, created_at DESC);
CREATE INDEX gathering_participant_member_ix ON gathering_participant (member_id, joined_at DESC);
CREATE INDEX care_application_member_ix ON care_application (applicant_member_id, created_at DESC);
