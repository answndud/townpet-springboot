-- Bold, color and size of parts of the body, as [{"start":0,"end":5,"bold":true,...}]. The body itself stays plain text,
-- so search, moderation and previews read it as before. Null for a post without any.
ALTER TABLE publication ADD COLUMN body_styles TEXT;
ALTER TABLE publication ADD CONSTRAINT publication_body_styles_json CHECK (body_styles IS JSON ARRAY);
