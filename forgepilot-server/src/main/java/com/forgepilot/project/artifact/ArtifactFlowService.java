package com.forgepilot.project.artifact;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forgepilot.delivery.domain.MergeRequestRecord;
import com.forgepilot.delivery.domain.VerificationRun;
import com.forgepilot.delivery.persistence.MergeRequestMapper;
import com.forgepilot.delivery.persistence.VerificationRunMapper;
import com.forgepilot.execution.domain.CodingTask;
import com.forgepilot.execution.persistence.CodingTaskMapper;
import com.forgepilot.execution.service.TaskService;
import com.forgepilot.execution.service.TaskService.TaskView;
import com.forgepilot.execution.service.TaskSessionService;
import com.forgepilot.execution.web.CreateTaskRequest;
import com.forgepilot.execution.web.RepoCheckoutBinding;
import com.forgepilot.execution.web.TaskActionRequest;
import com.forgepilot.project.artifact.SceneConfigService.SceneView;
import com.forgepilot.project.domain.AnalysisDraft;
import com.forgepilot.project.domain.Defect;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.domain.Requirement;
import com.forgepilot.project.lifecycle.RequirementLifecycleService;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.DocumentView;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.ReleasePlanView;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.ReleaseRepoPlan;
import com.forgepilot.project.lifecycle.RequirementStatusMachine;
import com.forgepilot.project.persistence.AnalysisDraftMapper;
import com.forgepilot.project.persistence.DefectMapper;
import com.forgepilot.project.persistence.RequirementMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.project.service.RequirementService;
import com.forgepilot.project.service.RequirementService.RequirementDetailView;
import com.forgepilot.project.web.AcceptRequirementRequest;
import com.forgepilot.project.web.ConfirmAnalysisRequest;
import com.forgepilot.project.web.ConfirmArtifactRequest;
import com.forgepilot.project.web.CreateDefectRequest;
import com.forgepilot.project.web.CreateReleaseRequest;
import com.forgepilot.project.web.CreateReleaseRequest.ReleaseTargetRequest;
import com.forgepilot.project.web.ReviseArtifactRequest;
import com.forgepilot.project.web.ReviewDecisionRequest;
import com.forgepilot.project.web.SaveArtifactRequest;
import com.forgepilot.project.web.SaveDocumentRequest;
import com.forgepilot.system.activity.ActivityLogRecorder;
import com.forgepilot.system.auth.AuthUser;
import com.forgepilot.system.service.AiDraftService;
import com.forgepilot.system.web.GenerateDraftRequest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ArtifactFlowService {

    private final RequirementMapper requirementMapper;
    private final AnalysisDraftMapper analysisDraftMapper;
    private final DefectMapper defectMapper;
    private final MergeRequestMapper mergeRequestMapper;
    private final CodingTaskMapper codingTaskMapper;
    private final VerificationRunMapper verificationRunMapper;
    private final ProjectAccess projectAccess;
    private final RequirementService requirementService;
    private final RequirementLifecycleService lifecycleService;
    private final TaskService taskService;
    private final TaskSessionService taskSessionService;
    private final AiDraftService aiDraftService;
    private final SceneConfigService sceneConfigService;
    private final ActivityLogRecorder activityLogRecorder;
    private final TransactionTemplate transactionTemplate;

    public ArtifactFlowService(
            RequirementMapper requirementMapper,
            AnalysisDraftMapper analysisDraftMapper,
            DefectMapper defectMapper,
            MergeRequestMapper mergeRequestMapper,
            CodingTaskMapper codingTaskMapper,
            VerificationRunMapper verificationRunMapper,
            ProjectAccess projectAccess,
            RequirementService requirementService,
            RequirementLifecycleService lifecycleService,
            TaskService taskService,
            TaskSessionService taskSessionService,
            AiDraftService aiDraftService,
            SceneConfigService sceneConfigService,
            ActivityLogRecorder activityLogRecorder,
            PlatformTransactionManager transactionManager) {
        this.requirementMapper = requirementMapper;
        this.analysisDraftMapper = analysisDraftMapper;
        this.defectMapper = defectMapper;
        this.mergeRequestMapper = mergeRequestMapper;
        this.codingTaskMapper = codingTaskMapper;
        this.verificationRunMapper = verificationRunMapper;
        this.projectAccess = projectAccess;
        this.requirementService = requirementService;
        this.lifecycleService = lifecycleService;
        this.taskService = taskService;
        this.taskSessionService = taskSessionService;
        this.aiDraftService = aiDraftService;
        this.sceneConfigService = sceneConfigService;
        this.activityLogRecorder = activityLogRecorder;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public ArtifactBoardView board(AuthUser user, String requirementId) {
        RequirementDetailView detail = requirementService.get(user, requirementId);
        Requirement requirement = requireRequirement(requirementId);
        Project project = projectAccess.requireProjectMember(user, requirement.getProjectId());
        SceneView scene = sceneConfigService.requireEnabled(project, requirement.getSceneKey());
        return buildBoard(user, detail, requirement, project, scene, List.of(), null);
    }

    public ArtifactActionResult save(AuthUser user, String requirementId, String artifactKey, SaveArtifactRequest request) {
        Requirement requirement = requireVisible(user, requirementId);
        String key = normalizeKey(requirement, artifactKey);
        if (request != null && notBlank(request.body())) {
            if (SceneCatalog.isSpecKey(key)) {
                upsertDraft(user, requirement, request.body(), request.taskTitles());
            } else if (SceneCatalog.DESIGN.equals(key)) {
                lifecycleService.saveDesignDocument(
                        user,
                        requirementId,
                        new SaveDocumentRequest(
                                titleOr(request.title(), requirement.getTitle() + " 设计文档"), request.body()));
            }
        }
        recordAction(user, requirement, "ARTIFACT_SAVE", "保存生成物：" + SceneCatalog.label(key));
        return new ArtifactActionResult(board(user, requirementId), null, null, List.of("已保存你在原稿上的修改"));
    }

    public ArtifactActionResult revise(
            AuthUser user, String requirementId, String artifactKey, ReviseArtifactRequest request) {
        Requirement requirement = requireVisible(user, requirementId);
        String key = normalizeKey(requirement, artifactKey);
        String instruction = request == null ? "" : nullToEmpty(request.instruction()).trim();
        if (instruction.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先写一句修改意见");
        }
        String currentBody = notBlank(request == null ? null : request.body())
                ? request.body()
                : currentBody(requirement, key);
        String generated = generateText(user, requirement, key, instruction, currentBody);
        List<String> notices = new ArrayList<>();
        if (generated == null) {
            notices.add("未能按意见重新生成，已保留原稿。请检查项目是否已绑定模型，或改用直接编辑。");
            generated = currentBody;
        } else {
            notices.add("生成物已按意见更新，确认后进入下一环节");
        }
        persistGenerated(user, requirement, key, generated);
        recordAction(user, requirement, "ARTIFACT_REVISE", "按意见更新生成物：" + SceneCatalog.label(key));
        return new ArtifactActionResult(board(user, requirementId), null, null, notices);
    }

    public ArtifactActionResult generate(
            AuthUser user, String requirementId, String artifactKey, ReviseArtifactRequest request) {
        Requirement requirement = requireVisible(user, requirementId);
        String key = normalizeKey(requirement, artifactKey);
        String instruction = request != null && notBlank(request.instruction())
                ? request.instruction().trim()
                : defaultGenerateHint(key);
        String currentBody = currentBody(requirement, key);
        String generated = generateText(user, requirement, key, instruction, currentBody);
        List<String> notices = new ArrayList<>();
        if (generated == null) {
            if (!notBlank(currentBody)) {
                generated = fallbackSpec(requirement);
                persistGenerated(user, requirement, key, generated);
                notices.add("模型未能生成草稿，已根据你填写的描述整理一版需求说明，可直接改或确认。");
            } else {
                notices.add("未能自动生成，已保留当前稿。可直接编辑，或在下面输入修改意见。");
            }
        } else {
            persistGenerated(user, requirement, key, generated);
            notices.add("已按场景生成" + SceneCatalog.label(key) + "，请确认或修改。");
        }
        return new ArtifactActionResult(board(user, requirementId), null, null, notices);
    }

    public ArtifactActionResult confirm(
            AuthUser user, String requirementId, String artifactKey, ConfirmArtifactRequest request) {
        Requirement requirement = requireVisible(user, requirementId);
        String key = normalizeKey(requirement, artifactKey);
        String current = SceneCatalog.currentKey(
                requirement.getSceneKey(),
                requirement.getStatus(),
                hasWaitingApproval(requirementId),
                hasStatus(requirementId, "OPEN", "IN_FIX"),
                hasStatus(requirementId, "FIXED"));
        if (!key.equals(current) && !isLookbackConfirm(requirement, key)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "当前待确认的是「" + SceneCatalog.label(current) + "」，还不能确认这一步");
        }
        PendingStart pending = transactionTemplate.execute(status -> confirmInTransaction(user, requirementId, key, request));
        if (pending == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "确认没有返回结果");
        }
        List<String> notices = new ArrayList<>(pending.notices());
        String startedTaskId = null;
        String startedStatus = null;
        if (pending.taskIdToStart() != null) {
            try {
                var started = taskSessionService.start(
                        user,
                        pending.taskIdToStart(),
                        new TaskActionRequest("已按项目绑定的工具和仓库自动开工，不再单独创建任务或重新选择绑定"));
                startedTaskId = started.taskId();
                startedStatus = started.taskStatus();
                notices.add("已按项目绑定启动编码。");
            } catch (RuntimeException ex) {
                startedTaskId = pending.taskIdToStart();
                notices.add("任务已创建，但未能自动启动编码：" + messageOf(ex));
            }
        }
        ArtifactBoardView board = board(user, requirementId);
        return new ArtifactActionResult(board, startedTaskId, startedStatus, notices);
    }

    @Transactional
    PendingStart confirmInTransaction(
            AuthUser user, String requirementId, String key, ConfirmArtifactRequest request) {
        Requirement requirement = requireVisible(user, requirementId);
        List<String> notices = new ArrayList<>();
        if (SceneCatalog.isSpecKey(key)) {
            return confirmSpec(user, requirement, request, notices);
        }
        if (SceneCatalog.DESIGN.equals(key)) {
            return confirmDesign(user, requirement, request, notices);
        }
        if (SceneCatalog.isCodingKey(key)) {
            return confirmCoding(user, requirement, request, notices);
        }
        if (SceneCatalog.isTestKey(key)) {
            return confirmTest(user, requirement, request, notices);
        }
        if (SceneCatalog.ACCEPTANCE.equals(key)) {
            lifecycleService.accept(
                    user, requirement.getId(), new AcceptRequirementRequest(true, request == null ? null : request.comment()));
            notices.add("验收已通过，发布仍需再确认一次，不会自动合并。");
            return new PendingStart(null, notices);
        }
        if (SceneCatalog.RELEASE.equals(key)) {
            return confirmRelease(user, requirement, request, notices);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持确认该生成物");
    }

    private PendingStart confirmSpec(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        String body = request != null && notBlank(request.body())
                ? request.body()
                : currentBody(requirement, SceneCatalog.firstKey(requirement.getSceneKey()));
        if (!notBlank(body)) {
            body = fallbackSpec(requirement);
        }
        if ("待分析".equals(requirement.getStatus())) {
            requirementService.confirmAnalysis(
                    user,
                    requirement.getId(),
                    new ConfirmAnalysisRequest(body, request == null ? null : request.taskTitles()));
        } else if (!"待需求评审".equals(requirement.getStatus())
                && !isBugfixAlreadyReviewed(requirement)) {
            // already past this artifact
            notices.add("需求说明已确认过。");
            return new PendingStart(null, notices);
        } else if (!"待需求评审".equals(requirement.getStatus()) && !"待分析".equals(requirement.getStatus())) {
            notices.add("需求说明已确认过。");
            return new PendingStart(null, notices);
        }
        Requirement latest = requireRequirement(requirement.getId());
        if ("待需求评审".equals(latest.getStatus())) {
            lifecycleService.reviewRequirement(
                    user,
                    requirement.getId(),
                    new ReviewDecisionRequest("APPROVED", request == null ? null : request.comment()));
        }
        latest = requireRequirement(requirement.getId());
        if (SceneCatalog.BUGFIX.equals(SceneCatalog.normalizeScene(latest.getSceneKey()))) {
            Defect defect = ensureDefect(user, latest, body);
            TaskView task = tryCreateCodingTask(user, latest, "BUGFIX", defect.getId(), request, notices);
            if (task != null) {
                notices.add("缺陷说明已确认，正在按项目绑定启动修复。");
            }
            return new PendingStart(task == null ? null : task.id(), notices);
        }
        ensureDesignDraft(user, latest, body, notices);
        notices.add("需求说明已确认，正在生成设计文档。");
        return new PendingStart(null, notices);
    }

    private PendingStart confirmDesign(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        String title = request != null && notBlank(request.title())
                ? request.title().trim()
                : requirement.getTitle() + " 设计文档";
        String body = request != null && notBlank(request.body())
                ? request.body()
                : currentBody(requirement, SceneCatalog.DESIGN);
        if (!notBlank(body)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先完善设计文档再确认");
        }
        if ("设计中".equals(requirement.getStatus())
                || "待设计评审".equals(requirement.getStatus())
                || currentDocumentBody(requirement.getId()) == null
                || !body.equals(currentDocumentBody(requirement.getId()))) {
            lifecycleService.saveDesignDocument(user, requirement.getId(), new SaveDocumentRequest(title, body));
        }
        Requirement latest = requireRequirement(requirement.getId());
        if ("设计中".equals(latest.getStatus())) {
            lifecycleService.submitDesignReview(user, requirement.getId());
        }
        latest = requireRequirement(requirement.getId());
        if ("待设计评审".equals(latest.getStatus())) {
            lifecycleService.reviewDesignDocument(
                    user,
                    requirement.getId(),
                    new ReviewDecisionRequest("APPROVED", request == null ? null : request.comment()));
        }
        TaskView task = tryCreateCodingTask(user, requireRequirement(requirement.getId()), "IMPLEMENT", null, request, notices);
        if (task != null) {
            notices.add("设计文档已确认，将按项目已绑定的工具和仓库自动开始编码。");
        }
        return new PendingStart(task == null ? null : task.id(), notices);
    }

    private PendingStart confirmCoding(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        CodingTask pending = activeCodingTask(requirement.getId());
        if (pending == null) {
            String type = "BUGFIX".equals(SceneCatalog.normalizeScene(requirement.getSceneKey())) ? "BUGFIX" : "IMPLEMENT";
            String defectId = "BUGFIX".equals(type)
                    ? (existingDefectOrNull(requirement.getId()) == null ? null : existingDefectOrNull(requirement.getId()).getId())
                    : null;
            TaskView created = tryCreateCodingTask(user, requirement, type, defectId, request, notices);
            if (created != null) {
                notices.add("已按项目绑定补建编码任务并尝试启动。");
                return new PendingStart(created.id(), notices);
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "还没有编码任务，不能确认 Draft PR。请先在项目管理中补全仓库和工具绑定。");
        }
        if (List.of("PENDING", "PREPARING", "RUNNING", "WAITING_USER", "VERIFYING").contains(pending.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "编码尚未完成，请等待 Draft PR 就绪后再确认。平台不会假装编码已经跑完。");
        }
        if ("WAITING_APPROVAL".equals(pending.getStatus())) {
            taskService.approve(
                    user,
                    pending.getId(),
                    new TaskActionRequest(request == null ? null : request.comment()));
            notices.add("Draft PR 已确认。平台不会自动合并，请继续确认测试结果。");
            return new PendingStart(null, notices);
        }
        if ("COMPLETED".equals(pending.getStatus())) {
            notices.add("该 Draft PR 已确认过，请确认测试结果。");
            return new PendingStart(null, notices);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "当前任务状态不能确认 Draft PR：" + pending.getStatus());
    }

    private PendingStart confirmTest(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        if (hasStatus(requirement.getId(), "OPEN", "IN_FIX")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "存在未关闭的缺陷，不能进入验收");
        }
        CodingTask failed = failedVerification(requirement.getId());
        if (failed != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "测试尚未通过，不能进入验收：" + failed.getTitle());
        }
        Requirement latest = requireRequirement(requirement.getId());
        if (!"测试中".equals(latest.getStatus()) && !"待验收".equals(latest.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "当前还不能确认测试结果");
        }
        if ("测试中".equals(latest.getStatus())) {
            latest.setStatus("待验收");
            latest.setStatusLocked(false);
            requirementMapper.updateById(latest);
            recordAction(user, latest, "TEST_RESULTS_CONFIRM", "确认测试结果，进入验收");
        }
        notices.add("测试结果已确认，请验收。发布仍需再点一次确认。");
        return new PendingStart(null, notices);
    }

    private PendingStart confirmRelease(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        Requirement latest = requireRequirement(requirement.getId());
        if (!"已完成".equals(latest.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "只有验收通过后才能发布，且不会自动合并");
        }
        Project project = projectAccess.requireProjectMember(user, latest.getProjectId());
        SceneView scene = sceneConfigService.requireEnabled(project, latest.getSceneKey());
        ReleasePlanView plan = lifecycleService.releasePlan(user, latest.getProjectId(), List.of(latest.getId()));
        List<ReleaseTargetRequest> targets = request == null ? null : request.targets();
        if (targets == null || targets.isEmpty()) {
            String fallback = request != null && notBlank(request.comment()) ? null : scene.releaseTargetBranch();
            targets = plan.repositories().stream()
                    .map(repo -> new ReleaseTargetRequest(
                            repo.projectRepositoryId(),
                            firstNonBlank(targetOverride(request, repo.projectRepositoryId()), repo.defaultTargetBranch(), fallback, "main")))
                    .toList();
        }
        String version = request != null && notBlank(request.version())
                ? request.version().trim()
                : defaultVersion(latest);
        String notes = request != null && notBlank(request.notes())
                ? request.notes()
                : ("发布 " + latest.getCode() + "：" + latest.getTitle());
        lifecycleService.createRelease(
                user,
                latest.getProjectId(),
                new CreateReleaseRequest(version, notes, List.of(latest.getId()), targets));
        notices.add("已确认发布并按你指定的目标分支合并。平台不会在确认前自动合并。");
        return new PendingStart(null, notices);
    }

    private ArtifactBoardView buildBoard(
            AuthUser user,
            RequirementDetailView detail,
            Requirement requirement,
            Project project,
            SceneView scene,
            List<String> notices,
            String highlightTaskId) {
        List<TaskView> tasks = detail.tasks();
        boolean waitingApproval = tasks.stream().anyMatch(item -> "WAITING_APPROVAL".equals(item.status()));
        boolean openDefects = hasStatus(requirement.getId(), "OPEN", "IN_FIX");
        boolean fixedDefects = hasStatus(requirement.getId(), "FIXED");
        String currentKey = "已取消".equals(requirement.getStatus())
                ? SceneCatalog.firstKey(requirement.getSceneKey())
                : SceneCatalog.currentKey(
                        requirement.getSceneKey(), requirement.getStatus(), waitingApproval, openDefects, fixedDefects);
        List<String> keys = scene.artifactKeys();
        int currentIdx = keys.indexOf(currentKey);
        if (currentIdx < 0) {
            currentIdx = 0;
        }
        if ("已发布".equals(requirement.getStatus())) {
            currentIdx = keys.size();
        }
        List<ArtifactItemView> items = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            String state = i < currentIdx ? "done" : i == currentIdx ? "current" : "todo";
            if ("已发布".equals(requirement.getStatus())) {
                state = "done";
            } else if ("已取消".equals(requirement.getStatus()) && i != currentIdx) {
                state = i < currentIdx ? "done" : "todo";
            }
            items.add(toItem(requirement, detail, key, state, key.equals(currentKey) || "current".equals(state)));
        }
        List<ArtifactGroupView> groups = List.of(
                groupOf("需求准备", items),
                groupOf("设计与研发", items),
                groupOf("验证与交付", items));
        ArtifactItemView current = items.stream()
                .filter(item -> "current".equals(item.state()))
                .findFirst()
                .orElse(items.isEmpty() ? null : items.get(items.size() - 1));
        List<String> bindingGaps = new ArrayList<>();
        if (!notBlank(effectiveTool(scene, project))) {
            bindingGaps.add("项目或场景未绑定默认编码工具");
        }
        if (!notBlank(effectiveProvider(scene, project)) || !notBlank(effectiveModel(scene, project))) {
            bindingGaps.add("项目或场景未绑定默认模型");
        }
        if (!notBlank(scene.defaultRepositoryId()) && (scene.defaultRepositoryName() == null)) {
            // still ok if project has repos; scene just has no default pick
        }
        if (detail.lifecycle() != null
                && detail.lifecycle().gates() != null
                && !detail.lifecycle().gates().repoBound()) {
            bindingGaps.add("项目尚未关联仓库");
        }
        return new ArtifactBoardView(
                requirement.getId(),
                requirement.getCode(),
                requirement.getTitle(),
                requirement.getStatus(),
                SceneCatalog.normalizeScene(requirement.getSceneKey()),
                scene,
                currentKey,
                current,
                groups,
                items,
                codingSummary(tasks, highlightTaskId),
                testSummary(tasks, requirement.getId()),
                bindingGaps,
                notices == null ? List.of() : List.copyOf(notices));
    }

    private ArtifactItemView toItem(
            Requirement requirement, RequirementDetailView detail, String key, String state, boolean fillBody) {
        String title = SceneCatalog.label(key);
        String body = fillBody || "done".equals(state) || "current".equals(state) ? bodyFor(requirement, detail, key) : "";
        boolean current = "current".equals(state);
        boolean editable = current && (SceneCatalog.isSpecKey(key) || SceneCatalog.DESIGN.equals(key));
        boolean confirmable = current && !"已发布".equals(requirement.getStatus()) && !"已取消".equals(requirement.getStatus());
        if (SceneCatalog.RELEASE.equals(key) && !"已完成".equals(requirement.getStatus()) && !"已发布".equals(requirement.getStatus())) {
            confirmable = false;
        }
        return new ArtifactItemView(
                key,
                title,
                SceneCatalog.group(key),
                state,
                title,
                body,
                editable,
                confirmable,
                SceneCatalog.confirmLabel(key),
                hintFor(key, requirement.getStatus()));
    }

    private String bodyFor(Requirement requirement, RequirementDetailView detail, String key) {
        if (SceneCatalog.isSpecKey(key)) {
            return detail.draft() != null && !detail.draft().isBlank()
                    ? detail.draft()
                    : nullToEmpty(requirement.getDescription());
        }
        if (SceneCatalog.DESIGN.equals(key)) {
            return detail.lifecycle().documents().stream()
                    .filter(DocumentView::current)
                    .map(DocumentView::body)
                    .findFirst()
                    .orElse("");
        }
        return "";
    }

    private CodingSummary codingSummary(List<TaskView> tasks, String highlightTaskId) {
        TaskView task = tasks.stream()
                .filter(item -> highlightTaskId != null && highlightTaskId.equals(item.id()))
                .findFirst()
                .orElseGet(() -> tasks.stream()
                        .filter(item -> "IMPLEMENT".equals(item.taskType()) || "BUGFIX".equals(item.taskType()))
                        .reduce((first, second) -> second)
                        .orElse(null));
        if (task == null) {
            return new CodingSummary(null, null, null, null, null, List.of(), "尚未创建编码任务");
        }
        List<PullRequestView> prs = mergeRequestMapper
                .selectList(new LambdaQueryWrapper<MergeRequestRecord>().eq(MergeRequestRecord::getTaskId, task.id()))
                .stream()
                .map(item -> new PullRequestView(
                        item.getProjectRepositoryId(),
                        item.getUrl(),
                        item.getExternalId(),
                        item.getBranchName(),
                        item.getState(),
                        item.getHeadSha()))
                .toList();
        return new CodingSummary(
                task.id(),
                task.code(),
                task.title(),
                task.status(),
                task.branchName(),
                prs,
                codingCaption(task.status(), prs.size()));
    }

    private TestSummary testSummary(List<TaskView> tasks, String requirementId) {
        TaskView coding = tasks.stream()
                .filter(item -> "IMPLEMENT".equals(item.taskType()) || "BUGFIX".equals(item.taskType()))
                .reduce((first, second) -> second)
                .orElse(null);
        TaskView test = tasks.stream()
                .filter(item -> "TEST".equals(item.taskType()))
                .reduce((first, second) -> second)
                .orElse(null);
        String status = test != null ? test.status() : coding != null ? coding.status() : null;
        boolean passed = (coding != null && ("WAITING_APPROVAL".equals(coding.status()) || "COMPLETED".equals(coding.status())))
                && (test == null || "COMPLETED".equals(test.status()));
        return new TestSummary(
                coding == null ? null : coding.id(),
                test == null ? null : test.id(),
                status,
                passed,
                failedVerification(requirementId) == null,
                passed ? "验证已通过，请确认测试结果。" : "若编码仍在运行或验证失败，这里会如实显示，不会假装已经测完。");
    }

    private PendingStart ensureDesignDraft(AuthUser user, Requirement requirement, String specBody, List<String> notices) {
        if (currentDocumentBody(requirement.getId()) != null) {
            return new PendingStart(null, notices);
        }
        String generated = generateText(user, requirement, SceneCatalog.DESIGN, defaultGenerateHint(SceneCatalog.DESIGN), specBody);
        if (generated == null) {
            generated = fallbackDesign(requirement, specBody);
            notices.add("模型未能生成设计文档，已根据需求说明整理一版草稿，可直接改或确认。");
        }
        lifecycleService.saveDesignDocument(
                user, requirement.getId(), new SaveDocumentRequest(requirement.getTitle() + " 设计文档", generated));
        return new PendingStart(null, notices);
    }

    private TaskView tryCreateCodingTask(
            AuthUser user,
            Requirement requirement,
            String taskType,
            String defectId,
            ConfirmArtifactRequest request,
            List<String> notices) {
        CodingTask existing = activeCodingTask(requirement.getId());
        if (existing != null && !List.of("CANCELLED", "FAILED", "COMPLETED").contains(existing.getStatus())) {
            return taskService.listByRequirement(user, requirement.getId()).stream()
                    .filter(item -> item.id().equals(existing.getId()))
                    .findFirst()
                    .orElse(null);
        }
        Project project = projectAccess.requireProjectMember(user, requirement.getProjectId());
        SceneView scene = sceneConfigService.requireEnabled(project, requirement.getSceneKey());
        String title = request != null && notBlank(request.title())
                ? request.title().trim()
                : defaultTaskTitle(requirement, taskType, request);
        String workingBranch = BranchNameRules.apply(scene.branchNameRule(), requirement.getCode(), null, null);
        List<RepoCheckoutBinding> repos = null;
        if (notBlank(scene.defaultRepositoryId())) {
            repos = List.of(new RepoCheckoutBinding(scene.defaultRepositoryId(), null, workingBranch));
        }
        try {
            return taskService.create(
                    user,
                    requirement.getId(),
                    new CreateTaskRequest(
                            title,
                            requirement.getTitle(),
                            taskType,
                            requirement.getPriority(),
                            user.userId(),
                            null,
                            defectId,
                            workingBranch,
                            repos,
                            firstNonBlank(scene.defaultModelProviderId(), project.getDefaultModelProviderId()),
                            firstNonBlank(scene.defaultModelId(), project.getDefaultModelId()),
                            firstNonBlank(scene.defaultAgentProfileId(), project.getDefaultAgentProfileId())));
        } catch (RuntimeException ex) {
            notices.add("生成物已确认，但还不能自动创建编码任务：" + messageOf(ex) + "。请在项目管理中补全绑定后，再在编码环节确认以重试。");
            return null;
        }
    }

    private Defect ensureDefect(AuthUser user, Requirement requirement, String body) {
        Defect existing = existingDefectOrNull(requirement.getId());
        if (existing != null) {
            return existing;
        }
        var created = lifecycleService.createDefect(
                user,
                requirement.getId(),
                new CreateDefectRequest(requirement.getTitle(), body, requirement.getPriority(), null));
        Defect defect = defectMapper.selectById(created.id());
        if (defect == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未能创建缺陷单，无法开始修复");
        }
        return defect;
    }

    private Defect existingDefectOrNull(String requirementId) {
        List<Defect> rows = defectMapper.selectList(new LambdaQueryWrapper<Defect>()
                .eq(Defect::getRequirementId, requirementId)
                .orderByAsc(Defect::getCreatedAt)
                .last("limit 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void persistGenerated(AuthUser user, Requirement requirement, String key, String body) {
        if (!notBlank(body)) {
            return;
        }
        if (SceneCatalog.isSpecKey(key)) {
            upsertDraft(user, requirement, body, null);
        } else if (SceneCatalog.DESIGN.equals(key)) {
            lifecycleService.saveDesignDocument(
                    user, requirement.getId(), new SaveDocumentRequest(requirement.getTitle() + " 设计文档", body));
        }
    }

    private void upsertDraft(AuthUser user, Requirement requirement, String body, List<String> taskTitles) {
        AnalysisDraft draft = latestDraft(requirement.getId());
        if (draft == null) {
            draft = new AnalysisDraft();
            draft.setId(UUID.randomUUID().toString());
            draft.setRequirementId(requirement.getId());
            draft.setBody(body);
            draft.setSuggestedTasks("[]");
            draft.setCreatedBy(user.userId());
            analysisDraftMapper.insert(draft);
        } else {
            draft.setBody(body);
            analysisDraftMapper.updateById(draft);
        }
        if (taskTitles != null && draft != null) {
            // 保存时只记下建议任务标题，不推进状态。
            try {
                draft.setSuggestedTasks(taskTitles.stream().filter(item -> item != null && !item.isBlank()).map(String::trim).toList().toString());
            } catch (RuntimeException ignored) {
                // keep previous titles
            }
            analysisDraftMapper.updateById(draft);
        }
    }

    private String generateText(AuthUser user, Requirement requirement, String key, String instruction, String currentBody) {
        String scene = switch (key) {
            case SceneCatalog.DESIGN -> "DESIGN_REWRITE";
            case SceneCatalog.ACCEPTANCE -> "ACCEPTANCE";
            case SceneCatalog.RELEASE -> "RELEASE_NOTES";
            case SceneCatalog.TEST, SceneCatalog.REGRESSION -> "TEST_POINTS";
            case SceneCatalog.DEFECT -> "DEFECT_DESCRIPTION";
            default -> "REQUIREMENT_ANALYSIS";
        };
        String hint = instruction
                + (notBlank(currentBody) ? "\n\n当前稿：\n" + currentBody : "");
        try {
            var draft = aiDraftService.generate(
                    user,
                    new GenerateDraftRequest(
                            scene, requirement.getProjectId(), requirement.getId(), null, null, hint, null, null));
            return draft == null ? null : draft.text();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String currentBody(Requirement requirement, String key) {
        if (SceneCatalog.isSpecKey(key)) {
            AnalysisDraft draft = latestDraft(requirement.getId());
            if (draft != null && notBlank(draft.getBody())) {
                return draft.getBody();
            }
            return requirement.getDescription();
        }
        if (SceneCatalog.DESIGN.equals(key)) {
            return currentDocumentBody(requirement.getId());
        }
        return "";
    }

    private String currentDocumentBody(String requirementId) {
        return lifecycleService.bundle(requirementId).documents().stream()
                .filter(DocumentView::current)
                .map(DocumentView::body)
                .findFirst()
                .orElse(null);
    }

    private AnalysisDraft latestDraft(String requirementId) {
        List<AnalysisDraft> rows = analysisDraftMapper.selectList(new LambdaQueryWrapper<AnalysisDraft>()
                .eq(AnalysisDraft::getRequirementId, requirementId)
                .orderByDesc(AnalysisDraft::getId)
                .last("limit 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private CodingTask activeCodingTask(String requirementId) {
        return codingTasks(requirementId).stream()
                .filter(item -> "IMPLEMENT".equals(item.getTaskType()) || "BUGFIX".equals(item.getTaskType()))
                .reduce((first, second) -> second)
                .orElse(null);
    }

    private List<CodingTask> codingTasks(String requirementId) {
        return codingTaskMapper.selectList(new LambdaQueryWrapper<CodingTask>()
                .eq(CodingTask::getRequirementId, requirementId)
                .orderByAsc(CodingTask::getCode)
                .orderByAsc(CodingTask::getId));
    }

    private boolean hasWaitingApproval(String requirementId) {
        return codingTasks(requirementId).stream().anyMatch(item -> "WAITING_APPROVAL".equals(item.getStatus()));
    }

    private boolean isLookbackConfirm(Requirement requirement, String key) {
        return false;
    }

    private boolean isBugfixAlreadyReviewed(Requirement requirement) {
        return false;
    }

    private Requirement requireVisible(AuthUser user, String requirementId) {
        return requirementService.requireVisible(user, requirementId);
    }

    private Requirement requireRequirement(String requirementId) {
        Requirement requirement = requirementMapper.selectById(requirementId);
        if (requirement == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "需求不存在");
        }
        return requirement;
    }

    private String normalizeKey(Requirement requirement, String artifactKey) {
        String key = artifactKey == null ? "" : artifactKey.trim().toUpperCase(Locale.ROOT);
        if (!SceneCatalog.ALL_KEYS.contains(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知的生成物");
        }
        List<String> allowed = SceneCatalog.defaultKeys(requirement.getSceneKey());
        // allow configured order too
        if (!allowed.contains(key) && !SceneCatalog.defaultKeys(requirement.getSceneKey()).contains(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "当前场景不包含该生成物");
        }
        if (!SceneCatalog.defaultKeys(requirement.getSceneKey()).contains(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "当前场景不包含该生成物");
        }
        return key;
    }

    private void recordAction(AuthUser user, Requirement requirement, String action, String summary) {
        activityLogRecorder.record(
                user.tenantId(),
                "USER",
                user.userId(),
                action,
                "REQUIREMENT",
                requirement.getId(),
                requirement.getProjectId(),
                requirement.getId(),
                null,
                null,
                summary,
                java.util.Map.of("sceneKey", nullToEmpty(requirement.getSceneKey())),
                "SUCCESS");
    }

    private boolean hasStatus(String requirementId, String... statuses) {
        List<String> wanted = List.of(statuses);
        return defectMapper
                .selectList(new LambdaQueryWrapper<Defect>().eq(Defect::getRequirementId, requirementId))
                .stream()
                .anyMatch(item -> wanted.contains(item.getStatus()));
    }

    private CodingTask failedVerification(String requirementId) {
        for (CodingTask task : codingTasks(requirementId)) {
            if ("FAILED".equals(task.getStatus()) && ("IMPLEMENT".equals(task.getTaskType())
                    || "BUGFIX".equals(task.getTaskType())
                    || "TEST".equals(task.getTaskType()))) {
                return task;
            }
            List<VerificationRun> runs = verificationRunMapper.selectList(new LambdaQueryWrapper<VerificationRun>()
                    .eq(VerificationRun::getTaskId, task.getId())
                    .orderByDesc(VerificationRun::getCreatedAt)
                    .last("limit 1"));
            if (!runs.isEmpty()
                    && runs.get(0).getExitCode() != null
                    && runs.get(0).getExitCode() != 0
                    && !"COMPLETED".equals(task.getStatus())
                    && !"WAITING_APPROVAL".equals(task.getStatus())) {
                return task;
            }
        }
        return null;
    }

    private static ArtifactGroupView groupOf(String name, List<ArtifactItemView> items) {
        return new ArtifactGroupView(name, items.stream().filter(item -> name.equals(item.group())).toList());
    }

    private static String hintFor(String key, String status) {
        return switch (key) {
            case SceneCatalog.REQUIREMENT, SceneCatalog.DEFECT -> "系统已按场景生成说明。确认即可进入下一环节；要改就直接改原文，或在下面写一句修改意见。";
            case SceneCatalog.DESIGN -> "确认后将按项目已绑定的工具和仓库自动开始编码，不用再单独创建任务。";
            case SceneCatalog.CODING_PR, SceneCatalog.FIX_PR -> "编码完成后会出现 Draft PR。确认不会自动合并。";
            case SceneCatalog.TEST, SceneCatalog.REGRESSION -> "请确认测试结果。未通过时不会进入验收。";
            case SceneCatalog.ACCEPTANCE -> "验收通过后进入发布，发布仍需再确认一次。";
            case SceneCatalog.RELEASE -> "目标分支已按场景预填，可改。只有你确认发布时才会合并。";
            default -> "确认或修改后进入下一环节。";
        };
    }

    private static String defaultGenerateHint(String key) {
        return switch (key) {
            case SceneCatalog.DESIGN -> "请根据需求说明写一份可直接确认的设计文档，包含页面结构、交互和实现要点。";
            case SceneCatalog.DEFECT -> "请把缺陷现象、复现步骤和期望结果写清楚，便于直接开始修复。";
            default -> "请根据用户填写的标题和描述，生成结构清楚、可直接确认的需求说明。";
        };
    }

    private static String fallbackSpec(Requirement requirement) {
        StringBuilder out = new StringBuilder();
        out.append("# ").append(requirement.getTitle()).append("\n\n");
        if (notBlank(requirement.getDescription())) {
            out.append(requirement.getDescription().trim()).append("\n");
        } else {
            out.append("请补充需求说明后确认。\n");
        }
        return out.toString();
    }

    private static String fallbackDesign(Requirement requirement, String specBody) {
        return "# " + requirement.getTitle() + " 设计文档\n\n"
                + "## 背景与目标\n\n"
                + (notBlank(specBody) ? specBody.trim() : nullToEmpty(requirement.getDescription()))
                + "\n\n## 实现要点\n\n- 按需求说明实现，确认后由平台按已绑定的工具和仓库自动开工。\n";
    }

    private static String defaultTaskTitle(Requirement requirement, String taskType, ConfirmArtifactRequest request) {
        if (request != null && request.taskTitles() != null && !request.taskTitles().isEmpty()) {
            String first = request.taskTitles().get(0);
            if (notBlank(first)) {
                return first.trim();
            }
        }
        return ("BUGFIX".equals(taskType) ? "修复：" : "实现：") + requirement.getTitle();
    }

    private static String defaultVersion(Requirement requirement) {
        return "v-" + requirement.getCode() + "-" + LocalDate.now(ZoneId.of("Asia/Shanghai"));
    }

    private static String codingCaption(String status, int prCount) {
        if ("RUNNING".equals(status) || "PREPARING".equals(status) || "VERIFYING".equals(status)) {
            return "正在按已绑定的工具编码，完成后会出现 Draft PR。";
        }
        if ("WAITING_APPROVAL".equals(status)) {
            return prCount > 0 ? "Draft PR 已就绪，请确认。不会自动合并。" : "编码已完成，等待确认。不会自动合并。";
        }
        if ("PENDING".equals(status)) {
            return "任务已创建，正在尝试按项目绑定启动编码。";
        }
        return "状态：" + status;
    }

    private static String targetOverride(ConfirmArtifactRequest request, String repositoryId) {
        if (request == null || request.targets() == null) {
            return null;
        }
        return request.targets().stream()
                .filter(item -> repositoryId.equals(item.projectRepositoryId()))
                .map(ReleaseTargetRequest::targetBranch)
                .filter(ArtifactFlowService::notBlank)
                .findFirst()
                .orElse(null);
    }

    private static String effectiveTool(SceneView scene, Project project) {
        return firstNonBlank(scene.defaultAgentProfileId(), project.getDefaultAgentProfileId());
    }

    private static String effectiveProvider(SceneView scene, Project project) {
        return firstNonBlank(scene.defaultModelProviderId(), project.getDefaultModelProviderId());
    }

    private static String effectiveModel(SceneView scene, Project project) {
        return firstNonBlank(scene.defaultModelId(), project.getDefaultModelId());
    }

    private static String titleOr(String title, String fallback) {
        return notBlank(title) ? title.trim() : fallback;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (notBlank(value)) {
                return value.trim();
            }
        }
        return null;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String messageOf(Exception ex) {
        if (ex instanceof ResponseStatusException status && status.getReason() != null) {
            return status.getReason();
        }
        return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
    }

    record PendingStart(String taskIdToStart, List<String> notices) {}

    public record ArtifactActionResult(
            ArtifactBoardView board, String startedTaskId, String startedTaskStatus, List<String> notices) {}

    public record ArtifactBoardView(
            String requirementId,
            String requirementCode,
            String title,
            String status,
            String sceneKey,
            SceneView scene,
            String currentArtifactKey,
            ArtifactItemView current,
            List<ArtifactGroupView> groups,
            List<ArtifactItemView> artifacts,
            CodingSummary coding,
            TestSummary test,
            List<String> bindingGaps,
            List<String> notices) {}

    public record ArtifactGroupView(String name, List<ArtifactItemView> artifacts) {}

    public record ArtifactItemView(
            String key,
            String label,
            String group,
            String state,
            String title,
            String body,
            boolean editable,
            boolean confirmable,
            String confirmLabel,
            String hint) {}

    public record CodingSummary(
            String taskId,
            String taskCode,
            String title,
            String status,
            String branchName,
            List<PullRequestView> pullRequests,
            String caption) {}

    public record PullRequestView(
            String directoryName, String url, String externalId, String branchName, String state, String headSha) {}

    public record TestSummary(
            String codingTaskId,
            String testTaskId,
            String status,
            boolean readyToConfirm,
            boolean verificationPassed,
            String caption) {}
}
