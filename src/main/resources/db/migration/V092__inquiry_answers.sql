-- What the operators wrote back. Only members can read it, on their own list of inquiries.
ALTER TABLE correction_request ADD COLUMN answer VARCHAR(2000);

CREATE INDEX correction_request_member_ix ON correction_request (member_id, created_at DESC, id DESC);
