-- Only accepted people take a place. Posts that were full because of unanswered applications open again.
UPDATE volunteer_opportunity o SET status = 'OPEN', updated_at = CURRENT_TIMESTAMP
WHERE o.status = 'FULL' AND (SELECT count(*) FROM volunteer_application a
    WHERE a.opportunity_id = o.id AND a.status = 'ACCEPTED') < o.capacity;
