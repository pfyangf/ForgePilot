-- 允许在当前节点按需求说明重新生成原型图，不进入下一环节。

alter table artifact_generation_job
    drop constraint if exists artifact_generation_job_type_ck;

alter table artifact_generation_job
    add constraint artifact_generation_job_type_ck
        check (job_type in ('GENERATE_NEXT', 'START_CODING', 'REGENERATE'));
