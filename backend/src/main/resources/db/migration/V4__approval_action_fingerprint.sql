-- Bind a human approval to the exact action parameters and service identity.
-- Existing approvals remain null and are intentionally non-executable.
ALTER TABLE approvals ADD COLUMN approved_fingerprint TEXT;
ALTER TABLE approvals ADD COLUMN fingerprint_version INTEGER;
