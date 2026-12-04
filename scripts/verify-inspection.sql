SELECT id,outcome,actor,device_time,received_at,late,clock_suspect FROM inspection WHERE id=:'inspection_id'::uuid;
SELECT count(*) AS inspection_count FROM inspection WHERE id=:'inspection_id'::uuid;
SELECT count(*) AS photo_count, count(DISTINCT id) AS unique_photo_count FROM photo WHERE inspection_id=:'inspection_id'::uuid;
SELECT count(*) AS attempts_in_round,
       count(*) FILTER (WHERE outcome='ACCEPTED') AS accepted_in_round,
       count(*) FILTER (WHERE outcome='CONFLICT') AS conflicts_in_round
FROM inspection
WHERE (rfi_id,round)=(SELECT rfi_id,round FROM inspection WHERE id=:'inspection_id'::uuid);
SELECT id,sha256,bytes FROM photo WHERE inspection_id=:'inspection_id'::uuid;
