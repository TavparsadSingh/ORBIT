-- V3__align_json_columns_with_entities.sql
--
-- V1__initial_schema.sql created the JSON-payload columns as JSONB (per
-- docs/DATABASE_SCHEMA.md), but the JPA entities map them as String with
-- columnDefinition = "TEXT" (ActionEntity, DiagnosisEntity, DeploymentEntity,
-- AuditLogEntity). With spring.jpa.hibernate.ddl-auto = validate (the
-- postgres profile), Hibernate rejects the mismatch:
--   "found [jsonb (Types#OTHER)], but expecting [text (Types#VARCHAR)]"
--
-- No query in the codebase uses JSONB operators, and every read/write path
-- passes these values as plain strings, so converting the columns to TEXT
-- keeps behaviour identical while making the physical schema match the
-- entities. `USING ... ::text` serialises any existing JSONB value to text.

ALTER TABLE deployments ALTER COLUMN metadata TYPE TEXT USING metadata::text;

ALTER TABLE diagnoses ALTER COLUMN evidence_references TYPE TEXT USING evidence_references::text;
ALTER TABLE diagnoses ALTER COLUMN model_metadata TYPE TEXT USING model_metadata::text;

ALTER TABLE actions ALTER COLUMN parameters TYPE TEXT USING parameters::text;
ALTER TABLE actions ALTER COLUMN execution_result TYPE TEXT USING execution_result::text;

ALTER TABLE audit_logs ALTER COLUMN event_data TYPE TEXT USING event_data::text;
