-- Variant D: original submission + two resubmissions. Preserve existing evidence and audit.
ALTER TABLE rfi DROP CONSTRAINT rfi_status_check;
ALTER TABLE rfi ADD CONSTRAINT rfi_status_check
  CHECK (status IN ('Draft','Submitted','Inspected','Approved','Rejected','Closed'));

-- Existing deployments may have exhausted rejected/corrected drafts before this rule existed.
-- In-flight submissions are retained and can finish, but cannot be submitted again.
UPDATE rfi SET status='Closed', locked=true, updated_at=now()
  WHERE round >= 3 AND status IN ('Rejected','Draft');

CREATE FUNCTION preserve_closed_rfi() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF OLD.status = 'Closed' AND NEW.status <> 'Closed' THEN
    RAISE EXCEPTION 'Closed RFIs cannot be reopened';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER permanent_rfi_closure BEFORE UPDATE ON rfi
  FOR EACH ROW EXECUTE FUNCTION preserve_closed_rfi();
