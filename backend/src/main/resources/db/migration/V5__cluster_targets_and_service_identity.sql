-- V5__cluster_targets_and_service_identity.sql
--
-- Phase 1: explicit project-scoped Kubernetes targets, durable service identity,
-- and project membership authorization.
--
-- Baseline repair: the Phase 0 checkpoint omitted the JSONB -> TEXT alignment
-- migration. The six conversions below are folded into V5 so a fresh database
-- and an existing V4 database both keep a contiguous Flyway chain and Hibernate
-- schema validation passes.

ALTER TABLE deployments ALTER COLUMN metadata TYPE TEXT USING metadata::text;

ALTER TABLE diagnoses ALTER COLUMN evidence_references TYPE TEXT USING evidence_references::text;
ALTER TABLE diagnoses ALTER COLUMN model_metadata TYPE TEXT USING model_metadata::text;

ALTER TABLE actions ALTER COLUMN parameters TYPE TEXT USING parameters::text;
ALTER TABLE actions ALTER COLUMN execution_result TYPE TEXT USING execution_result::text;

ALTER TABLE audit_logs ALTER COLUMN event_data TYPE TEXT USING event_data::text;

-- Project membership. No memberships are guessed during migration.
CREATE TABLE project_memberships (
    project_id UUID NOT NULL REFERENCES projects (id),
    user_id UUID NOT NULL REFERENCES users (id),
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    PRIMARY KEY (project_id, user_id)
);

CREATE INDEX idx_project_memberships_user ON project_memberships (user_id);

-- Project-scoped targets. The kubeconfig path/content is deliberately absent.
CREATE TABLE cluster_targets (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects (id),
    name VARCHAR(120) NOT NULL,
    context_name VARCHAR(253) NOT NULL,
    credential_ref VARCHAR(32) NOT NULL,
    allowed_namespaces_json TEXT NOT NULL,
    enabled BOOLEAN NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    CONSTRAINT uk_cluster_targets_project_name UNIQUE (project_id, name),
    CONSTRAINT uk_cluster_targets_id_project UNIQUE (id, project_id)
);

CREATE INDEX idx_cluster_targets_project ON cluster_targets (project_id);

-- Service identity: target + explicit selector. Columns stay nullable until the
-- legacy backfill proves every row has a safe value.
ALTER TABLE services ADD COLUMN cluster_target_id UUID;
ALTER TABLE services ADD COLUMN selector_json TEXT;

DO $$
DECLARE
    orphan_count INTEGER;
    integrity_count INTEGER;
BEGIN
    SELECT count(*) INTO orphan_count
    FROM services s
    LEFT JOIN projects p ON p.id = s.project_id
    WHERE s.project_id IS NULL OR p.id IS NULL;
    IF orphan_count > 0 THEN
        RAISE EXCEPTION 'V5 preflight failed: % service row(s) have a null/orphan project', orphan_count;
    END IF;

    SELECT count(*) INTO integrity_count
    FROM services
    WHERE namespace IS NULL OR workload_name IS NULL OR workload_kind IS NULL;
    IF integrity_count > 0 THEN
        RAISE EXCEPTION 'V5 preflight failed: % service row(s) have missing identity fields', integrity_count;
    END IF;
END $$;

-- Exactly one deterministic disabled legacy target per project with services.
INSERT INTO cluster_targets (
    id, project_id, name, context_name, credential_ref,
    allowed_namespaces_json, enabled, created_at, updated_at
)
SELECT
    (substr(md5('orbit-v5-legacy-target:' || p.id::text), 1, 8) || '-' ||
     substr(md5('orbit-v5-legacy-target:' || p.id::text), 9, 4) || '-' ||
     substr(md5('orbit-v5-legacy-target:' || p.id::text), 13, 4) || '-' ||
     substr(md5('orbit-v5-legacy-target:' || p.id::text), 17, 4) || '-' ||
     substr(md5('orbit-v5-legacy-target:' || p.id::text), 21, 12))::uuid,
    p.id,
    'local-kind',
    'kind-orbit-cluster',
    'local-kind',
    COALESCE((
        SELECT jsonb_agg(DISTINCT s.namespace ORDER BY s.namespace)::text
        FROM services s
        WHERE s.project_id = p.id
          AND length(s.namespace) BETWEEN 1 AND 63
          AND s.namespace ~ '^[a-z0-9]([-a-z0-9]*[a-z0-9])?$'
    ), '[]'),
    FALSE,
    now(),
    now()
FROM projects p
WHERE EXISTS (SELECT 1 FROM services s WHERE s.project_id = p.id)
  AND NOT EXISTS (SELECT 1 FROM cluster_targets ct WHERE ct.project_id = p.id);

UPDATE services s
SET cluster_target_id = ct.id
FROM cluster_targets ct
WHERE ct.project_id = s.project_id
  AND s.cluster_target_id IS NULL;

-- Safe selector only when the legacy workload name is a valid label value.
UPDATE services
SET selector_json = CASE
    WHEN length(workload_name) BETWEEN 1 AND 63
         AND workload_name ~ '^[A-Za-z0-9]([-A-Za-z0-9_.]*[A-Za-z0-9])?$'
        THEN jsonb_build_object('app', workload_name)::text
    ELSE '{}'
END
WHERE selector_json IS NULL;

-- Old rows have no live evidence that their target/selector identity is correct.
UPDATE services SET status = 'UNKNOWN';

ALTER TABLE services ALTER COLUMN cluster_target_id SET NOT NULL;
ALTER TABLE services ALTER COLUMN selector_json SET NOT NULL;
ALTER TABLE services
    ADD CONSTRAINT fk_services_cluster_target_project
    FOREIGN KEY (cluster_target_id, project_id) REFERENCES cluster_targets (id, project_id);

CREATE INDEX idx_services_cluster_target ON services (cluster_target_id);
