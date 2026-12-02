-- 确认当前生成物后，后台异步生成下一环节。失败时停在已确认节点并记下可展示的原因。

create table if not exists artifact_generation_job (
    id uuid primary key,
    requirement_id uuid not null references requirement (id),
    from_artifact_key varchar(32) not null,
    to_artifact_key varchar(32) not null,
    job_type varchar(32) not null,
    status varchar(16) not null,
    source_body text,
    title varchar(256),
    comment text,
    task_titles text,
    error_message text,
    requested_by uuid not null,
    created_at timestamptz not null default now(),
    started_at timestamptz,
    heartbeat_at timestamptz,
    finished_at timestamptz,
    constraint artifact_generation_job_type_ck check (job_type in ('GENERATE_NEXT', 'START_CODING')),
    constraint artifact_generation_job_status_ck check (status in ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED'))
);

create index if not exists idx_artifact_generation_job_requirement
    on artifact_generation_job (requirement_id, created_at desc);

create index if not exists idx_artifact_generation_job_pending
    on artifact_generation_job (status, created_at)
    where status in ('PENDING', 'RUNNING');

create unique index if not exists uk_artifact_generation_job_active
    on artifact_generation_job (requirement_id)
    where status in ('PENDING', 'RUNNING');
