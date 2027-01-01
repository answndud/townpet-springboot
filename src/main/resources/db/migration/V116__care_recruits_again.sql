-- When a caregiver cancels in time the request recruits again. The applications that were declined only
-- because someone else was chosen then wait for an answer again, so they are told apart from answered ones.
ALTER TABLE care_application ADD COLUMN auto_declined BOOLEAN NOT NULL DEFAULT FALSE;

-- A request keeps the assignments that caregivers cancelled, and has at most one other.
ALTER TABLE care_assignment DROP CONSTRAINT care_assignment_request_uk;
CREATE UNIQUE INDEX care_assignment_request_uk ON care_assignment (request_id)
    WHERE status <> 'CANCELLED_BY_CAREGIVER';
CREATE INDEX care_assignment_request_ix ON care_assignment (request_id);
