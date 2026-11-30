-- 场景预配置：产物顺序、默认仓库、分支规则、发布目标分支、编码工具和模型。
-- 不是工作流设计器。日常提出需求时直接沿用，不再逐项绑定。

create table if not exists project_scene (
    id uuid primary key,
    project_id uuid not null references project (id),
    scene_key varchar(32) not null,
    name varchar(64) not null,
    enabled boolean not null default true,
    default_repository_id uuid references project_repository (id) on delete set null,
    branch_name_rule varchar(128) not null default 'fp/{requirementCode}',
    release_target_branch varchar(128),
    default_agent_profile_id uuid,
    default_model_provider_id uuid,
    default_model_id varchar(128),
    artifact_keys text not null,
    sort_no integer not null default 0,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (project_id, scene_key),
    constraint project_scene_key_ck check (scene_key in ('FEATURE', 'BUGFIX'))
);

create index if not exists idx_project_scene_project on project_scene (project_id);

alter table requirement add column if not exists scene_key varchar(32) not null default 'FEATURE';
alter table requirement drop constraint if exists requirement_scene_key_ck;
alter table requirement add constraint requirement_scene_key_ck check (scene_key in ('FEATURE', 'BUGFIX'));

insert into project_scene (
    id, project_id, scene_key, name, enabled,
    default_repository_id, branch_name_rule, release_target_branch,
    default_agent_profile_id, default_model_provider_id, default_model_id,
    artifact_keys, sort_no
)
select
    gen_random_uuid(),
    p.id,
    'FEATURE',
    '新功能',
    true,
    (select r.id from project_repository r where r.project_id = p.id order by r.local_directory_name limit 1),
    'fp/{requirementCode}',
    (select coalesce(nullif(r.default_branch, ''), 'main')
       from project_repository r
      where r.project_id = p.id
      order by r.local_directory_name
      limit 1),
    p.default_agent_profile_id,
    p.default_model_provider_id,
    p.default_model_id,
    '["REQUIREMENT","DESIGN","CODING_PR","TEST","ACCEPTANCE","RELEASE"]',
    0
from project p
where not exists (
    select 1 from project_scene s where s.project_id = p.id and s.scene_key = 'FEATURE'
);

insert into project_scene (
    id, project_id, scene_key, name, enabled,
    default_repository_id, branch_name_rule, release_target_branch,
    default_agent_profile_id, default_model_provider_id, default_model_id,
    artifact_keys, sort_no
)
select
    gen_random_uuid(),
    p.id,
    'BUGFIX',
    '缺陷修复',
    true,
    (select r.id from project_repository r where r.project_id = p.id order by r.local_directory_name limit 1),
    'fp/{requirementCode}',
    (select coalesce(nullif(r.default_branch, ''), 'main')
       from project_repository r
      where r.project_id = p.id
      order by r.local_directory_name
      limit 1),
    p.default_agent_profile_id,
    p.default_model_provider_id,
    p.default_model_id,
    '["DEFECT","FIX_PR","REGRESSION","ACCEPTANCE","RELEASE"]',
    1
from project p
where not exists (
    select 1 from project_scene s where s.project_id = p.id and s.scene_key = 'BUGFIX'
);
