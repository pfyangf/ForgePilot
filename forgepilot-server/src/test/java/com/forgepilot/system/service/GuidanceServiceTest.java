package com.forgepilot.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.persistence.ProjectMapper;
import com.forgepilot.project.persistence.ProjectMemberMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.system.activity.ActivityLogRecorder;
import com.forgepilot.system.auth.AuthUser;
import com.forgepilot.system.domain.GuidanceItem;
import com.forgepilot.system.persistence.ConventionCompositionItemMapper;
import com.forgepilot.system.persistence.ConventionCompositionMapper;
import com.forgepilot.system.persistence.GuidanceItemMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GuidanceServiceTest {

    private final GuidanceItemMapper guidanceItemMapper = mock(GuidanceItemMapper.class);
    private final ConventionCompositionMapper compositionMapper = mock(ConventionCompositionMapper.class);
    private final ConventionCompositionItemMapper compositionItemMapper = mock(ConventionCompositionItemMapper.class);
    private final ProjectMapper projectMapper = mock(ProjectMapper.class);
    private final ProjectMemberMapper projectMemberMapper = mock(ProjectMemberMapper.class);
    private final ActivityLogRecorder recorder = mock(ActivityLogRecorder.class);
    private GuidanceService service;

    @BeforeEach
    void setUp() {
        ProjectAccess access = new ProjectAccess(projectMapper, projectMemberMapper);
        service = new GuidanceService(
                guidanceItemMapper, compositionMapper, compositionItemMapper, access, new RoleAccess(), recorder);
        when(projectMemberMapper.findProjectIdsByUserId("u1")).thenReturn(List.of("p1"));
        Project project = new Project();
        project.setId("p1");
        project.setTenantId("t1");
        project.setName("支付");
        project.setStatus("ACTIVE");
        when(projectMapper.selectById("p1")).thenReturn(project);
        when(compositionMapper.insert(any(com.forgepilot.system.domain.ConventionComposition.class))).thenReturn(1);
        when(compositionItemMapper.insert(any(com.forgepilot.system.domain.ConventionCompositionItem.class))).thenReturn(1);
    }

    @Test
    void composeLetsTenantOverridePlatformSameTitleAndKeepsDifferentTitles() {
        when(guidanceItemMapper.selectList(any(LambdaQueryWrapper.class))).thenAnswer(inv -> List.of(
                item("PLATFORM", null, null, "CONVENTION", "提交说明", "平台要求写明动机", true, true),
                item("TENANT", "t1", null, "CONVENTION", "提交说明", "公司要求带工单号", true, true),
                item("PROJECT", "t1", "p1", "CONVENTION", "模块边界", "web 不直接访问支付库", true, true),
                item("PROJECT", "t1", "p1", "DOCUMENT", "架构笔记", "给人看的长文", true, false)));

        AuthUser user = new AuthUser("u1", "m", "成员", "t1", List.of("MEMBER"), List.of());
        var effective = service.composeForProject(user, "p1");
        assertThat(effective.items()).extracting(GuidanceService.EffectiveItem::title).containsExactly("提交说明", "模块边界");
        assertThat(effective.items().get(0).body()).isEqualTo("公司要求带工单号");
        assertThat(effective.items()).noneMatch(i -> "架构笔记".equals(i.title()));
    }

    @Test
    void applicableConventionsOnlyIncludePlatformTenantAndCurrentProject() {
        GuidanceItem platform = item("PLATFORM", null, null, "CONVENTION", "提交说明", "平台要求写明时机", true, true);
        platform.setId("g-platform");
        GuidanceItem tenant = item("TENANT", "t1", null, "CONVENTION", "提交说明", "公司要求附工单号", true, true);
        tenant.setId("g-tenant");
        GuidanceItem demo = item("PROJECT", "t1", "p-demo", "CONVENTION", "乘法表交互", "结果区不要抖动", true, true);
        demo.setId("g-demo");
        GuidanceItem payment = item("PROJECT", "t1", "p-pay", "CONVENTION", "模块边界", "web 不直接访问支付库", true, true);
        payment.setId("g-pay");
        GuidanceItem otherTenant = item("TENANT", "t-other", null, "CONVENTION", "提交说明", "别的公司规则", true, true);
        otherTenant.setId("g-other");
        List<GuidanceItem> all = List.of(platform, tenant, demo, payment, otherTenant);
        when(guidanceItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(all);

        var items = service.applicableConventions("t1", "p-demo");
        assertThat(items)
                .extracting(GuidanceService.EffectiveItem::guidanceItemId)
                .containsExactlyInAnyOrder("g-platform", "g-tenant", "g-demo");
        assertThat(items)
                .extracting(GuidanceService.EffectiveItem::body)
                .doesNotContain("web 不直接访问支付库")
                .doesNotContain("别的公司规则");
        assertThat(GuidanceService.inCompositionScope(payment, "t1", "p-demo")).isFalse();
        assertThat(GuidanceService.inCompositionScope(demo, "t1", "p-demo")).isTrue();
    }

    @Test
    void applicableConventionsFilterToGlobalAndCurrentNodeAndKeepProjectScope() {
        GuidanceItem global = item("PLATFORM", null, null, "CONVENTION", "确认或编辑与正文边界", "须确认或编辑", true, true);
        global.setId("g-global");
        global.setEffectiveNode("GLOBAL");
        GuidanceItem requirement = item("PLATFORM", null, null, "CONVENTION", "需求说明规约", "写清背景目标", true, true);
        requirement.setId("g-req");
        requirement.setEffectiveNode("REQUIREMENT");
        GuidanceItem engineering = item("PLATFORM", null, null, "CONVENTION", "提交说明", "平台要求写明动机", true, true);
        engineering.setId("g-commit");
        engineering.setEffectiveNode("ENGINEERING");
        GuidanceItem test = item("PLATFORM", null, null, "CONVENTION", "测试与回归", "覆盖验收标准", true, true);
        test.setId("g-test");
        test.setEffectiveNode("TEST");
        GuidanceItem release = item("PLATFORM", null, null, "CONVENTION", "验收与发布", "须人工确认", true, true);
        release.setId("g-release");
        release.setEffectiveNode("RELEASE");
        GuidanceItem demo = item("PROJECT", "t1", "p-demo", "CONVENTION", "乘法表交互", "结果区不要抖动", true, true);
        demo.setId("g-demo");
        demo.setEffectiveNode("DESIGN");
        GuidanceItem payment = item("PROJECT", "t1", "p-pay", "CONVENTION", "模块边界", "web 不直接访问支付库", true, true);
        payment.setId("g-pay");
        payment.setEffectiveNode("ENGINEERING");
        when(guidanceItemMapper.selectList(any(LambdaQueryWrapper.class)))
                .thenReturn(List.of(global, requirement, engineering, test, release, demo, payment));

        var requirementItems = service.applicableConventions("t1", "p-demo", "REQUIREMENT");
        assertThat(requirementItems)
                .extracting(GuidanceService.EffectiveItem::guidanceItemId)
                .containsExactlyInAnyOrder("g-global", "g-req");
        assertThat(requirementItems)
                .extracting(GuidanceService.EffectiveItem::title)
                .doesNotContain("提交说明", "测试与回归", "验收与发布", "乘法表交互", "模块边界");
        assertThat(requirementItems)
                .extracting(GuidanceService.EffectiveItem::body)
                .doesNotContain("web 不直接访问支付库");

        var designItems = service.applicableConventions("t1", "p-demo", "PROTOTYPE");
        assertThat(designItems)
                .extracting(GuidanceService.EffectiveItem::guidanceItemId)
                .containsExactlyInAnyOrder("g-global", "g-demo");

        var codingItems = service.applicableConventions("t1", "p-demo", "CODING_PR");
        assertThat(codingItems)
                .extracting(GuidanceService.EffectiveItem::guidanceItemId)
                .containsExactlyInAnyOrder("g-global", "g-commit");
        assertThat(codingItems).noneMatch(item -> "g-pay".equals(item.guidanceItemId()));

        var paymentCoding = service.applicableConventions("t1", "p-pay", "CODING_PR");
        assertThat(paymentCoding)
                .extracting(GuidanceService.EffectiveItem::guidanceItemId)
                .contains("g-pay", "g-global", "g-commit")
                .doesNotContain("g-demo");
    }

    @Test
    void snapshotPersistsWithoutAgentSession() {
        when(guidanceItemMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(
                item("TENANT", "t1", null, "CONVENTION", "提交说明", "公司要求带工单号", true, true)));
        AuthUser user = new AuthUser("u1", "m", "成员", "t1", List.of("MEMBER"), List.of());
        var snap = service.snapshotForProject(user, "p1");
        assertThat(snap.id()).isNotBlank();
        assertThat(snap.compositionHash()).isNotBlank();
        assertThat(snap.items()).hasSize(1);
    }

    private static GuidanceItem item(
            String scope,
            String tenantId,
            String projectId,
            String kind,
            String title,
            String body,
            boolean enabled,
            boolean include) {
        GuidanceItem item = new GuidanceItem();
        item.setId(java.util.UUID.randomUUID().toString());
        item.setScope(scope);
        item.setTenantId(tenantId);
        item.setProjectId(projectId);
        item.setKind(kind);
        item.setTitle(title);
        item.setBody(body);
        item.setEnabled(enabled);
        item.setIncludeInAgent(include);
        return item;
    }
}
