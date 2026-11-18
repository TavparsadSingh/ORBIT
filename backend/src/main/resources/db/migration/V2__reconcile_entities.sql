-- V2__reconcile_entities.sql: Add missing columns/tables to match JPA entities.
-- Run after V1__initial_schema.sql. These additions ensure the relational schema
-- exactly reflects the domain model before switching to ddl-auto=validate.

-- 1. users.must_change_credentials (UserEntity)
ALTER TABLE users ADD COLUMN must_change_credentials BOOLEAN NOT NULL DEFAULT false;

-- 2. services.status (ServiceEntity)
ALTER TABLE services ADD COLUMN status VARCHAR NOT NULL DEFAULT 'HEALTHY';

-- 3. deployments.previous_revision, replicas, available_replicas (DeploymentEntity)
ALTER TABLE deployments ADD COLUMN previous_revision INTEGER;
ALTER TABLE deployments ADD COLUMN replicas INTEGER NOT NULL DEFAULT 1;
ALTER TABLE deployments ADD COLUMN available_replicas INTEGER NOT NULL DEFAULT 1;

-- 4. incidents.incident_number, failure_type, outcome (IncidentEntity)
ALTER TABLE incidents ADD COLUMN incident_number VARCHAR NOT NULL UNIQUE;
ALTER TABLE incidents ADD COLUMN failure_type VARCHAR;
ALTER TABLE incidents ADD COLUMN outcome VARCHAR;

-- 5. actions.policy_status, policy_reason, expected_verification (ActionEntity)
ALTER TABLE actions ADD COLUMN policy_status VARCHAR NOT NULL DEFAULT 'PASSED';
ALTER TABLE actions ADD COLUMN policy_reason TEXT;
ALTER TABLE actions ADD COLUMN expected_verification TEXT;

-- 6. approvals.incident_id (ApprovalEntity)
ALTER TABLE approvals ADD COLUMN incident_id UUID NOT NULL REFERENCES incidents (id);

-- 7. audit_logs.label, detail (AuditLogEntity)
ALTER TABLE audit_logs ADD COLUMN label VARCHAR NOT NULL;
ALTER TABLE audit_logs ADD COLUMN detail TEXT;