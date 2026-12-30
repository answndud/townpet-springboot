-- When a moderator took the post down. The status stays as it was, so the post returns unchanged.
ALTER TABLE market_listing ADD COLUMN hidden_at TIMESTAMPTZ;
ALTER TABLE adoption_listing ADD COLUMN hidden_at TIMESTAMPTZ;
ALTER TABLE lost_found_alert ADD COLUMN hidden_at TIMESTAMPTZ;
ALTER TABLE hospital_review ADD COLUMN hidden_at TIMESTAMPTZ;
ALTER TABLE gathering ADD COLUMN hidden_at TIMESTAMPTZ;
ALTER TABLE care_request ADD COLUMN hidden_at TIMESTAMPTZ;
ALTER TABLE volunteer_opportunity ADD COLUMN hidden_at TIMESTAMPTZ;

CREATE OR REPLACE VIEW townpet_public_feed_item AS
SELECT
    p.id AS source_id,
    'PUBLICATION'::VARCHAR(40) AS item_kind,
    p.type AS item_type,
    p.title,
    p.body AS summary,
    p.author_member_id,
    NULL::UUID AS neighborhood_id,
    p.animal_interest_code,
    p.lifecycle AS status,
    p.created_at,
    p.updated_at,
    '/posts/' || p.id::TEXT AS target_path
FROM publication p
WHERE p.lifecycle = 'ACTIVE'

UNION ALL

SELECT
    m.id,
    'MARKETPLACE',
    'MARKETPLACE',
    m.title,
    m.description,
    m.owner_member_id,
    NULL::UUID,
    NULL::VARCHAR(40),
    m.status,
    m.created_at,
    m.updated_at,
    '/marketplace/' || m.id::TEXT
FROM market_listing m
WHERE m.hidden_at IS NULL
  AND m.status IN ('AVAILABLE', 'RESERVED')

UNION ALL

SELECT
    a.id,
    'ADOPTION',
    'ADOPTION',
    a.title,
    a.description,
    a.publisher_member_id,
    a.neighborhood_id,
    CASE
        WHEN UPPER(a.species) LIKE 'DOG%' THEN 'DOG'
        WHEN UPPER(a.species) LIKE 'CAT%' THEN 'CAT'
        ELSE 'OTHER'
    END,
    a.status,
    a.created_at,
    a.updated_at,
    '/adoptions/' || a.id::TEXT
FROM adoption_listing a
WHERE a.hidden_at IS NULL
  AND a.status IN ('OPEN', 'RESERVED')

UNION ALL

SELECT
    l.id,
    'LOST_FOUND',
    'LOST_FOUND',
    l.title,
    l.description,
    l.reporter_member_id,
    NULL::UUID,
    NULL::VARCHAR(40),
    l.status,
    l.created_at,
    l.updated_at,
    '/lost-found/' || l.id::TEXT
FROM lost_found_alert l
WHERE l.hidden_at IS NULL
  AND l.status = 'ACTIVE'

UNION ALL

SELECT
    h.id,
    'HOSPITAL_REVIEW',
    'HOSPITAL_REVIEW',
    h.hospital_name,
    h.body,
    h.author_member_id,
    NULL::UUID,
    NULL::VARCHAR(40),
    'ACTIVE',
    h.created_at,
    h.updated_at,
    '/hospital-reviews'
FROM hospital_review h
WHERE h.hidden_at IS NULL

UNION ALL

SELECT
    g.id,
    'GATHERING',
    'GATHERING',
    g.title,
    g.description,
    g.host_member_id,
    NULL::UUID,
    NULL::VARCHAR(40),
    g.status,
    g.created_at,
    g.created_at,
    '/gatherings/' || g.id::TEXT
FROM gathering g
WHERE g.hidden_at IS NULL
  AND g.status = 'ACTIVE'

UNION ALL

SELECT
    c.id,
    'CARE_REQUEST',
    'CARE_REQUEST',
    c.title,
    c.description,
    c.requester_member_id,
    NULL::UUID,
    NULL::VARCHAR(40),
    c.status,
    c.created_at,
    c.updated_at,
    '/care/' || c.id::TEXT
FROM care_request c
WHERE c.hidden_at IS NULL
  AND c.status = 'OPEN'

UNION ALL

SELECT
    v.id,
    'VOLUNTEER',
    'VOLUNTEER',
    v.title,
    v.description,
    v.publisher_member_id,
    NULL::UUID,
    NULL::VARCHAR(40),
    v.status,
    v.created_at,
    v.updated_at,
    '/volunteer'
FROM volunteer_opportunity v
WHERE v.hidden_at IS NULL
  AND v.status IN ('OPEN', 'FULL')

UNION ALL

SELECT
    r.id,
    'RESOURCE',
    r.kind,
    r.title,
    r.summary,
    NULL::UUID,
    NULL::UUID,
    NULL::VARCHAR(40),
    r.kind,
    r.updated_at,
    r.updated_at,
    '/guides/' || r.id::TEXT
FROM local_resource r;
