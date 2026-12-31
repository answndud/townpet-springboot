-- Lets people look for lost animals by kind. Older posts get one only when their text leaves no doubt.
ALTER TABLE lost_found_alert
    ADD COLUMN animal_kind VARCHAR(20) NOT NULL DEFAULT 'OTHER',
    ADD CONSTRAINT lost_found_alert_animal_kind_ck CHECK (animal_kind IN ('DOG', 'CAT', 'BIRD', 'OTHER'));

UPDATE lost_found_alert
SET animal_kind = CASE WHEN title LIKE '%고양이%' THEN 'CAT' ELSE 'DOG' END
WHERE (title LIKE '%고양이%') <> (title ~ '강아지|푸들|말티즈|시바|진돗개|비숑|리트리버');

-- A gathering, care request or volunteer day that has begun is no longer news: it leaves the feed,
-- the search and the sitemap, and only its own page stays.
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
    '/hospital-reviews/' || h.id::TEXT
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
  AND g.starts_at > CURRENT_TIMESTAMP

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
  AND c.starts_at > CURRENT_TIMESTAMP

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
    '/volunteer/' || v.id::TEXT
FROM volunteer_opportunity v
WHERE v.hidden_at IS NULL
  AND v.status IN ('OPEN', 'FULL')
  AND v.starts_at > CURRENT_TIMESTAMP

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
