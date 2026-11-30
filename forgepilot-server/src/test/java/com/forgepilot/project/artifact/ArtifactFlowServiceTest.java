package com.forgepilot.project.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.forgepilot.delivery.persistence.MergeRequestMapper;
import com.forgepilot.delivery.persistence.VerificationRunMapper;
import com.forgepilot.execution.domain.CodingTask;
import com.forgepilot.execution.persistence.CodingTaskMapper;
import com.forgepilot.execution.service.TaskService;
import com.forgepilot.execution.service.TaskService.TaskView;
import com.forgepilot.execution.service.TaskSessionService;
import com.forgepilot.execution.service.TaskSessionService.SessionActionResult;
import com.forgepilot.execution.web.CreateTaskRequest;
import com.forgepilot.execution.web.TaskActionRequest;
import com.forgepilot.project.artifact.SceneConfigService.SceneView;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.domain.Requirement;
import com.forgepilot.project.lifecycle.RequirementLifecycleService;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.DocumentView;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.LifecycleBundle;
import com.forgepilot.project.persistence.AnalysisDraftMapper;
import com.forgepilot.project.persistence.DefectMapper;
import com.forgepilot.project.persistence.RequirementMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.project.service.RequirementService;
import com.forgepilot.project.service.RequirementService.RequirementDetailView;
import com.forgepilot.project.service.RequirementService.RequirementView;
import com.forgepilot.project.web.ConfirmAnalysisRequest;
import com.forgepilot.project.web.ConfirmArtifactRequest;
import com.forgepilot.project.web.ReviewDecisionRequest;
import com.forgepilot.project.web.SaveDocumentRequest;
import com.forgepilot.system.activity.ActivityLogRecorder;
import com.forgepilot.system.auth.AuthUser;
import com.forgepilot.system.service.AiDraftService;
import com.forgepilot.system.service.AiDraftService.DraftView;
import com.forgepilot.system.service.GuidanceService;
import com.forgepilot.system.service.GuidanceService.EffectiveItem;
import com.forgepilot.system.web.GenerateDraftRequest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

class ArtifactFlowServiceTest {

    private static final String REQ = "r1";
    private static final String PROJECT = "p1";

