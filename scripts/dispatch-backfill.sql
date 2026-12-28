-- MySQL 8. Run separately from Flyway. Default: preview only.
-- After review, set @approved_dispatch_ids = JSON_ARRAY(...) in this session
-- with only approved IDs and rerun. Never use a wildcard or an open-ended range.
SELECT t.id, t.created_at, COUNT(*) OVER () AS candidate_count
FROM ticket t
WHERE t.status='PENDING' AND t.assignee_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM dispatch_job j WHERE j.ticket_id=t.id)
ORDER BY t.created_at,t.id;

START TRANSACTION;
INSERT INTO dispatch_job(ticket_id,state,available_at)
SELECT t.id,'READY',CURRENT_TIMESTAMP(3)
FROM ticket t JOIN JSON_TABLE(COALESCE(@approved_dispatch_ids,JSON_ARRAY()),
    '$[*]' COLUMNS (id BIGINT UNSIGNED PATH '$')) approved ON approved.id=t.id
WHERE t.status='PENDING' AND t.assignee_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM dispatch_job j WHERE j.ticket_id=t.id)
ORDER BY t.id FOR UPDATE OF t;
SELECT ROW_COUNT() AS enrolled;
SET @approved_dispatch_ids=NULL;
COMMIT;
