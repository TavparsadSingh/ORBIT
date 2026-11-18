CREATE TABLE users (
    id UUID PRIMARY KEY,
    username VARCHAR NOT NULL UNIQUE,
    password_hash VARCHAR NOT NULL,
    role VARCHAR NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL,
    active BOOLEAN NOT NULL
);

CREATE TABLE projects (
    id UUID PRIMARY KEY,
    name VARCHAR UNIQUE,
    description TEXT,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE services (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects (id),
    name VARCHAR NOT NULL,
    namespace VARCHAR NOT NULL,
    workload_name VARCHAR NOT NULL,
    workload_kind VARCHAR NOT NULL,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE deployments (
    id UUID PRIMARY KEY,
    service_id UUID NOT NULL REFERENCES services (id),
    revision INTEGER NOT NULL,
    image VARCHAR NOT NULL,
    status VARCHAR NOT NULL,
    deployed_at TIMESTAMP NOT NULL,
    metadata JSONB
);

CREATE TABLE incidents (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects (id),
    service_id UUID NOT NULL REFERENCES services (id),
    source VARCHAR NOT NULL,
    description TEXT,
    status VARCHAR NOT NULL,
    detected_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP,
    created_by UUID REFERENCES users (id),
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP NOT NULL
);

CREATE TABLE diagnoses (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents (id),
    category VARCHAR NOT NULL,
    summary TEXT NOT NULL,
    confidence DECIMAL,
    evidence_references JSONB NOT NULL,
    explanation TEXT,
    model_metadata JSONB,
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE actions (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents (id),
    diagnosis_id UUID NOT NULL REFERENCES diagnoses (id),
    action_type VARCHAR NOT NULL,
    target_service_id UUID NOT NULL REFERENCES services (id),
    parameters JSONB NOT NULL,
    reason TEXT NOT NULL,
    risk_level VARCHAR NOT NULL,
    approval_required BOOLEAN NOT NULL,
    status VARCHAR NOT NULL,
    execution_result JSONB,
    created_at TIMESTAMP NOT NULL,
    executed_at TIMESTAMP
);

CREATE TABLE approvals (
    id UUID PRIMARY KEY,
    action_id UUID NOT NULL REFERENCES actions (id),
    requested_at TIMESTAMP NOT NULL,
    decided_at TIMESTAMP,
    decided_by UUID REFERENCES users (id),
    decision VARCHAR NOT NULL,
    comment TEXT
);

CREATE TABLE audit_logs (
    id UUID PRIMARY KEY,
    incident_id UUID REFERENCES incidents (id),
    action_id UUID REFERENCES actions (id),
    user_id UUID REFERENCES users (id),
    event_type VARCHAR NOT NULL,
    event_data JSONB,
    created_at TIMESTAMP NOT NULL
);

CREATE INDEX ON services (project_id);
CREATE INDEX ON deployments (service_id);
CREATE INDEX ON incidents (project_id);
CREATE INDEX ON incidents (service_id);
CREATE INDEX ON incidents (status);
CREATE INDEX ON diagnoses (incident_id);
CREATE INDEX ON actions (incident_id);
CREATE INDEX ON actions (status);
CREATE INDEX ON approvals (action_id);
CREATE INDEX ON approvals (decision);
CREATE INDEX ON audit_logs (incident_id);
CREATE INDEX ON audit_logs (action_id);
CREATE INDEX ON audit_logs (created_at);