    private final RequirementMapper requirementMapper = mock(RequirementMapper.class);
    private final AnalysisDraftMapper analysisDraftMapper = mock(AnalysisDraftMapper.class);
    private final DefectMapper defectMapper = mock(DefectMapper.class);
    private final MergeRequestMapper mergeRequestMapper = mock(MergeRequestMapper.class);
    private final CodingTaskMapper codingTaskMapper = mock(CodingTaskMapper.class);
    private final VerificationRunMapper verificationRunMapper = mock(VerificationRunMapper.class);
    private final ProjectAccess projectAccess = mock(ProjectAccess.class);
    private final RequirementService requirementService = mock(RequirementService.class);
    private final RequirementLifecycleService lifecycleService = mock(RequirementLifecycleService.class);
    private final TaskService taskService = mock(TaskService.class);
    private final TaskSessionService taskSessionService = mock(TaskSessionService.class);
    private final AiDraftService aiDraftService = mock(AiDraftService.class);
    private final SceneConfigService sceneConfigService = mock(SceneConfigService.class);
    private final GuidanceService guidanceService = mock(GuidanceService.class);
    private final ActivityLogRecorder recorder = mock(ActivityLogRecorder.class);
    private final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);

    private ArtifactFlowService service;
    private Requirement requirement;
    private Project project;
    private AuthUser user;

    @BeforeEach
    void setUp() {
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service = new ArtifactFlowService(
                requirementMapper,
                analysisDraftMapper,
                defectMapper,
                mergeRequestMapper,
                codingTaskMapper,
                verificationRunMapper,
                projectAccess,
                requirementService,
                lifecycleService,
                taskService,
                taskSessionService,
                aiDraftService,
                sceneConfigService,
                guidanceService,
                recorder,
                tx);
        user = new AuthUser("u1", "demo_admin", "管理员", "t1", List.of("TENANT_ADMIN"), List.of());
        requirement = requirement("待分析", "FEATURE");
        project = new Project();
        project.setId(PROJECT);
        project.setTenantId("t1");
        project.setName("演示");
        project.setDefaultAgentProfileId("tool-1");
        project.setDefaultModelProviderId("prov-1");
        project.setDefaultModelId("model-1");
        when(requirementService.requireVisible(eq(user), eq(REQ))).thenReturn(requirement);
        when(requirementMapper.selectById(REQ)).thenAnswer(inv -> requirement);
        when(projectAccess.requireProjectMember(eq(user), eq(PROJECT))).thenReturn(project);
        when(guidanceService.applicableConventions("t1", PROJECT))
                .thenReturn(List.of(
                        new EffectiveItem("PLATFORM", "提交说明", "平台要求写明动机", "g1"),
                        new EffectiveItem("TENANT", "提交说明", "公司要求带工单号", "g2")));
        when(sceneConfigService.requireEnabled(eq(project), any())).thenReturn(scene());
        when(requirementService.get(eq(user), eq(REQ))).thenAnswer(inv -> detail());
        when(lifecycleService.bundle(REQ)).thenReturn(bundle());
        when(codingTaskMapper.selectList(any())).thenReturn(List.of());
        when(defectMapper.selectList(any())).thenReturn(List.of());
        when(mergeRequestMapper.selectList(any())).thenReturn(List.of());
        when(verificationRunMapper.selectList(any())).thenReturn(List.of());
        when(analysisDraftMapper.selectList(any())).thenReturn(List.of());
    }

    @Test
    void confirmRequirementApprovesReviewAndPreparesDesign() {
        when(requirementService.confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class)))
                .thenAnswer(advance("待需求评审"));
        when(lifecycleService.reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("设计中"));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenReturn(new DraftView("DESIGN_REWRITE", "# 设计\n确认后开工", "prov-1", "model-1"));
        when(lifecycleService.saveDesignDocument(eq(user), eq(REQ), any(SaveDocumentRequest.class)))
                .thenReturn(document("# 设计\n确认后开工"));

        var result = service.confirm(user, REQ, "REQUIREMENT", new ConfirmArtifactRequest("需求说明", "需求正文", null, List.of("实现页面"), null, null, null));

        verify(requirementService).confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class));
        verify(lifecycleService).reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class));
        verify(lifecycleService).saveDesignDocument(eq(user), eq(REQ), any(SaveDocumentRequest.class));
        verify(taskService, never()).create(any(), any(), any());
        assertThat(result.notices()).anyMatch(item -> item.contains("设计文档"));
        assertThat(result.board().currentArtifactKey()).isEqualTo("DESIGN");
    }

    @Test
    void confirmRequirementFallsBackToStructuredDesignWithConventions() {
        when(requirementService.confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class)))
                .thenAnswer(advance("待需求评审"));
        when(lifecycleService.reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("设计中"));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型接口返回 HTTP 401：Invalid API key"));
        ArgumentCaptor<SaveDocumentRequest> captor = ArgumentCaptor.forClass(SaveDocumentRequest.class);
        when(lifecycleService.saveDesignDocument(eq(user), eq(REQ), captor.capture()))
                .thenAnswer(inv -> document(captor.getValue().body()));

        requirement.setDescription("增加一个输入框输入一个数字 输入完展示到这个数字的乘法表");
        var result = service.confirm(
                user,
                REQ,
                "REQUIREMENT",
                new ConfirmArtifactRequest("需求说明", requirement.getDescription(), null, List.of("实现页面"), null, null, null));

        String body = captor.getValue().body();
        assertThat(body)
                .contains("背景与目标")
                .contains("功能说明与页面结构")
                .contains("交互说明")
                .contains("技术方案")
                .contains("数据与校验")
                .contains("规范与约束")
                .contains("验收标准")
                .contains("本地")
                .contains("平台要求写明动机")
                .contains("公司要求带工单号")
                .contains("HTTP 401")
                .contains("增加一个输入框输入一个数字")
                .doesNotContain("web 不直接访问支付库")
                .doesNotContain("按需求说明实现，确认后由平台按已绑定的工具和仓库自动开工");
        assertThat(result.notices()).anyMatch(item -> item.contains("HTTP 401") && item.contains("本地草稿"));
    }

    @Test
    void fallbackDesignIncludesConventionsAndIsNotAMereEcho() {
        Requirement req = requirement("设计中", "FEATURE");
        req.setTitle("九九乘法表改造");
        req.setDescription("增加一个输入框输入一个数字 输入完展示到这个数字的乘法表");
        String body = ArtifactFlowService.fallbackDesign(
                req,
                req.getDescription(),
                List.of(
                        new EffectiveItem("PLATFORM", "提交说明", "平台要求写明动机", "g1"),
                        new EffectiveItem("TENANT", "提交说明", "公司要求带工单号", "g2")),
                "模型接口没有返回可用文本");
        assertThat(body)
                .contains("## 规范与约束")
                .contains("平台要求写明动机")
                .contains("公司要求带工单号")
                .contains("## 验收标准")
                .contains("本地整理的草稿")
                .doesNotContain("web 不直接访问支付库");
        assertThat(body.length()).isGreaterThan(req.getDescription().length() * 3);
    }

    @Test
    void confirmDesignCreatesTaskAndStartsCoding() {
        requirement.setStatus("设计中");
        when(lifecycleService.saveDesignDocument(eq(user), eq(REQ), any(SaveDocumentRequest.class)))
                .thenReturn(document("设计正文"));
        when(lifecycleService.submitDesignReview(eq(user), eq(REQ))).thenAnswer(advance("待设计评审"));
        when(lifecycleService.reviewDesignDocument(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("待开发"));
        TaskView created = taskView("TASK-1", "PENDING");
        when(taskService.create(eq(user), eq(REQ), any(CreateTaskRequest.class))).thenReturn(created);
        when(taskSessionService.start(eq(user), eq("t1"), any(TaskActionRequest.class)))
                .thenReturn(new SessionActionResult("t1", "RUNNING", "s1", "RUNNING", "started", List.of()));

        var result = service.confirm(user, REQ, "DESIGN", new ConfirmArtifactRequest("设计文档", "设计正文", "确认", null, null, null, null));

        verify(lifecycleService).reviewDesignDocument(eq(user), eq(REQ), any(ReviewDecisionRequest.class));
        verify(taskService).create(eq(user), eq(REQ), any(CreateTaskRequest.class));
        verify(taskSessionService).start(eq(user), eq("t1"), any(TaskActionRequest.class));
        assertThat(result.startedTaskId()).isEqualTo("t1");
        assertThat(result.notices()).anyMatch(item -> item.contains("启动编码") || item.contains("开始编码") || item.contains("已按项目绑定"));
    }

    @Test
    void confirmDraftPrWhileRunningIsRejected() {
        requirement.setStatus("开发中");
        CodingTask running = new CodingTask();
        running.setId("t1");
        running.setTaskType("IMPLEMENT");
        running.setStatus("RUNNING");
        running.setTitle("实现页面");
        when(codingTaskMapper.selectList(any())).thenReturn(List.of(running));

        assertThatThrownBy(() -> service.confirm(user, REQ, "CODING_PR", null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("编码尚未完成");
        verify(taskService, never()).approve(any(), any(), any());
    }

    @Test
    void confirmTestMovesRequirementToAcceptance() {
        requirement.setStatus("测试中");
        CodingTask done = new CodingTask();
        done.setId("t1");
        done.setTaskType("IMPLEMENT");
        done.setStatus("COMPLETED");
        when(codingTaskMapper.selectList(any())).thenReturn(List.of(done));

        var result = service.confirm(user, REQ, "TEST", null);

        assertThat(requirement.getStatus()).isEqualTo("待验收");
        verify(requirementMapper).updateById(requirement);
        assertThat(result.notices()).anyMatch(item -> item.contains("验收"));
    }

    private Answer<Object> advance(String status) {
        return inv -> {
            requirement.setStatus(status);
            return null;
        };
    }

    private RequirementDetailView detail() {
        RequirementView view = new RequirementView(
                REQ,
                "REQ-DEMO-1",
                "人事管理系统",
                requirement.getStatus(),
                "MEDIUM",
                PROJECT,
                "演示",
                "u1",
                "u1",
                requirement.getSceneKey(),
                "需求正文",
                !"待分析".equals(requirement.getStatus()),
                0,
                0);
        return new RequirementDetailView(view, "需求正文", false, null, List.of("实现页面"), List.of(), bundle());
    }

    private LifecycleBundle bundle() {
        return new LifecycleBundle(List.of(), List.of(), List.of(), List.of(), List.of(), null);
    }

    private static DocumentView document(String body) {
        return new DocumentView("d1", "DESIGN", "设计文档", body, 1, true, false, "u1", null, null);
    }

    private static TaskView taskView(String code, String status) {
        return new TaskView(
                "t1",
                code,
                REQ,
                "REQ-DEMO-1",
                PROJECT,
                "演示",
                "实现页面",
                "desc",
                "IMPLEMENT",
                "MEDIUM",
                status,
                "fp/REQ-DEMO-1",
                "prov-1",
                "model-1",
                "tool-1",
                "u1",
                "u1",
                null,
                null,
                1);
    }

    private static Requirement requirement(String status, String sceneKey) {
        Requirement requirement = new Requirement();
        requirement.setId(REQ);
        requirement.setProjectId(PROJECT);
        requirement.setCode("REQ-DEMO-1");
        requirement.setTitle("人事管理系统");
        requirement.setDescription("需求正文");
        requirement.setStatus(status);
        requirement.setPriority("MEDIUM");
        requirement.setSceneKey(sceneKey);
        requirement.setOwnerId("u1");
        requirement.setCreatedBy("u1");
        return requirement;
    }

    private static SceneView scene() {
        return new SceneView(
                "s1",
                PROJECT,
                "FEATURE",
                "新功能",
                true,
                "repo-1",
                "demo",
                "demo",
                "fp/{requirementCode}",
                "fp/REQ-DEMO-1",
                "main",
                "tool-1",
                "prov-1",
                "model-1",
                SceneCatalog.FEATURE_KEYS,
                0);
    }
}
