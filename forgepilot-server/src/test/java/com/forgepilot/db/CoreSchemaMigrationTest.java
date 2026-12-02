package com.forgepilot.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class CoreSchemaMigrationTest {

    @Test
    void schemaMatchesV12Baseline() throws IOException {
        String sql = new String(new ClassPathResource("db/migration/V1__core_schema.sql").getContentAsByteArray(), StandardCharsets.UTF_8);

        assertThat(sql).contains("create table project_repository");
        assertThat(sql).contains("unique (project_id, local_directory_name)");
        assertThat(sql).contains("create table workspace_checkout");
        assertThat(sql).contains("create table repository_mirror");
        assertThat(sql).contains("uk_merge_request_open_task_repo");
        assertThat(sql).contains("on merge_request (task_id, project_repository_id)");
        assertThat(sql).contains("upstream_wire_api");
        assertThat(sql).contains("translation_gateway");
        assertThat(sql).contains("agent_home_path");
        assertThat(sql).contains("uk_agent_session_one_active");
        assertThat(sql).contains("create table tenant");
        assertThat(sql).contains("create table guidance_item");
        assertThat(sql).contains("create table task_repository");
        assertThat(sql).contains("create table activity_log");
        assertThat(sql).contains("unique (task_id, project_repository_id)");
        assertThat(sql).doesNotContain("create table audit_event");
        assertThat(sql).doesNotContain("api_key");
        assertThat(sql).doesNotContain("gitlab_project");
        assertThat(sql).doesNotContain("create table defect");
        assertThat(sql).doesNotContain("primary_repository");

        String project = table(sql, "project", "project_member");
        assertThat(project).contains("default_model_provider_id");
        assertThat(project).doesNotContain("repository_id");

        String task = table(sql, "task", "task_state_history");
        assertThat(task).contains("model_provider_id");
        assertThat(task).contains("branch_name");
        assertThat(task).doesNotContain("repository_id");
    }

    @Test
    void lifecycleMigrationAddsReviewDocumentDefectAndRelease() throws IOException {
        String sql = new String(
                new ClassPathResource("db/migration/V10__requirement_lifecycle.sql").getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertThat(sql).contains("create table review");
        assertThat(sql).contains("create table requirement_document");
        assertThat(sql).contains("create table defect");
        assertThat(sql).contains("create table requirement_release");
        assertThat(sql).contains("'待需求评审'");
        assertThat(sql).contains("'待设计评审'");
        assertThat(sql).contains("'已发布'");
        assertThat(sql).contains("alter table task add column defect_id");
    }

    @Test
    void documentPackAndBranchMigrationAddsWorkingBranchAndReleaseTarget() throws IOException {
        String sql = new String(
                new ClassPathResource("db/migration/V11__document_pack_and_branches.sql").getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertThat(sql).contains("working_branch");
        assertThat(sql).contains("session_convention_snapshot");
        assertThat(sql).contains("add column if not exists body text");
        assertThat(sql).contains("create table if not exists requirement_release_target");
        assertThat(sql).contains("target_branch");
        assertThat(sql).contains("'MERGED', 'ALREADY_MERGED'");
    }


    @Test
    void pmoProposalDecisionMigrationPersistsConfirmAndReturn() throws IOException {
        String sql = new String(
                new ClassPathResource("db/migration/V12__pmo_proposal_decision.sql").getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertThat(sql).contains("create table if not exists pmo_proposal_decision");
        assertThat(sql).contains("proposal_id varchar(64) not null");
        assertThat(sql).contains("fingerprint text not null");
        assertThat(sql).contains("'CONFIRMED', 'RETURNED'");
        assertThat(sql).contains("'CREATE_TASK'");
        assertThat(sql).contains("created_task_id uuid references task (id)");
        assertThat(sql).contains("unique (requirement_id, proposal_id)");
    }

    @Test
    void sceneConfigMigrationAddsProjectSceneAndRequirementSceneKey() throws IOException {
        String sql = new String(
                new ClassPathResource("db/migration/V13__project_scene_and_requirement_scene.sql").getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertThat(sql).contains("create table if not exists project_scene");
        assertThat(sql).contains("branch_name_rule");
        assertThat(sql).contains("release_target_branch");
        assertThat(sql).contains("artifact_keys");
        assertThat(sql).contains("alter table requirement add column if not exists scene_key");
        assertThat(sql).contains("'FEATURE', 'BUGFIX'");
        assertThat(sql).contains("fp/{requirementCode}");
    }

    private static String table(String sql, String name, String next) {
        String start = "create table " + name + " (";
        int from = sql.indexOf(start);
        int to = sql.indexOf("create table " + next);
        assertThat(from).isGreaterThanOrEqualTo(0);
        assertThat(to).isGreaterThan(from);
        return sql.substring(from, to);
    }

    @Test
    void closeMigrationRenamesCancelledAndAddsCloseMetadata() throws IOException {
        String sql = new String(
                new ClassPathResource("db/migration/V15__requirement_close.sql").getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertThat(sql).contains("set status = '已关闭' where status = '已取消'");
        assertThat(sql).contains("'已关闭'");
        assertThat(sql).contains("closed_from_status");
        assertThat(sql).contains("closed_reason");
        assertThat(sql).contains("closed_by");
        assertThat(sql).contains("closed_at");
    }

    @Test
    void foundationConventionSeedIsIdempotentAndPlatformScoped() throws IOException {
        String sql = new String(
                new ClassPathResource("db/migration/V16__foundation_conventions.sql").getContentAsByteArray(),
                StandardCharsets.UTF_8);
        assertThat(sql).contains("insert into guidance_item");
        assertThat(sql).contains("on conflict (id) do nothing");
        assertThat(sql).contains("s.id::uuid");
        assertThat(sql).contains("'73100000-0000-4000-8000-000000000001'::uuid");
        assertThat(sql).doesNotContain("delete from guidance_item");
        assertThat(sql).doesNotContain("73000000-0000-4000-8000-000000000001");
        assertThat(sql).doesNotContain("30000000-0000-4000-8000-000000000001");
        assertThat(sql).doesNotContain("'PROJECT'");
        assertThat(sql).doesNotContain("'TENANT'");
        assertThat(sql).contains("'PLATFORM'");
        assertThat(sql).contains("需求说明应写清背景、目标、范围与验收标准");
        assertThat(sql).contains("需求说明只写本需求本身");
        assertThat(sql).contains("原型图须为可预览的 HTML 页面");
        assertThat(sql).contains("确认原型图不会直接开工");
        assertThat(sql).contains("设计文档须包含规定章节与可验证验收标准");
        assertThat(sql).contains("推送后须创建 Draft PR");
        assertThat(sql).contains("不得自动合并或合并受保护分支");
        assertThat(sql).contains("测试须覆盖验收标准与回归路径");
        assertThat(sql).contains("发布须人工确认目标分支");
        assertThat(sql).contains("不得把生成指令写入正文");
        assertThat(sql).contains("73100000-0000-4000-8000-000000000001");
        assertThat(sql).contains("73100000-0000-4000-8000-000000000023");
        assertThat(sql).doesNotContain("73100000-0000-4000-8000-000000000024");
    }
}
