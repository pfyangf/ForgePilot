-- Snapshot per-requirement artifact keys at create time (e.g. FEATURE without UI).
-- Null means legacy rows: fall back to the project scene template.
alter table requirement add column if not exists artifact_keys text;
