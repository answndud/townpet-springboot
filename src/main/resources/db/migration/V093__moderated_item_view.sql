-- Everything a member or guest wrote, for the operators' screens only: it also has what is hidden.
CREATE VIEW moderated_item AS
SELECT CAST('PUBLICATION' AS text) AS kind, id, author_member_id AS author_id,
       CAST(title AS text) AS title, created_at, lifecycle <> 'ACTIVE' AS hidden,
       '/posts/' || id AS path
  FROM publication
UNION ALL SELECT 'MARKETPLACE', id, owner_member_id, title, created_at, hidden_at IS NOT NULL,
       '/marketplace/' || id FROM market_listing
UNION ALL SELECT 'ADOPTION', id, publisher_member_id, title, created_at, hidden_at IS NOT NULL,
       '/adoptions/' || id FROM adoption_listing
UNION ALL SELECT 'LOST_FOUND', id, reporter_member_id, title, created_at, hidden_at IS NOT NULL,
       '/lost-found/' || id FROM lost_found_alert
UNION ALL SELECT 'GATHERING', id, host_member_id, title, created_at, hidden_at IS NOT NULL,
       '/gatherings/' || id FROM gathering
UNION ALL SELECT 'CARE_REQUEST', id, requester_member_id, title, created_at, hidden_at IS NOT NULL,
       '/care/' || id FROM care_request
UNION ALL SELECT 'VOLUNTEER', id, publisher_member_id, title, created_at, hidden_at IS NOT NULL,
       '/volunteer/' || id FROM volunteer_opportunity
UNION ALL SELECT 'HOSPITAL_REVIEW', id, author_member_id, hospital_name, created_at,
       hidden_at IS NOT NULL, '/hospital-reviews/' || id FROM hospital_review
UNION ALL SELECT 'SIGHTING', id, reporter_member_id, LEFT(description, 100), created_at,
       hidden_at IS NOT NULL OR deleted_at IS NOT NULL,
       '/lost-found/' || alert_id || '#sighting-' || id FROM lost_found_sighting_report
UNION ALL SELECT 'COMMENT', id, author_member_id, LEFT(body, 100), created_at,
       lifecycle <> 'ACTIVE',
       CASE content_kind
           WHEN 'MARKETPLACE' THEN '/marketplace/'
           WHEN 'ADOPTION' THEN '/adoptions/'
           WHEN 'LOST_FOUND' THEN '/lost-found/'
           WHEN 'GATHERING' THEN '/gatherings/'
           WHEN 'CARE_REQUEST' THEN '/care/'
           WHEN 'VOLUNTEER' THEN '/volunteer/'
           ELSE '/posts/'
       END || COALESCE(publication_id, content_id) || '#comments'
  FROM engagement_comment;
