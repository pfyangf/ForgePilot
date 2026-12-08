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
import com.forgepilot.project.domain.ArtifactGenerationJob;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.domain.Requirement;
import com.forgepilot.project.lifecycle.RequirementLifecycleService;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.DocumentView;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.LifecycleBundle;
import com.forgepilot.project.asset.AssetLibraryService;
import com.forgepilot.project.domain.RequirementArtifact;
import com.forgepilot.project.persistence.AnalysisDraftMapper;
import com.forgepilot.project.persistence.ArtifactGenerationJobMapper;
import com.forgepilot.project.persistence.DefectMapper;
import com.forgepilot.project.persistence.RequirementArtifactMapper;
import com.forgepilot.project.persistence.RequirementArtifactMessageMapper;
import com.forgepilot.project.persistence.RequirementMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.project.service.RequirementService;
import com.forgepilot.project.service.RequirementService.RequirementDetailView;
import com.forgepilot.project.service.RequirementService.RequirementView;
import com.forgepilot.project.web.ConfirmAnalysisRequest;
import com.forgepilot.project.web.ConfirmArtifactRequest;
import com.forgepilot.project.web.ReviseArtifactRequest;
import com.forgepilot.project.web.ReviewDecisionRequest;
import com.forgepilot.project.web.SaveDocumentRequest;
import com.forgepilot.system.activity.ActivityLogRecorder;
import com.forgepilot.system.auth.AuthService;
import com.forgepilot.system.auth.AuthUser;
import com.forgepilot.system.service.AiDraftService;
import com.forgepilot.system.service.AiDraftService.DraftView;
import com.forgepilot.system.service.GuidanceService;
import com.forgepilot.system.service.GuidanceService.EffectiveItem;
import com.forgepilot.system.web.GenerateDraftRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.core.task.TaskExecutor;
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
    private final RequirementArtifactMapper requirementArtifactMapper = mock(RequirementArtifactMapper.class);
    private final RequirementArtifactMessageMapper requirementArtifactMessageMapper = mock(RequirementArtifactMessageMapper.class);
    private final AssetLibraryService assetLibraryService = mock(AssetLibraryService.class);
    private final ArtifactGenerationJobMapper artifactGenerationJobMapper = mock(ArtifactGenerationJobMapper.class);
    private final AuthService authService = mock(AuthService.class);
    private final TaskExecutor artifactGenerationExecutor = mock(TaskExecutor.class);
    private final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    private final List<RequirementArtifact> artifacts = new ArrayList<>();
    private final List<ArtifactGenerationJob> jobs = new ArrayList<>();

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
                requirementArtifactMapper,
                requirementArtifactMessageMapper,
                assetLibraryService,
                artifactGenerationJobMapper,
                authService,
                artifactGenerationExecutor,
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
        when(guidanceService.applicableConventions(eq("t1"), eq(PROJECT), any()))
                .thenAnswer(inv -> {
                    String key = inv.getArgument(2);
                    if ("REQUIREMENT".equals(key) || "DEFECT".equals(key) || key == null) {
                        return List.of(
                                new EffectiveItem(
                                        "PLATFORM",
                                        "需求说明规约",
                                        "应写清背景与目标",
                                        "g-req",
                                        "CONVENTION",
                                        "REQUIREMENT"),
                                new EffectiveItem(
                                        "PLATFORM",
                                        "确认或编辑与正文边界",
                                        "须确认或编辑后再进入下一环节",
                                        "g-global",
                                        "CONVENTION",
                                        "GLOBAL"));
                    }
                    if ("CODING_PR".equals(key) || "FIX_PR".equals(key)) {
                        return List.of(
                                new EffectiveItem("PLATFORM", "提交说明", "平台要求写明动机", "g1", "CONVENTION", "ENGINEERING"),
                                new EffectiveItem("TENANT", "提交说明", "公司要求带工单号", "g2", "CONVENTION", "ENGINEERING"));
                    }
                    return List.of(
                            new EffectiveItem(
                                    "PLATFORM",
                                    "确认或编辑与正文边界",
                                    "须确认或编辑后再进入下一环节",
                                    "g-global",
                                    "CONVENTION",
                                    "GLOBAL"));
                });
        when(sceneConfigService.requireEnabled(eq(project), any())).thenReturn(scene());
        when(requirementService.get(eq(user), eq(REQ))).thenAnswer(inv -> detail());
        when(lifecycleService.bundle(REQ)).thenReturn(bundle());
        when(codingTaskMapper.selectList(any())).thenReturn(List.of());
        when(defectMapper.selectList(any())).thenReturn(List.of());
        when(mergeRequestMapper.selectList(any())).thenReturn(List.of());
        when(verificationRunMapper.selectList(any())).thenReturn(List.of());
        when(analysisDraftMapper.selectList(any())).thenReturn(List.of());
        when(assetLibraryService.listItems(any(), any())).thenReturn(List.of());
        when(assetLibraryService.digest(any())).thenReturn("素材库当前没有可用条目。请使用苹果科技白+蓝令牌。");
        when(requirementArtifactMapper.selectList(any())).thenAnswer(inv -> List.copyOf(artifacts));
        when(requirementArtifactMapper.insert(any(RequirementArtifact.class))).thenAnswer(inv -> {
            artifacts.add(inv.getArgument(0));
            return 1;
        });
        when(requirementArtifactMapper.updateById(any(RequirementArtifact.class))).thenReturn(1);
        when(requirementArtifactMessageMapper.selectList(any())).thenReturn(List.of());
        when(requirementArtifactMessageMapper.insert(any(com.forgepilot.project.domain.RequirementArtifactMessage.class))).thenReturn(1);
        when(authService.requireUser("u1")).thenReturn(user);
        when(artifactGenerationJobMapper.selectList(any())).thenAnswer(inv -> List.copyOf(jobs));
        when(artifactGenerationJobMapper.selectById(any())).thenAnswer(inv -> jobs.stream()
                .filter(item -> inv.getArgument(0).equals(item.getId()))
                .findFirst()
                .orElse(null));
        when(artifactGenerationJobMapper.insert(any(ArtifactGenerationJob.class))).thenAnswer(inv -> {
            jobs.add(inv.getArgument(0));
            return 1;
        });
        when(artifactGenerationJobMapper.updateById(any(ArtifactGenerationJob.class))).thenReturn(1);
    }

    @Test
    void confirmRequirementReturnsBeforeGeneratingAndThenAdvancesOnSuccess() {
        when(requirementService.confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class)))
                .thenAnswer(advance("待需求评审"));
        when(lifecycleService.reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("设计中"));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenReturn(new DraftView(
                        "PROTOTYPE_HTML",
                        "<!DOCTYPE html><html><body><h1>人事原型</h1><button>进入系统</button></body></html>",
                        "prov-1",
                        "model-1"));

        var result = service.confirm(user, REQ, "REQUIREMENT", new ConfirmArtifactRequest("需求说明", "需求正文", null, List.of("实现页面"), null, null, null));

        verify(requirementService).confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class));
        verify(lifecycleService, never()).reviewRequirement(any(), any(), any());
        verify(aiDraftService, never()).generate(any(), any());
        verify(lifecycleService, never()).saveDesignDocument(any(), any(), any());
        verify(taskService, never()).create(any(), any(), any());
        assertThat(result.notices()).anyMatch(item -> item.contains("后台生成") && item.contains("原型图"));
        assertThat(result.board().currentArtifactKey()).isEqualTo("REQUIREMENT");
        assertThat(result.board().generation()).isNotNull();
        assertThat(result.board().generation().status()).isEqualTo("PENDING");
        assertThat(result.board().generation().toArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(artifacts).isEmpty();
        assertThat(jobs).hasSize(1);

        assertThatThrownBy(() -> service.confirm(
                        user, REQ, "REQUIREMENT", new ConfirmArtifactRequest("需求说明", "需求正文", null, null, null, null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("正在生成");

        service.processJob(jobs.get(0).getId());

        verify(lifecycleService).reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class));
        verify(aiDraftService).generate(eq(user), any(GenerateDraftRequest.class));
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(board.generation()).isNull();
        assertThat(artifacts).isNotEmpty();
        assertThat(artifacts.get(0).getBody()).contains("<!DOCTYPE html>");
        assertThat(jobs.get(0).getStatus()).isEqualTo("SUCCEEDED");
    }

    @Test
    void confirmRequirementFallsBackToClickablePrototypeWhenModelFails() {
        when(requirementService.confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class)))
                .thenAnswer(advance("待需求评审"));
        when(lifecycleService.reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("设计中"));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型接口返回 HTTP 401：Invalid API key"));

        requirement.setDescription("增加一个输入框输入一个数字 输入完展示到这个数字的乘法表");
        var result = service.confirm(
                user,
                REQ,
                "REQUIREMENT",
                new ConfirmArtifactRequest("需求说明", requirement.getDescription(), null, List.of("实现页面"), null, null, null));

        assertThat(result.board().currentArtifactKey()).isEqualTo("REQUIREMENT");
        service.processJob(jobs.get(0).getId());

        verify(lifecycleService).reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class));
        verify(lifecycleService, never()).saveDesignDocument(any(), any(), any());
        verify(taskService, never()).create(any(), any(), any());
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(requirement.getStatus()).isEqualTo("设计中");
        assertThat(board.generation()).isNull();
        assertThat(jobs.get(0).getStatus()).isEqualTo("SUCCEEDED");
        assertThat(artifacts).isNotEmpty();
        assertThat(artifacts.get(0).getSource()).isEqualTo("FALLBACK");
        assertThat(artifacts.get(0).getBody()).contains("id=\"run\"").doesNotContain("...board...");
        assertThat(board.current().workbench().fallback()).isTrue();
    }

    @Test
    void confirmRequirementRejectsDocumentLikePrototypeAndFallsBackToPlayableBoard() {
        when(requirementService.confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class)))
                .thenAnswer(advance("待需求评审"));
        when(lifecycleService.reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("设计中"));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenReturn(new DraftView(
                        "PROTOTYPE_HTML",
                        "<!DOCTYPE html><html><body><h1>五子棋对战</h1><p>15 × 15本地双人同屏黑棋先行</p><p>规则说明：……</p><p>...board...</p></body></html>",
                        "prov-1",
                        "model-1"));
        requirement.setTitle("五子棋对战");
        requirement.setDescription("本地双人同屏对战，黑棋先行。");

        var result = service.confirm(
                user,
                REQ,
                "REQUIREMENT",
                new ConfirmArtifactRequest("需求说明", requirement.getDescription(), null, List.of("实现页面"), null, null, null));
        assertThat(result.board().currentArtifactKey()).isEqualTo("REQUIREMENT");
        assertThat(artifacts).isEmpty();

        service.processJob(jobs.get(0).getId());

        verify(lifecycleService).reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class));
        verify(taskService, never()).create(any(), any(), any());
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(requirement.getStatus()).isEqualTo("设计中");
        assertThat(board.generation()).isNull();
        assertThat(jobs.get(0).getStatus()).isEqualTo("SUCCEEDED");
        assertThat(artifacts).hasSize(1);
        assertThat(artifacts.get(0).getSource()).isEqualTo("FALLBACK");
        assertThat(artifacts.get(0).getBody())
                .contains("id=\"board\"")
                .contains("data-row=\"14\"")
                .doesNotContain("...board...");
        assertThat(artifacts.get(0).getBody().split("class=\"cell\"", -1).length - 1).isEqualTo(225);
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
                .contains("文档引用")
                .contains("[平台] 提交说明")
                .contains("[公司] 提交说明")
                .contains("## 验收标准")
                .contains("本地整理的草稿")
                .doesNotContain("平台要求写明动机")
                .doesNotContain("公司要求带工单号")
                .doesNotContain("web 不直接访问支付库");
        assertThat(body.length()).isGreaterThan(req.getDescription().length() * 3);
    }

    @Test
    void boardExposesScopedDocumentReferencesWithoutInliningConventionBodies() {
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("REQUIREMENT");
        assertThat(board.documentReferences())
                .extracting(ArtifactFlowService.DocumentReference::id)
                .containsExactly("g-req", "g-global");
        assertThat(board.documentReferences())
                .extracting(ArtifactFlowService.DocumentReference::scope, ArtifactFlowService.DocumentReference::title)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("PLATFORM", "需求说明规约"),
                        org.assertj.core.groups.Tuple.tuple("PLATFORM", "确认或编辑与正文边界"));
        assertThat(board.documentReferences())
                .extracting(ArtifactFlowService.DocumentReference::effectiveNode)
                .containsExactly("REQUIREMENT", "GLOBAL");
        assertThat(board.documentReferences())
                .extracting(ArtifactFlowService.DocumentReference::body)
                .containsExactly("应写清背景与目标", "须确认或编辑后再进入下一环节");
        assertThat(board.documentReferences())
                .noneMatch(item -> "提交说明".equals(item.title()))
                .noneMatch(item -> item.body() != null && item.body().contains("支付库"));
        org.mockito.Mockito.verify(guidanceService).applicableConventions("t1", PROJECT, "REQUIREMENT");
    }

    @Test
    void confirmDesignReturnsBeforeStartingCodingThenStartsInBackground() {
        requirement.setStatus("设计中");
        when(lifecycleService.bundle(REQ)).thenReturn(bundleWithDesign("设计正文"));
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

        verify(lifecycleService, never()).submitDesignReview(any(), any());
        verify(lifecycleService, never()).reviewDesignDocument(any(), any(), any());
        verify(taskService, never()).create(any(), any(), any());
        verify(taskSessionService, never()).start(any(), any(), any());
        assertThat(result.startedTaskId()).isNull();
        assertThat(result.board().currentArtifactKey()).isEqualTo("DESIGN");
        assertThat(result.board().generation().status()).isEqualTo("PENDING");
        assertThat(result.notices()).anyMatch(item -> item.contains("后台") && item.contains("编码"));

        service.processJob(jobs.get(0).getId());

        verify(lifecycleService).reviewDesignDocument(eq(user), eq(REQ), any(ReviewDecisionRequest.class));
        verify(taskService).create(eq(user), eq(REQ), any(CreateTaskRequest.class));
        verify(taskSessionService).start(eq(user), eq("t1"), any(TaskActionRequest.class));
        assertThat(jobs.get(0).getStatus()).isEqualTo("SUCCEEDED");
    }

    @Test
    void confirmDesignStartFailureStaysOnDesignAndKeepsRequirementOutOfCoding() {
        requirement.setStatus("设计中");
        when(lifecycleService.bundle(REQ)).thenReturn(bundleWithDesign("设计正文"));
        when(lifecycleService.saveDesignDocument(eq(user), eq(REQ), any(SaveDocumentRequest.class)))
                .thenReturn(document("设计正文"));
        when(lifecycleService.submitDesignReview(eq(user), eq(REQ))).thenAnswer(advance("待设计评审"));
        when(lifecycleService.reviewDesignDocument(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("待开发"));
        TaskView created = taskView("TASK-1", "PENDING");
        when(taskService.create(eq(user), eq(REQ), any(CreateTaskRequest.class))).thenReturn(created);
        when(taskSessionService.start(eq(user), eq("t1"), any(TaskActionRequest.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY, "执行面暂时不可用"));

        service.confirm(user, REQ, "DESIGN", new ConfirmArtifactRequest("设计文档", "设计正文", "确认", null, null, null, null));
        service.processJob(jobs.get(0).getId());

        verify(taskService).cancel(eq(user), eq("t1"), any(TaskActionRequest.class));
        assertThat(requirement.getStatus()).isEqualTo("设计中");
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("DESIGN");
        assertThat(board.generation().status()).isEqualTo("FAILED");
        assertThat(board.generation().error()).contains("执行面暂时不可用");
        assertThat(board.current().confirmLabel()).contains("重试启动编码");
    }

    @Test
    void confirmPrototypeQueuesVisualDesignAndDoesNotStartCoding() {
        requirement.setStatus("设计中");
        RequirementArtifact proto = new RequirementArtifact();
        proto.setId("a1");
        proto.setRequirementId(REQ);
        proto.setArtifactKey("PROTOTYPE");
        proto.setVersionNo(1);
        proto.setBody("<!DOCTYPE html><html><body><h1>已确认原型</h1></body></html>");
        proto.setContentType("text/html");
        proto.setCurrentFlag(true);
        proto.setSource("MODEL");
        artifacts.add(proto);
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenReturn(new DraftView("VISUAL_DESIGN", "<!DOCTYPE html><html><body><h1>高保真设计稿</h1></body></html>", "prov-1", "model-1"));

        var result = service.confirm(
                user,
                REQ,
                "PROTOTYPE",
                new ConfirmArtifactRequest("原型图", proto.getBody(), "确认", null, null, null, null));

        verify(taskService, never()).create(any(), any(), any());
        verify(lifecycleService, never()).saveDesignDocument(any(), any(), any());
        verify(aiDraftService, never()).generate(any(), any());
        assertThat(result.startedTaskId()).isNull();
        assertThat(result.notices()).anyMatch(item -> item.contains("设计稿") && item.contains("不会开始编码"));
        assertThat(result.board().currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(result.board().generation().status()).isEqualTo("PENDING");
        assertThat(artifacts.stream().anyMatch(item -> "VISUAL_DESIGN".equals(item.getArtifactKey()))).isFalse();

        service.processJob(jobs.get(0).getId());

        verify(taskService, never()).create(any(), any(), any());
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("VISUAL_DESIGN");
        assertThat(artifacts.stream().anyMatch(item -> "VISUAL_DESIGN".equals(item.getArtifactKey()))).isTrue();
        RequirementArtifact visual = artifacts.stream()
                .filter(item -> "VISUAL_DESIGN".equals(item.getArtifactKey()))
                .reduce((a, b) -> b)
                .orElseThrow();
        assertThat(visual.getContentType()).isEqualTo("text/html");
        assertThat(visual.getBody()).contains("<!DOCTYPE html>");
        assertThat(board.current().contentType()).isEqualTo("text/html");
        assertThat(board.current().workbench()).isNotNull();
    }

    @Test
    void existingDesignWithoutPrototypeStaysOnDesignDocument() {
        requirement.setStatus("设计中");
        when(lifecycleService.bundle(REQ)).thenReturn(bundleWithDesign("已有薄设计"));
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("DESIGN");
        assertThat(board.current().body()).contains("已有薄设计");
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


    @Test
    void regeneratePrototypeQueuesNewVersionWithoutAdvancingPipeline() {
        requirement.setStatus("设计中");
        artifacts.add(prototype(1, "<!DOCTYPE html><html><body><h1>旧稿</h1><button>开始</button></body></html>"));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenReturn(new DraftView(
                        "PROTOTYPE_HTML",
                        "<!DOCTYPE html><html><body><h1>新版棋盘</h1><button>重开</button><div class=\"board\"></div></body></html>",
                        "prov-1",
                        "model-1"));

        var result = service.regenerate(user, REQ, "PROTOTYPE");

        verify(aiDraftService, never()).generate(any(), any());
        verify(taskService, never()).create(any(), any(), any());
        assertThat(result.board().currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(result.board().generation().status()).isEqualTo("PENDING");
        assertThat(result.board().generation().jobType()).isEqualTo("REGENERATE");
        assertThat(result.notices()).anyMatch(item -> item.contains("重新生成") && item.contains("不会进入下一环节"));
        assertThat(artifacts).hasSize(1);
        assertThat(requirement.getStatus()).isEqualTo("设计中");

        service.processJob(jobs.get(0).getId());

        verify(taskService, never()).create(any(), any(), any());
        verify(lifecycleService, never()).saveDesignDocument(any(), any(), any());
        assertThat(requirement.getStatus()).isEqualTo("设计中");
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(board.generation()).isNull();
        assertThat(board.current().confirmLabel()).contains("确认原型图");
        assertThat(artifacts).hasSize(2);
        assertThat(artifacts.stream().filter(item -> Boolean.TRUE.equals(item.getCurrentFlag())).findFirst())
                .get()
                .extracting(RequirementArtifact::getVersionNo, RequirementArtifact::getBody)
                .containsExactly(2, artifacts.stream().filter(item -> Integer.valueOf(2).equals(item.getVersionNo())).findFirst().orElseThrow().getBody());
        assertThat(board.current().workbench().currentVersionNo()).isEqualTo(2);
        assertThat(board.current().body()).contains("新版棋盘");
        assertThat(artifacts.stream().anyMatch(item -> item.getBody() != null && item.getBody().contains("旧稿"))).isTrue();
    }

    @Test
    void regeneratePrototypeKeepsCurrentVersionWhenModelReturns429() {
        requirement.setStatus("设计中");
        String original = "<!DOCTYPE html><html><body><h1>原稿</h1><button>开始</button></body></html>";
        artifacts.add(prototype(1, original));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "模型接口返回 HTTP 429：{\"error\":{\"code\":\"free_rate_limited\",\"message\":\"Free model capacity is limited right now. Retry shortly, or add credits for higher, more stable limits: https://www.orcarouter.ai/console\"}}"));

        service.regenerate(user, REQ, "PROTOTYPE");
        service.processJob(jobs.get(0).getId());

        verify(taskService, never()).create(any(), any(), any());
        assertThat(requirement.getStatus()).isEqualTo("设计中");
        assertThat(artifacts).hasSize(1);
        assertThat(artifacts.get(0).getBody()).isEqualTo(original);
        assertThat(Boolean.TRUE.equals(artifacts.get(0).getCurrentFlag())).isTrue();
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(board.generation().status()).isEqualTo("FAILED");
        assertThat(board.generation().jobType()).isEqualTo("REGENERATE");
        assertThat(board.generation().error())
                .contains("当前免费模型额度已满")
                .contains("https://www.orcarouter.ai/console")
                .doesNotContain("free_rate_limited")
                .doesNotContain("{\"error\"");
        assertThat(board.generation().message()).contains("已保留当前画布");
        assertThat(board.current().confirmLabel()).contains("确认原型图").doesNotContain("重试生成原型图");
    }

    @Test
    void revisePrototypeKeepsDraftAndSanitizes429() {
        requirement.setStatus("设计中");
        String original = "<!DOCTYPE html><html><body><h1>原稿</h1><button>开始</button></body></html>";
        artifacts.add(prototype(1, original));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "模型接口返回 HTTP 429：{\"error\":{\"code\":\"free_rate_limited\",\"message\":\"Free model capacity is limited right now. Add credits: https://www.orcarouter.ai/console\"}}"));

        var result = service.revise(user, REQ, "PROTOTYPE", new ReviseArtifactRequest("把棋盘画清楚", original));

        assertThat(artifacts).hasSize(1);
        assertThat(artifacts.get(0).getBody()).isEqualTo(original);
        assertThat(result.notices().get(0))
                .contains("未能按意见重新生成")
                .contains("已保留原稿")
                .contains("当前免费模型额度已满")
                .contains("https://www.orcarouter.ai/console")
                .doesNotContain("free_rate_limited")
                .doesNotContain("{\"error\"");
        assertThat(result.board().currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(requirement.getStatus()).isEqualTo("设计中");
    }

    @Test
    void regenerateReplacesUnusableCanvasWithFallbackOn429() {
        requirement.setStatus("设计中");
        requirement.setTitle("五子棋对战");
        requirement.setDescription("15×15 本地双人同屏，黑棋先行。");
        artifacts.add(prototype(1, "<!DOCTYPE html><html><body><h1>五子棋对战</h1><p>对局规则</p><p>...board...</p></body></html>"));
        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class)))
                .thenThrow(new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "模型接口返回 HTTP 429：{\"error\":{\"code\":\"free_rate_limited\",\"message\":\"Free model capacity is limited right now. Retry shortly, or add credits for higher, more stable limits: https://www.orcarouter.ai/console\"}}"));

        service.regenerate(user, REQ, "PROTOTYPE");
        service.processJob(jobs.get(0).getId());

        verify(taskService, never()).create(any(), any(), any());
        assertThat(requirement.getStatus()).isEqualTo("设计中");
        assertThat(jobs.get(0).getStatus()).isEqualTo("SUCCEEDED");
        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("PROTOTYPE");
        assertThat(board.generation()).isNull();
        assertThat(artifacts).hasSize(2);
        assertThat(board.current().workbench().currentVersionNo()).isEqualTo(2);
        assertThat(board.current().body())
                .contains("id=\"board\"")
                .contains("data-row=\"14\"")
                .doesNotContain("...board...");
        assertThat(board.current().body().split("class=\"cell\"", -1).length - 1).isEqualTo(225);
        assertThat(board.current().workbench().fallback()).isTrue();
        assertThat(artifacts.stream().anyMatch(item -> item.getBody() != null && item.getBody().contains("...board..."))).isTrue();
    }

        void regeneratePrototypeIsRejectedAfterLeavingDesigner() {
        requirement.setStatus("设计中");
        RequirementArtifact proto = prototype(1, "<!DOCTYPE html><html><body><h1>已确认</h1><button>开始</button></body></html>");
        proto.setConfirmedAt(java.time.Instant.now());
        artifacts.add(proto);
        when(lifecycleService.bundle(REQ)).thenReturn(bundleWithDesign("已有设计文档"));

        assertThatThrownBy(() -> service.regenerate(user, REQ, "PROTOTYPE"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("不会把需求退回");
        assertThat(jobs).isEmpty();
        verify(aiDraftService, never()).generate(any(), any());
    }

    @Test
    void stalePendingJobIsFailedAndBoardStaysOnCurrentNode() {
        requirement.setStatus("待需求评审");
        jobs.add(pendingJob(Instant.now().minus(Duration.ofMinutes(16))));

        assertThat(service.failStaleRunningJobs(Duration.ofMinutes(15))).isEqualTo(1);
        assertThat(jobs.get(0).getStatus()).isEqualTo("FAILED");
        assertThat(jobs.get(0).getErrorMessage()).contains("生成超时").contains("15 分钟");

        var board = service.board(user, REQ);
        assertThat(board.currentArtifactKey()).isEqualTo("REQUIREMENT");
        assertThat(board.generation()).isNotNull();
        assertThat(board.generation().status()).isEqualTo("FAILED");
        assertThat(board.generation().message()).contains("生成超时");
        assertThat(board.generation().timeoutAt()).isNotNull();
        assertThat(requirement.getStatus()).isEqualTo("待需求评审");
    }

    @Test
    void staleRunningJobIsFailedFromStartedAt() {
        ArtifactGenerationJob job = pendingJob(Instant.now().minus(Duration.ofMinutes(2)));
        job.setStatus(ArtifactGenerationJob.RUNNING);
        job.setStartedAt(Instant.now().minus(Duration.ofMinutes(16)));
        job.setHeartbeatAt(job.getStartedAt());
        jobs.add(job);

        assertThat(service.failStaleRunningJobs(Duration.ofMinutes(15))).isEqualTo(1);
        assertThat(job.getStatus()).isEqualTo("FAILED");
        assertThat(job.getErrorMessage()).contains("生成超时");
    }

    @Test
    void freshJobsAreNotExpired() {
        ArtifactGenerationJob pending = pendingJob(Instant.now().minus(Duration.ofMinutes(2)));
        ArtifactGenerationJob running = pendingJob(Instant.now().minus(Duration.ofMinutes(20)));
        running.setId("job-running");
        running.setStatus(ArtifactGenerationJob.RUNNING);
        running.setStartedAt(Instant.now().minus(Duration.ofMinutes(3)));
        running.setHeartbeatAt(running.getStartedAt());
        jobs.add(pending);
        jobs.add(running);

        assertThat(service.failStaleRunningJobs(Duration.ofMinutes(15))).isZero();
        assertThat(pending.getStatus()).isEqualTo("PENDING");
        assertThat(running.getStatus()).isEqualTo("RUNNING");
    }

    @Test
    void boardExpiresStaleJobWithoutWaitingForWorker() {
        requirement.setStatus("待需求评审");
        jobs.add(pendingJob(Instant.now().minus(Duration.ofMinutes(16))));

        var board = service.board(user, REQ);
        assertThat(jobs.get(0).getStatus()).isEqualTo("FAILED");
        assertThat(board.generation().status()).isEqualTo("FAILED");
        assertThat(board.generation().error()).contains("生成超时");
        assertThat(board.currentArtifactKey()).isEqualTo("REQUIREMENT");
        assertThat(requirement.getStatus()).isEqualTo("待需求评审");
    }

    @Test
    void processJobDoesNotPersistAfterTimeoutFailure() {
        when(requirementService.confirmAnalysis(eq(user), eq(REQ), any(ConfirmAnalysisRequest.class)))
                .thenAnswer(advance("待需求评审"));
        when(lifecycleService.reviewRequirement(eq(user), eq(REQ), any(ReviewDecisionRequest.class)))
                .thenAnswer(advance("设计中"));
        var result = service.confirm(
                user, REQ, "REQUIREMENT", new ConfirmArtifactRequest("需求说明", "需求正文", null, List.of("实现页面"), null, null, null));
        assertThat(result.board().generation().status()).isEqualTo("PENDING");

        when(aiDraftService.generate(eq(user), any(GenerateDraftRequest.class))).thenAnswer(inv -> {
            ArtifactGenerationJob job = jobs.get(0);
            job.setStatus(ArtifactGenerationJob.FAILED);
            job.setErrorMessage("生成超时（超过 15 分钟仍未完成）");
            job.setFinishedAt(Instant.now());
            return new DraftView(
                    "PROTOTYPE_HTML",
                    "<!DOCTYPE html><html><body><h1>迟到的结果</h1><button>进入</button></body></html>",
                    "prov-1",
                    "model-1");
        });

        service.processJob(jobs.get(0).getId());

        assertThat(jobs.get(0).getStatus()).isEqualTo("FAILED");
        assertThat(artifacts).isEmpty();
        assertThat(service.board(user, REQ).currentArtifactKey()).isEqualTo("REQUIREMENT");
        verify(lifecycleService, never()).reviewRequirement(any(), any(), any());
    }

    private static ArtifactGenerationJob pendingJob(Instant createdAt) {
        ArtifactGenerationJob job = new ArtifactGenerationJob();
        job.setId("job-stale");
        job.setRequirementId(REQ);
        job.setFromArtifactKey("REQUIREMENT");
        job.setToArtifactKey("PROTOTYPE");
        job.setJobType(ArtifactGenerationJob.GENERATE_NEXT);
        job.setStatus(ArtifactGenerationJob.PENDING);
        job.setRequestedBy("u1");
        job.setCreatedAt(createdAt);
        return job;
    }

    private static RequirementArtifact prototype(int version, String html) {
        RequirementArtifact proto = new RequirementArtifact();
        proto.setId("a" + version);
        proto.setRequirementId(REQ);
        proto.setArtifactKey("PROTOTYPE");
        proto.setVersionNo(version);
        proto.setBody(html);
        proto.setContentType("text/html");
        proto.setCurrentFlag(true);
        proto.setSource("MODEL");
        return proto;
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
        return new RequirementDetailView(view, "需求正文", false, null, List.of("实现页面"), List.of(), lifecycleService.bundle(REQ));
    }

    private LifecycleBundle bundle() {
        return new LifecycleBundle(List.of(), List.of(), List.of(), List.of(), List.of(), null);
    }

    private LifecycleBundle bundleWithDesign(String body) {
        return new LifecycleBundle(List.of(), List.of(document(body)), List.of(), List.of(), List.of(), null);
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
    @Test
    void boardUsesRequirementSnapshotKeysWithoutUi() {
        requirement.setStatus("待分析");
        requirement.setArtifactKeys(
                "[\"REQUIREMENT\",\"DESIGN\",\"CODING_PR\",\"TEST\",\"ACCEPTANCE\",\"RELEASE\"]");
        var board = service.board(user, REQ);
        assertThat(board.scene().artifactKeys())
                .doesNotContain("PROTOTYPE", "VISUAL_DESIGN")
                .contains("DESIGN");
        assertThat(board.current().confirmLabel()).contains("设计文档");
    }

    @Test
    void fallbackVisualDesignProducesHtmlFromPrototype() {
        Requirement req = new Requirement();
        req.setTitle("五子棋");
        String html = ArtifactFlowService.fallbackVisualDesign(
                req,
                "<!DOCTYPE html><html><head></head><body><div id=\"main\">原型</div></body></html>",
                List.of(),
                "timeout");
        assertThat(html).contains("<!DOCTYPE html>");
        assertThat(html).contains("fp-visual-states");
        assertThat(html).doesNotContain("# 设计稿");
    }

}
