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
import com.forgepilot.project.asset.AssetLibraryService;
import com.forgepilot.project.asset.PrototypeHtml;
import com.forgepilot.project.domain.AnalysisDraft;
import com.forgepilot.project.domain.AssetLibraryItem;
import com.forgepilot.project.domain.ArtifactGenerationJob;
import com.forgepilot.project.domain.Defect;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.domain.Requirement;
import com.forgepilot.project.domain.RequirementArtifact;
import com.forgepilot.project.domain.RequirementArtifactMessage;
import com.forgepilot.project.lifecycle.RequirementLifecycleService;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.DocumentView;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.ReleasePlanView;
import com.forgepilot.project.lifecycle.RequirementLifecycleService.ReleaseRepoPlan;
import com.forgepilot.project.lifecycle.RequirementStatusMachine;
import com.forgepilot.project.persistence.AnalysisDraftMapper;
import com.forgepilot.project.persistence.ArtifactGenerationJobMapper;
import com.forgepilot.project.persistence.DefectMapper;
import com.forgepilot.project.persistence.RequirementArtifactMapper;
import com.forgepilot.project.persistence.RequirementArtifactMessageMapper;
import com.forgepilot.project.persistence.RequirementMapper;
import com.forgepilot.project.web.InsertAssetRequest;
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
import com.forgepilot.system.adapter.UpstreamCallErrors;
import com.forgepilot.system.auth.AuthService;
import com.forgepilot.system.auth.AuthUser;
import com.forgepilot.system.service.AiDraftService;
import com.forgepilot.system.service.GuidanceService;
import com.forgepilot.system.service.GuidanceService.EffectiveItem;
import com.forgepilot.system.web.GenerateDraftRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ArtifactFlowService {

    private static final Logger log = LoggerFactory.getLogger(ArtifactFlowService.class);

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
    private final GuidanceService guidanceService;
    private final ActivityLogRecorder activityLogRecorder;
    private final RequirementArtifactMapper requirementArtifactMapper;
    private final RequirementArtifactMessageMapper requirementArtifactMessageMapper;
    private final AssetLibraryService assetLibraryService;
    private final ArtifactGenerationJobMapper artifactGenerationJobMapper;
    private final AuthService authService;
    private final TaskExecutor artifactGenerationExecutor;
    private final TransactionTemplate transactionTemplate;

    @Value("${forgepilot.workers.artifact-generation.stale-ms:900000}")
    private long staleMs = 900_000L;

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
            GuidanceService guidanceService,
            ActivityLogRecorder activityLogRecorder,
            RequirementArtifactMapper requirementArtifactMapper,
            RequirementArtifactMessageMapper requirementArtifactMessageMapper,
            AssetLibraryService assetLibraryService,
            ArtifactGenerationJobMapper artifactGenerationJobMapper,
            AuthService authService,
            TaskExecutor artifactGenerationExecutor,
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
        this.guidanceService = guidanceService;
        this.activityLogRecorder = activityLogRecorder;
        this.requirementArtifactMapper = requirementArtifactMapper;
        this.requirementArtifactMessageMapper = requirementArtifactMessageMapper;
        this.assetLibraryService = assetLibraryService;
        this.artifactGenerationJobMapper = artifactGenerationJobMapper;
        this.authService = authService;
        this.artifactGenerationExecutor = artifactGenerationExecutor;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public ArtifactBoardView board(AuthUser user, String requirementId) {
        expireStaleJobsFor(requirementId);
        RequirementDetailView detail = requirementService.get(user, requirementId);
        Requirement requirement = requireRequirement(requirementId);
        Project project = projectAccess.requireProjectMember(user, requirement.getProjectId());
        SceneView scene = sceneConfigService.requireEnabled(project, requirement.getSceneKey());
        return buildBoard(user, detail, requirement, project, scene, List.of(), null);
    }

    public ArtifactActionResult save(AuthUser user, String requirementId, String artifactKey, SaveArtifactRequest request) {
        Requirement requirement = requireOpen(user, requirementId);
        rejectIfBusy(requirement.getId());
        String key = normalizeKey(user, requirement, artifactKey);
        if (request != null && notBlank(request.body())) {
            if (SceneCatalog.isSpecKey(key)) {
                upsertDraft(user, requirement, request.body(), request.taskTitles());
            } else if (SceneCatalog.DESIGN.equals(key)) {
                lifecycleService.saveDesignDocument(
                        user,
                        requirementId,
                        new SaveDocumentRequest(
                                titleOr(request.title(), requirement.getTitle() + " 设计文档"), request.body()));
            } else if (SceneCatalog.isVersionedKey(key)) {
                persistVersion(
                        user,
                        requirement,
                        key,
                        request.body(),
                        contentTypeForPersist(key, request.body(), currentArtifact(requirement.getId(), key)),
                        "USER_EDIT",
                        null);
            }
        }
        recordAction(user, requirement, "ARTIFACT_SAVE", "保存生成物：" + SceneCatalog.label(key));
        return new ArtifactActionResult(board(user, requirementId), null, null, List.of("已保存你在原稿上的修改"));
    }

    public ArtifactActionResult revise(
            AuthUser user, String requirementId, String artifactKey, ReviseArtifactRequest request) {
        Requirement requirement = requireOpen(user, requirementId);
        rejectIfBusy(requirement.getId());
        String key = normalizeKey(user, requirement, artifactKey);
        String instruction = request == null ? "" : nullToEmpty(request.instruction()).trim();
        if (instruction.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先写一句修改意见");
        }
        String currentBody = notBlank(request == null ? null : request.body())
                ? request.body()
                : currentBody(requirement, key);
        if (SceneCatalog.isVersionedKey(key)) {
            appendMessage(user, requirement, key, "user", instruction, currentVersionNo(requirement.getId(), key));
        }
        GeneratedText generated = SceneCatalog.PROTOTYPE.equals(key)
                ? generatePrototypeWithRetry(user, requirement, instruction, currentBody)
                : generateForKey(user, requirement, key, instruction, currentBody);
        List<String> notices = new ArrayList<>();
        String body;
        boolean persisted = false;
        if (!generated.ok()) {
            String reason = generated.error();
            if (SceneCatalog.PROTOTYPE.equals(key) && !currentPrototypeUsable(requirement) && !PrototypeHtml.isUsable(currentBody, requirement)) {
                body = persistPrototypeFallback(user, requirement, reason);
                persisted = true;
                notices.add("模型未能生成可用的原型图"
                        + (notBlank(reason) ? "：" + reason : "")
                        + "。已整理一份可点击的本地草稿，请审阅或继续修改。");
            } else if (SceneCatalog.VISUAL_DESIGN.equals(key) && !notBlank(currentBody)) {
                body = fallbackVisualDesign(
                        requirement,
                        currentPrototypeHtml(requirement.getId()),
                        conventionsFor(user, requirement, key),
                        reason);
                persistVersion(user, requirement, key, body, contentTypeForPersist(key, body, null), "FALLBACK", reason);
                persisted = true;
                notices.add("模型未能生成设计稿"
                        + (notBlank(reason) ? "：" + reason : "")
                        + "。已根据已确认原型整理一份可预览的本地草稿。");
            } else {
                body = currentBody;
                notices.add("未能按意见重新生成"
                        + (notBlank(reason) ? "：" + reason : "")
                        + "。已保留原稿。可检查项目绑定的模型，或改用直接编辑。");
            }
        } else {
            notices.add("生成物已按意见更新，确认后进入下一环节");
            body = generated.text();
        }
        if (!persisted && generated.ok()) {
            persistGenerated(user, requirement, key, body, null);
        } else if (!persisted && !SceneCatalog.isVersionedKey(key)) {
            persistGenerated(user, requirement, key, body, null);
        }
        if (SceneCatalog.isVersionedKey(key)) {
            appendMessage(
                    user,
                    requirement,
                    key,
                    "system",
                    notices.get(0),
                    currentVersionNo(requirement.getId(), key));
        }
        recordAction(user, requirement, "ARTIFACT_REVISE", "按意见更新生成物：" + SceneCatalog.label(key));
        return new ArtifactActionResult(board(user, requirementId), null, null, notices);
    }

    public ArtifactActionResult generate(
            AuthUser user, String requirementId, String artifactKey, ReviseArtifactRequest request) {
        Requirement requirement = requireOpen(user, requirementId);
        rejectIfBusy(requirement.getId());
        String key = normalizeKey(user, requirement, artifactKey);
        String instruction = request != null && notBlank(request.instruction())
                ? request.instruction().trim()
                : defaultGenerateHint(key);
        String currentBody = currentBody(requirement, key);
        GeneratedText generated = SceneCatalog.PROTOTYPE.equals(key)
                ? generatePrototypeWithRetry(user, requirement, instruction, currentBody)
                : generateForKey(user, requirement, key, instruction, currentBody);
        List<String> notices = new ArrayList<>();
        if (!generated.ok()) {
            String reasonSuffix = notBlank(generated.error()) ? "：" + generated.error() : "";
            if (SceneCatalog.PROTOTYPE.equals(key) && !PrototypeHtml.isUsable(currentBody, requirement)) {
                persistPrototypeFallback(user, requirement, generated.error());
                notices.add("模型未能生成可用的原型图" + reasonSuffix + "。已整理一份可点击的本地草稿，可直接改或确认。");
            } else if (!notBlank(currentBody)) {
                if (SceneCatalog.PROTOTYPE.equals(key)) {
                    persistPrototypeFallback(user, requirement, generated.error());
                } else if (SceneCatalog.VISUAL_DESIGN.equals(key)) {
                    String fallback = fallbackVisualDesign(
                            requirement,
                            currentPrototypeHtml(requirement.getId()),
                            conventionsFor(user, requirement, key),
                            generated.error());
                    persistVersion(user, requirement, key, fallback, contentTypeForPersist(key, fallback, null), "FALLBACK", generated.error());
                } else if (SceneCatalog.DESIGN.equals(key)) {
                    String fallback = fallbackDesign(requirement, currentBody, conventionsFor(user, requirement, key), generated.error());
                    persistGenerated(user, requirement, key, fallback, generated.error());
                } else {
                    persistGenerated(user, requirement, key, fallbackSpec(requirement), generated.error());
                }
                notices.add("模型未能生成草稿" + reasonSuffix + "。已根据你填写的描述和适用规约整理一版本地草稿，可直接改或确认。");
            } else {
                notices.add("未能自动生成" + reasonSuffix + "。已保留当前稿。可直接编辑，或在下面输入修改意见。");
            }
        } else {
            persistGenerated(user, requirement, key, generated.text(), null);
            notices.add("已按场景生成" + SceneCatalog.label(key) + "，请确认或修改。");
        }
        return new ArtifactActionResult(board(user, requirementId), null, null, notices);
    }

    public ArtifactActionResult regenerate(AuthUser user, String requirementId, String artifactKey) {
        Requirement requirement = requireOpen(user, requirementId);
        String key = normalizeKey(user, requirement, artifactKey);
        if (!SceneCatalog.PROTOTYPE.equals(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "目前只支持根据需求说明重新生成原型图");
        }
        Project project = projectAccess.requireProjectMember(user, requirement.getProjectId());
        List<String> keys = sceneKeys(user, requirement);
        String current = resolveCurrentKey(requirement, keys);
        if (!SceneCatalog.PROTOTYPE.equals(current)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "当前环节是「"
                            + SceneCatalog.label(current)
                            + "」，不能重新生成原型图，也不会把需求退回上一环节");
        }
        if (currentArtifact(requirement.getId(), SceneCatalog.PROTOTYPE) == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "还没有可重新生成的原型图。请先确认需求说明生成第一版，或使用「重试生成原型图」。");
        }
        rejectIfBusy(requirement.getId());
        String specBody = currentBody(requirement, SceneCatalog.firstKey(requirement.getSceneKey()));
        ArtifactGenerationJob job = insertJob(
                user,
                requirement,
                SceneCatalog.PROTOTYPE,
                SceneCatalog.PROTOTYPE,
                ArtifactGenerationJob.REGENERATE,
                specBody,
                null,
                null,
                "ARTIFACT_REGENERATE_QUEUED",
                "排队根据需求说明重新生成原型图");
        scheduleProcess(job.getId());
        return new ArtifactActionResult(
                board(user, requirementId),
                null,
                null,
                List.of("正在根据需求说明重新生成原型图。完成后会新增一版并切换过去；失败则保留当前画布和已有版本。不会进入下一环节，也不会开始编码。"));
    }

    public ArtifactActionResult insertAsset(
            AuthUser user, String requirementId, String artifactKey, InsertAssetRequest request) {
        Requirement requirement = requireOpen(user, requirementId);
        rejectIfBusy(requirement.getId());
        String key = normalizeKey(user, requirement, artifactKey == null ? SceneCatalog.PROTOTYPE : artifactKey);
        if (!SceneCatalog.isHtmlKey(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "只有可预览的 HTML 生成物支持插入素材");
        }
        if (request == null || !notBlank(request.assetId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择要插入的素材");
        }
        String html = currentBody(requirement, key);
        if (!notBlank(html)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "还没有可写入的" + SceneCatalog.label(key) + "，请先生成一版");
        }
        AssetLibraryItem item = assetLibraryService.requireInScope(user, requirement.getProjectId(), request.assetId());
        var applied = assetLibraryService.apply(html, item);
        List<String> notices = new ArrayList<>();
        if (!applied.applied()) {
            notices.add(applied.message() == null ? "当前稿不方便自动应用该素材，请改用直接编辑。" : applied.message());
            return new ArtifactActionResult(board(user, requirementId), null, null, notices);
        }
        persistVersion(user, requirement, key, applied.html(), "text/html", "ASSET", applied.message());
        appendMessage(
                user,
                requirement,
                key,
                "system",
                applied.message(),
                currentVersionNo(requirement.getId(), key));
        recordAction(user, requirement, "ARTIFACT_ASSET", "将素材「" + item.getName() + "」写入" + SceneCatalog.label(key));
        notices.add(applied.message());
        return new ArtifactActionResult(board(user, requirementId), null, null, notices);
    }

    public ArtifactActionResult confirm(
            AuthUser user, String requirementId, String artifactKey, ConfirmArtifactRequest request) {
        Requirement requirement = requireOpen(user, requirementId);
        String key = normalizeKey(user, requirement, artifactKey);
        Project project = projectAccess.requireProjectMember(user, requirement.getProjectId());
        List<String> keys = sceneKeys(user, requirement);
        String current = resolveCurrentKey(requirement, keys);
        if (!key.equals(current) && !isLookbackConfirm(requirement, key)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "当前待确认的是「" + SceneCatalog.label(current) + "」，还不能确认这一步");
        }
        rejectIfBusy(requirementId);
        PendingStart pending = transactionTemplate.execute(status -> confirmInTransaction(user, requirementId, key, request));
        if (pending == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "确认没有返回结果");
        }
        List<String> notices = new ArrayList<>(pending.notices());
        if (pending.jobId() != null) {
            scheduleProcess(pending.jobId());
        }
        ArtifactBoardView board = board(user, requirementId);
        return new ArtifactActionResult(board, null, null, notices);
    }

    @Transactional
    PendingStart confirmInTransaction(
            AuthUser user, String requirementId, String key, ConfirmArtifactRequest request) {
        Requirement requirement = requireVisible(user, requirementId);
        List<String> notices = new ArrayList<>();
        if (SceneCatalog.isSpecKey(key)) {
            return confirmSpec(user, requirement, request, notices);
        }
        if (SceneCatalog.PROTOTYPE.equals(key)) {
            return confirmPrototype(user, requirement, request, notices);
        }
        if (SceneCatalog.VISUAL_DESIGN.equals(key)) {
            return confirmVisualDesign(user, requirement, request, notices);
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
        if (SceneCatalog.BUGFIX.equals(SceneCatalog.normalizeScene(latest.getSceneKey()))) {
            Defect defect = ensureDefect(user, latest, body);
            String next = nextAfterSpec(sceneKeys(user, latest));
            if (SceneCatalog.PROTOTYPE.equals(next)
                    || SceneCatalog.VISUAL_DESIGN.equals(next)
                    || SceneCatalog.DESIGN.equals(next)) {
                return enqueueGenerateNext(user, latest, SceneCatalog.DEFECT, next, body, request, notices);
            }
            return enqueueStartCoding(
                    user,
                    latest,
                    SceneCatalog.DEFECT,
                    SceneCatalog.FIX_PR,
                    body,
                    request,
                    defect.getId(),
                    "缺陷说明已确认，正在后台按项目绑定启动修复。失败会停在当前环节并展示原因。",
                    notices);
        }
        String next = nextAfterSpec(sceneKeys(user, latest));
        return enqueueGenerateNext(
                user,
                latest,
                SceneCatalog.firstKey(latest.getSceneKey()),
                next,
                body,
                request,
                notices);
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
        return enqueueStartCoding(
                user,
                requireRequirement(requirement.getId()),
                SceneCatalog.DESIGN,
                SceneCatalog.CODING_PR,
                body,
                request,
                null,
                "设计文档已确认，正在后台按项目已绑定的工具和仓库启动编码。完成后才会进入编码环节，不会自动合并。",
                notices);
    }

    private PendingStart confirmCoding(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        CodingTask pending = activeCodingTask(requirement.getId());
        if (pending == null) {
            String type = "BUGFIX".equals(SceneCatalog.normalizeScene(requirement.getSceneKey())) ? "BUGFIX" : "IMPLEMENT";
            String defectId = "BUGFIX".equals(type)
                    ? (existingDefectOrNull(requirement.getId()) == null ? null : existingDefectOrNull(requirement.getId()).getId())
                    : null;
            return enqueueStartCoding(
                    user,
                    requirement,
                    keyForCoding(requirement),
                    keyForCoding(requirement),
                    request == null ? null : request.body(),
                    request,
                    defectId,
                    "正在后台按项目绑定补建编码任务并启动。失败会停在当前环节并展示原因。",
                    notices);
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
        List<String> keys = artifactKeysFor(requirement, scene);
        SceneView sceneForBoard = withArtifactKeys(scene, keys);
        ArtifactGenerationJob job = latestJob(requirement.getId());
        String currentKey = resolveCurrentKey(requirement, keys);
        int currentIdx = keys.indexOf(currentKey);
        if (currentIdx < 0) {
            currentIdx = 0;
        }
        if (RequirementStatusMachine.isReleased(requirement.getStatus())) {
            currentIdx = keys.size();
        }
        List<ArtifactItemView> items = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            String state = i < currentIdx ? "done" : i == currentIdx ? "current" : "todo";
            if (RequirementStatusMachine.isReleased(requirement.getStatus())) {
                state = "done";
            } else if (RequirementStatusMachine.isClosed(requirement.getStatus()) && i != currentIdx) {
                state = i < currentIdx ? "done" : "todo";
            }
            items.add(toItem(requirement, detail, key, state, key.equals(currentKey) || "current".equals(state), keys, job));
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
                sceneForBoard,
                currentKey,
                current,
                groups,
                items,
                codingSummary(tasks, highlightTaskId),
                testSummary(tasks, requirement.getId()),
                bindingGaps,
                documentReferencesFor(project, currentKey),
                notices == null ? List.of() : List.copyOf(notices),
                closeAction(requirement, tasks),
                toGenerationView(job, keys));
    }

    private CloseActionView closeAction(Requirement requirement, List<TaskView> tasks) {
        int activeTaskCount = 0;
        int runningTaskCount = 0;
        if (tasks != null) {
            for (TaskView task : tasks) {
                if (task == null || "CANCELLED".equals(task.status()) || "COMPLETED".equals(task.status())
                        || "FAILED".equals(task.status())) {
                    continue;
                }
                activeTaskCount++;
                if (RequirementStatusMachine.EXECUTING_TASK.contains(task.status())) {
                    runningTaskCount++;
                }
            }
        }
        boolean closable = RequirementStatusMachine.canClose(requirement.getStatus());
        boolean reopenable = RequirementStatusMachine.canReopen(requirement.getStatus());
        String hint;
        if (RequirementStatusMachine.isReleased(requirement.getStatus())) {
            hint = "已发布的需求不能关闭，关闭不会撤回发布。";
        } else if (reopenable) {
            hint = "重新打开会回到关闭前的环节，不会自动开工、自动合并或自动进入下一环节。";
        } else if (activeTaskCount > 0 || runningTaskCount > 0) {
            hint = "关闭后，这条需求将变为「已关闭」，不会再进入后续流水线环节。将尝试取消尚未结束的编码任务（使用平台已有的取消能力）。若无法取消正在运行的任务，关闭后也不会再自动推进或自动合并。";
        } else {
            hint = "关闭后，这条需求将变为「已关闭」，不会再进入后续流水线环节。";
        }
        return new CloseActionView(
                closable,
                reopenable,
                requirement.getClosedFromStatus(),
                requirement.getClosedReason(),
                activeTaskCount,
                runningTaskCount,
                hint);
    }

    private List<DocumentReference> documentReferencesFor(Project project, String artifactKey) {
        if (project == null || guidanceService == null) {
            return List.of();
        }
        try {
            List<EffectiveItem> items =
                    guidanceService.applicableConventions(project.getTenantId(), project.getId(), artifactKey);
            if (items == null || items.isEmpty()) {
                return List.of();
            }
            return items.stream()
                    .map(item -> new DocumentReference(
                            item.guidanceItemId(),
                            item.scope(),
                            item.kind(),
                            item.title(),
                            item.body(),
                            item.effectiveNode()))
                    .toList();
        } catch (RuntimeException ex) {
            log.warn("加载文档引用失败 project={}: {}", project.getId(), messageOf(ex));
            return List.of();
        }
    }

    private ArtifactItemView toItem(
            Requirement requirement,
            RequirementDetailView detail,
            String key,
            String state,
            boolean fillBody,
            List<String> keys,
            ArtifactGenerationJob job) {
        String title = SceneCatalog.label(key);
        String body = fillBody || "done".equals(state) || "current".equals(state) ? bodyFor(requirement, detail, key) : "";
        boolean current = "current".equals(state);
        boolean generating = job != null && job.active() && key.equals(job.getFromArtifactKey());
        boolean failed = job != null && job.failed() && key.equals(job.getFromArtifactKey()) && !nextReady(requirement, job);
        boolean editable = current
                && !generating
                && !RequirementStatusMachine.isReleased(requirement.getStatus())
                && !RequirementStatusMachine.isClosed(requirement.getStatus())
                && (SceneCatalog.isSpecKey(key)
                        || SceneCatalog.DESIGN.equals(key)
                        || SceneCatalog.isVersionedKey(key));
        // Legacy Markdown 设计稿只读展示，不提供对话改 / 直接编辑。
        if (editable && SceneCatalog.VISUAL_DESIGN.equals(key)) {
            String ct = resolveDisplayContentType(requirement, key, body);
            if (ct != null && ct.toLowerCase().contains("markdown")) {
                editable = false;
            }
        }
        boolean confirmable = current
                && !generating
                && !RequirementStatusMachine.isReleased(requirement.getStatus())
                && !RequirementStatusMachine.isClosed(requirement.getStatus());
        if (SceneCatalog.RELEASE.equals(key)
                && !"已完成".equals(requirement.getStatus())
                && !RequirementStatusMachine.isReleased(requirement.getStatus())) {
            confirmable = false;
        }
        String contentType = resolveDisplayContentType(requirement, key, body);
        return new ArtifactItemView(
                key,
                title,
                SceneCatalog.group(key),
                state,
                title,
                body,
                contentType,
                editable,
                confirmable,
                confirmLabelFor(key, keys, failed ? job : null),
                hintFor(key, requirement.getStatus(), job),
                shouldAttachWorkbench(requirement, key, body) ? workbenchFor(requirement.getId(), key, body) : null);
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
        if (SceneCatalog.isVersionedKey(key)) {
            RequirementArtifact current = currentArtifact(requirement.getId(), key);
            return current == null ? "" : nullToEmpty(current.getBody());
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
        GeneratedText generated = generateText(
                user, requirement, SceneCatalog.DESIGN, defaultGenerateHint(SceneCatalog.DESIGN), specBody);
        String body;
        if (!generated.ok()) {
            body = fallbackDesign(requirement, specBody, conventionsFor(user, requirement, SceneCatalog.DESIGN), generated.error());
            notices.add("模型未能生成设计文档"
                    + (notBlank(generated.error()) ? "：" + generated.error() : "")
                    + "。已根据需求说明和适用规约整理一版本地草稿，可直接改或确认。");
        } else {
            body = generated.text();
        }
        lifecycleService.saveDesignDocument(
                user, requirement.getId(), new SaveDocumentRequest(requirement.getTitle() + " 设计文档", body));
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

    private void persistGenerated(AuthUser user, Requirement requirement, String key, String body, String notice) {
        if (!notBlank(body)) {
            return;
        }
        if (SceneCatalog.isSpecKey(key)) {
            upsertDraft(user, requirement, body, null);
        } else if (SceneCatalog.DESIGN.equals(key)) {
            lifecycleService.saveDesignDocument(
                    user, requirement.getId(), new SaveDocumentRequest(requirement.getTitle() + " 设计文档", body));
        } else if (SceneCatalog.isHtmlKey(key) || SceneCatalog.isVersionedKey(key)) {
            persistVersion(
                    user,
                    requirement,
                    key,
                    body,
                    contentTypeForPersist(key, body, currentArtifact(requirement.getId(), key)),
                    notice != null ? "FALLBACK" : "MODEL",
                    notice);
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

    private GeneratedText generateText(
            AuthUser user, Requirement requirement, String key, String instruction, String currentBody) {
        String scene = switch (key) {
            case SceneCatalog.DESIGN -> "DESIGN_REWRITE";
            case SceneCatalog.PROTOTYPE -> "PROTOTYPE_HTML";
            case SceneCatalog.VISUAL_DESIGN -> "VISUAL_DESIGN";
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
            if (draft == null || !notBlank(draft.text())) {
                return GeneratedText.failed("模型没有返回可用文本");
            }
            return GeneratedText.ok(draft.text());
        } catch (RuntimeException ex) {
            String reason = messageOf(ex);
            log.warn(
                    "生成草稿失败 artifact={} requirement={}: {}",
                    key,
                    requirement.getId(),
                    reason);
            return GeneratedText.failed(reason);
        }
    }

    private List<EffectiveItem> conventionsFor(AuthUser user, Requirement requirement, String artifactKey) {
        try {
            Project project = projectAccess.requireProjectMember(user, requirement.getProjectId());
            List<EffectiveItem> items =
                    guidanceService.applicableConventions(project.getTenantId(), project.getId(), artifactKey);
            return items == null ? List.of() : items;
        } catch (RuntimeException ex) {
            log.warn("加载适用规约失败 requirement={}: {}", requirement.getId(), messageOf(ex));
            return List.of();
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
        if (SceneCatalog.isVersionedKey(key)) {
            RequirementArtifact current = currentArtifact(requirement.getId(), key);
            return current == null ? null : current.getBody();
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

    private Requirement requireOpen(AuthUser user, String requirementId) {
        Requirement requirement = requireVisible(user, requirementId);
        if (RequirementStatusMachine.isClosed(requirement.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "已关闭的需求不能再修改或确认生成物");
        }
        if (RequirementStatusMachine.isReleased(requirement.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "已发布的需求不能再修改或确认生成物");
        }
        return requirement;
    }

    private Requirement requireRequirement(String requirementId) {
        Requirement requirement = requirementMapper.selectById(requirementId);
        if (requirement == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "需求不存在");
        }
        return requirement;
    }

    private String normalizeKey(AuthUser user, Requirement requirement, String artifactKey) {
        String key = artifactKey == null ? "" : artifactKey.trim().toUpperCase(Locale.ROOT);
        if (!SceneCatalog.ALL_KEYS.contains(key)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知的生成物");
        }
        List<String> allowed = new ArrayList<>(sceneKeys(user, requirement));
        if (!allowed.contains(key)) {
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

    private static String hintFor(String key, String status, ArtifactGenerationJob job) {
        if (job != null && job.active() && key.equals(job.getFromArtifactKey())) {
            if (ArtifactGenerationJob.REGENERATE.equals(job.getJobType())) {
                return "正在根据需求说明重新生成原型图。完成后会新增一版并切换过去；失败则保留当前画布和已有版本。不会进入下一环节。";
            }
            return "正在生成「"
                    + SceneCatalog.label(job.getToArtifactKey())
                    + "」，完成后会进入该环节。你可以继续浏览工作台，不用在这里等待。";
        }
        if (job != null && job.failed() && key.equals(job.getFromArtifactKey())) {
            if (ArtifactGenerationJob.REGENERATE.equals(job.getJobType())) {
                return "根据需求说明重新生成原型图失败"
                        + (notBlank(job.getErrorMessage()) ? "：" + job.getErrorMessage() : "")
                        + "。已保留当前画布和已有版本。可再点「根据需求说明重新生成」，或改用对话微调、直接编辑。";
            }
            return "生成「"
                    + SceneCatalog.label(job.getToArtifactKey())
                    + "」失败"
                    + (notBlank(job.getErrorMessage()) ? "：" + job.getErrorMessage() : "")
                    + "。当前仍停在已确认的「"
                    + SceneCatalog.label(key)
                    + "」。可重试，或先直接编辑 / 按意见更新。";
        }
        return switch (key) {
            case SceneCatalog.REQUIREMENT, SceneCatalog.DEFECT -> "系统已按场景生成说明。确认即可进入下一环节；要改就直接改原文，或在下面写一句修改意见。";
            case SceneCatalog.PROTOTYPE -> "确认原型图后将进入设计稿（若本需求未涉及界面则进入设计文档），不会开始编码，也不会自动合并。可在预览里试玩，或用对话继续改。";
            case SceneCatalog.VISUAL_DESIGN -> "设计稿是在已确认原型上的高保真可点击页面。确认后将进入设计文档，不会开始编码。旧的 Markdown 设计稿仅可只读查看。";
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
            case SceneCatalog.DESIGN -> "请根据需求说明和适用规约写一份可直接确认的设计文档，必须包含：背景与目标、功能说明与页面结构、交互说明、技术方案、数据与校验、规范与约束、验收标准。「规范与约束」应引用适用的平台/租户/本项目规约文档（写明层次和标题），并补充与本需求相关的界面、代码和测试约束。不要把提交规则原文整段粘贴进正文。不要只重复需求原文，不要编造仓库或分支名。";
            case SceneCatalog.PROTOTYPE -> "请根据需求说明和素材库输出一份完整、可直接点击操作的单文件 HTML 界面原型。目标是用户能在预览里直接试玩的真实界面，而不是需求说明、规则文档、Markdown 或设计说明。使用苹果科技白+蓝，蓝色只做强调。用真实控件拼出完整布局（顶栏或对局信息、主操作区、状态反馈），文案写成产品用语，不要 Lorem ipsum、「标题一」「示例文字」。棋盘、按钮、输入、列表都必须是真实 DOM：五子棋必须用 15×15 个格子（button 或带 data-row/data-col 的单元格）画出可见棋盘，并显示当前行棋方、重开和悔棋，点击格子能落子。禁止输出 ...board...、省略号、此处为棋盘、空白 board 容器或只用文字描述棋盘。多页用真实链接或分区，不要写「这里跳转」。脚本写在 script 标签里并用事件监听，不要用内联 onclick。不要编造仓库或分支名。";
            case SceneCatalog.VISUAL_DESIGN -> "请在已确认的 HTML 原型基础上输出一份高保真、可直接点击预览的单文件 HTML 设计稿。只输出 HTML 文档本身，不要写 Markdown 视觉说明或技术方案。必须使用简体中文文案。视觉令牌为苹果科技白+蓝：页面 #F5F5F7，表面 #FFFFFF / #FAFAFC，分割线 #D2D2D7，文字 #1D1D1F / #6E6E73，主色 #007AFF，链接 #0071E3，悬停 #0A84FF。蓝色只做强调。在保持已确认流程与布局的前提下提高保真度，并为关键控件补齐真实状态（默认、悬停、禁用、空态、成功/错误等，按页面需要）。脚本写在 script 标签中并用事件监听，不要使用内联 onclick。每个主要区块加上 id 或 data-page。不要编造仓库或分支名。若用户给了当前稿和修改意见，请在当前稿上做增量修改后输出完整 HTML。";
            case SceneCatalog.DEFECT -> "请把缺陷现象、复现步骤和期望结果写清楚，便于直接开始修复。";
            default -> "请根据用户填写的标题和描述，生成结构清楚、可直接确认的需求说明。只写背景、目标、范围和待确认问题等需求内容，不要写入平台/公司/项目规约，也不要写「规范与约束」章节。";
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

    static String fallbackDesign(
            Requirement requirement, String specBody, List<EffectiveItem> conventions, String failureReason) {
        String source = notBlank(specBody) ? specBody.trim() : nullToEmpty(requirement.getDescription()).trim();
        if (!notBlank(source)) {
            source = "（需求说明暂缺，请按标题「" + requirement.getTitle() + "」补充后再确认。）";
        }
        StringBuilder out = new StringBuilder();
        out.append("# ").append(requirement.getTitle()).append(" 设计文档\n\n");
        if (notBlank(failureReason)) {
            out.append("> 这是本地整理的草稿，因为模型未能生成：")
                    .append(failureReason.trim())
                    .append("。请审阅、补全后确认，或按意见重新生成。\n\n");
        } else {
            out.append("> 这是本地整理的草稿，请审阅、补全后确认。\n\n");
        }
        out.append("## 背景与目标\n\n");
        out.append("围绕「").append(requirement.getTitle()).append("」实现以下目标，并在后续章节展开为可实现、可验收的说明：\n\n");
        out.append(source).append("\n\n");
        out.append("## 功能说明与页面结构\n\n");
        out.append("- 页面应区分默认态、输入中和结果展示，让用户一眼看到当前在做什么。\n");
        out.append("- 按需求说明拆分主要区域（例如输入区、结果区、错误或空状态），不要把全部逻辑堆在一处。\n");
        out.append("- 文案使用简体中文，关键状态变化要能被用户直接看懂。\n\n");
        out.append("## 交互说明\n\n");
        out.append("- 用户完成输入后，按需求描述展示对应结果；输入不合法时给出明确提示，不展示错误结果。\n");
        out.append("- 再次输入应覆盖上一次结果；清空或取消后回到默认状态。\n");
        out.append("- 关键操作应可键盘完成，并避免重复提交造成的闪烁或重复渲染。\n\n");
        out.append("## 技术方案\n\n");
        out.append("- 在现有工程中实现页面、校验和展示逻辑，计算与界面分离，便于测试。\n");
        out.append("- 不编造仓库名或分支名；确认本设计后，由平台按项目已绑定的工具和仓库开工，且不会自动合并。\n");
        out.append("- 不引入与本需求无关的外部依赖，也不把其他项目的模块约束搬过来。\n\n");
        out.append("## 数据与校验\n\n");
        out.append("- 对用户输入做校验：必填、类型、范围和边界（如空值、非法字符、过大或过小的值）。\n");
        out.append("- 校验失败时保留已输入内容，并说明如何修改。\n");
        out.append("- 结果必须与输入一致、可复现，不丢失顺序或关键信息。\n\n");
        out.append("## 规范与约束\n\n");
        out.append(formatConventions(conventions));
        out.append("特征层规范：\n");
        out.append("- 界面与提示使用简体中文（zh-CN）。\n");
        out.append("- 代码保持可读、可测试，校验与展示逻辑应能单独验证。\n");
        out.append("- 实现与提交说明须遵守文档引用中列出的适用规约。\n");
        out.append("- 不编造仓库、分支或未提供的接口。\n\n");
        out.append("## 验收标准\n\n");
        out.append("- 按需求说明，给定合法输入即可得到正确、完整的展示结果。\n");
        out.append("- 非法或空输入有明确提示，页面不崩溃、不展示误导性结果。\n");
        out.append("- 覆盖典型路径与边界情况，测试要点可执行。\n");
        out.append("- 文档引用中的适用规约在实现和提交说明中得到遵守。\n");
        return out.toString();
    }

    static String formatConventions(List<EffectiveItem> conventions) {
        if (conventions == null || conventions.isEmpty()) {
            return "当前项目没有额外的目录规约。仍应遵守下列特征层规范。完整条文如有，见页面「文档引用」。\n\n";
        }
        StringBuilder out = new StringBuilder();
        out.append("下列适用规约请在实现中遵守，完整条文见页面「文档引用」，本节只引用文档标题，不粘贴提交规则原文：\n\n");
        for (EffectiveItem item : conventions) {
            out.append("- [")
                    .append(scopeLabel(item.scope()))
                    .append("] ")
                    .append(item.title() == null || item.title().isBlank() ? "未命名" : item.title().trim())
                    .append("\n");
        }
        out.append("\n");
        return out.toString();
    }

    static String scopeLabel(String scope) {
        if ("PLATFORM".equals(scope)) {
            return "平台";
        }
        if ("TENANT".equals(scope)) {
            return "公司";
        }
        if ("PROJECT".equals(scope)) {
            return "项目";
        }
        return scope == null || scope.isBlank() ? "-" : scope;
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



    private PendingStart enqueueGenerateNext(
            AuthUser user,
            Requirement requirement,
            String fromKey,
            String toKey,
            String sourceBody,
            ConfirmArtifactRequest request,
            List<String> notices) {
        String target = notBlank(toKey) ? toKey : SceneCatalog.DESIGN;
        ArtifactGenerationJob job = insertJob(
                user,
                requirement,
                fromKey,
                target,
                ArtifactGenerationJob.GENERATE_NEXT,
                sourceBody,
                request,
                null);
        notices.add(generateQueuedNotice(fromKey, target));
        return new PendingStart(null, job.getId(), notices);
    }

    private PendingStart enqueueStartCoding(
            AuthUser user,
            Requirement requirement,
            String fromKey,
            String toKey,
            String sourceBody,
            ConfirmArtifactRequest request,
            String defectId,
            String notice,
            List<String> notices) {
        ArtifactGenerationJob job = insertJob(
                user,
                requirement,
                fromKey,
                notBlank(toKey) ? toKey : keyForCoding(requirement),
                ArtifactGenerationJob.START_CODING,
                sourceBody,
                request,
                defectId);
        notices.add(notice);
        return new PendingStart(null, job.getId(), notices);
    }

    private ArtifactGenerationJob insertJob(
            AuthUser user,
            Requirement requirement,
            String fromKey,
            String toKey,
            String jobType,
            String sourceBody,
            ConfirmArtifactRequest request,
            String defectId) {
        return insertJob(
                user,
                requirement,
                fromKey,
                toKey,
                jobType,
                sourceBody,
                request,
                defectId,
                "ARTIFACT_GENERATE_QUEUED",
                "已确认「" + SceneCatalog.label(fromKey) + "」，排队生成「" + SceneCatalog.label(toKey) + "」");
    }

    private ArtifactGenerationJob insertJob(
            AuthUser user,
            Requirement requirement,
            String fromKey,
            String toKey,
            String jobType,
            String sourceBody,
            ConfirmArtifactRequest request,
            String defectId,
            String action,
            String summary) {
        ArtifactGenerationJob active = activeJob(requirement.getId());
        if (active != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, activeJobMessage(active));
        }
        ArtifactGenerationJob job = new ArtifactGenerationJob();
        job.setId(UUID.randomUUID().toString());
        job.setRequirementId(requirement.getId());
        job.setFromArtifactKey(fromKey);
        job.setToArtifactKey(toKey);
        job.setJobType(jobType);
        job.setStatus(ArtifactGenerationJob.PENDING);
        job.setSourceBody(sourceBody);
        job.setTitle(request != null ? request.title() : null);
        job.setComment(request != null ? request.comment() : null);
        job.setTaskTitles(encodeTaskTitles(request, defectId));
        job.setRequestedBy(user.userId());
        job.setCreatedAt(Instant.now());
        artifactGenerationJobMapper.insert(job);
        recordAction(user, requirement, action, summary);
        return job;
    }

    private void rejectIfBusy(String requirementId) {
        ArtifactGenerationJob active = activeJob(requirementId);
        if (active != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, activeJobMessage(active));
        }
    }

    private static String activeJobMessage(ArtifactGenerationJob job) {
        if (job != null && ArtifactGenerationJob.REGENERATE.equals(job.getJobType())) {
            return "正在根据需求说明重新生成「"
                    + SceneCatalog.label(job.getToArtifactKey())
                    + "」，请稍候，不要重复提交";
        }
        String target = job == null ? "下一环节" : SceneCatalog.label(job.getToArtifactKey());
        return "正在生成「" + target + "」，请稍候，不要重复确认";
    }

    private static String generateQueuedNotice(String fromKey, String toKey) {
        String suffix = SceneCatalog.isCodingKey(toKey)
                ? "完成后会进入该环节；失败则停在当前已确认节点并展示原因。你可以继续浏览工作台。"
                : "完成后会进入该环节；失败则停在当前已确认节点并展示原因。不会开始编码，也不会自动合并。你可以继续浏览工作台。";
        return SceneCatalog.label(fromKey) + "已确认，正在后台生成" + SceneCatalog.label(toKey) + "。" + suffix;
    }

    private void scheduleProcess(String jobId) {
        if (!notBlank(jobId) || artifactGenerationExecutor == null) {
            return;
        }
        Runnable task = () -> {
            try {
                processJob(jobId);
            } catch (RuntimeException ex) {
                log.warn("后台生成任务失败 job={}: {}", jobId, messageOf(ex));
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    artifactGenerationExecutor.execute(task);
                }
            });
        } else {
            artifactGenerationExecutor.execute(task);
        }
    }

    public int processPendingJobs() {
        List<ArtifactGenerationJob> pending = artifactGenerationJobMapper.selectList(
                new LambdaQueryWrapper<ArtifactGenerationJob>()
                        .eq(ArtifactGenerationJob::getStatus, ArtifactGenerationJob.PENDING)
                        .orderByAsc(ArtifactGenerationJob::getCreatedAt)
                        .last("limit 5"))
                .stream()
                .filter(item -> ArtifactGenerationJob.PENDING.equals(item.getStatus()))
                .sorted((a, b) -> createdAt(a).compareTo(createdAt(b)))
                .limit(5)
                .toList();
        int n = 0;
        for (ArtifactGenerationJob job : pending) {
            try {
                if (processJob(job.getId())) {
                    n++;
                }
            } catch (RuntimeException ex) {
                log.warn("处理排队生成失败 job={}: {}", job.getId(), messageOf(ex));
            }
        }
        return n;
    }

    public int failInterruptedRunningJobs() {
        return failActiveOlderThan(Duration.ZERO, true);
    }

    public int failStaleRunningJobs(Duration timeout) {
        return failActiveOlderThan(timeout == null ? staleTimeout() : timeout, false);
    }

    public boolean processJob(String jobId) {
        if (!notBlank(jobId) || !claimJob(jobId)) {
            return false;
        }
        ArtifactGenerationJob job = artifactGenerationJobMapper.selectById(jobId);
        if (job == null) {
            return false;
        }
        try {
            AuthUser user = authService.requireUser(job.getRequestedBy());
            Requirement requirement = requireRequirement(job.getRequirementId());
            if (RequirementStatusMachine.isClosed(requirement.getStatus())) {
                failJob(job, "需求已关闭，已停止本次生成。");
                return true;
            }
            if (RequirementStatusMachine.isReleased(requirement.getStatus())) {
                failJob(job, "需求已发布，已停止本次生成。");
                return true;
            }
            if (ArtifactGenerationJob.START_CODING.equals(job.getJobType())) {
                runStartCoding(user, requirement, job);
            } else if (ArtifactGenerationJob.REGENERATE.equals(job.getJobType())) {
                runRegenerate(user, requirement, job);
            } else {
                runGenerateNext(user, requirement, job);
            }
            return true;
        } catch (RuntimeException ex) {
            failJob(job, messageOf(ex));
            return true;
        }
    }

    private boolean claimJob(String jobId) {
        ArtifactGenerationJob job = artifactGenerationJobMapper.selectById(jobId);
        if (job == null || !ArtifactGenerationJob.PENDING.equals(job.getStatus())) {
            return false;
        }
        Instant now = Instant.now();
        job.setStatus(ArtifactGenerationJob.RUNNING);
        job.setStartedAt(now);
        job.setHeartbeatAt(now);
        artifactGenerationJobMapper.updateById(job);
        return true;
    }

    private void runGenerateNext(AuthUser user, Requirement requirement, ArtifactGenerationJob job) {
        String toKey = job.getToArtifactKey();
        String source = notBlank(job.getSourceBody())
                ? job.getSourceBody()
                : currentBody(requirement, job.getFromArtifactKey());
        if (SceneCatalog.PROTOTYPE.equals(toKey)) {
            if (currentArtifact(requirement.getId(), SceneCatalog.PROTOTYPE) == null) {
                GeneratedText generated = generatePrototypeWithRetry(
                        user, requirement, defaultGenerateHint(SceneCatalog.PROTOTYPE), source);
                if (abandonIfExpired(job)) {
                    return;
                }
                if (generated.ok()) {
                    persistVersion(user, requirement, SceneCatalog.PROTOTYPE, generated.text(), "text/html", "MODEL", null);
                    appendMessage(
                            user,
                            requirement,
                            SceneCatalog.PROTOTYPE,
                            "system",
                            "已根据需求说明在画布中生成第 1 版原型，可预览操作、用对话修改，或在画布上微调。",
                            1);
                } else {
                    String reason = notBlank(generated.error()) ? generated.error() : "模型未能生成可用的原型图";
                    persistPrototypeFallback(user, requirement, reason);
                    appendMessage(
                            user,
                            requirement,
                            SceneCatalog.PROTOTYPE,
                            "system",
                            "模型未能生成可用的原型图"
                                    + "：" + reason
                                    + "。已整理一份可点击的本地草稿，请在「可点击预览」中试玩，或继续修改。",
                            1);
                }
            }
        } else if (SceneCatalog.VISUAL_DESIGN.equals(toKey)) {
            if (currentArtifact(requirement.getId(), SceneCatalog.VISUAL_DESIGN) == null) {
                String prototype = currentPrototypeHtml(requirement.getId());
                GeneratedText generated = generateForKey(
                        user,
                        requirement,
                        SceneCatalog.VISUAL_DESIGN,
                        defaultGenerateHint(SceneCatalog.VISUAL_DESIGN),
                        notBlank(prototype) ? prototype : source);
                if (abandonIfExpired(job)) {
                    return;
                }
                if (!generated.ok()) {
                    failJob(job, generated.error());
                    return;
                }
                persistVersion(
                        user, requirement, SceneCatalog.VISUAL_DESIGN, generated.text(), contentTypeForPersist(SceneCatalog.VISUAL_DESIGN, generated.text(), null), "MODEL", null);
            }
        } else if (SceneCatalog.DESIGN.equals(toKey)) {
            if (currentDocumentBody(requirement.getId()) == null) {
                GeneratedText generated = generateText(
                        user, requirement, SceneCatalog.DESIGN, defaultGenerateHint(SceneCatalog.DESIGN), source);
                if (abandonIfExpired(job)) {
                    return;
                }
                if (!generated.ok()) {
                    failJob(job, generated.error());
                    return;
                }
                lifecycleService.saveDesignDocument(
                        user,
                        requirement.getId(),
                        new SaveDocumentRequest(requirement.getTitle() + " 设计文档", generated.text()));
            }
        } else {
            failJob(job, "不支持生成「" + SceneCatalog.label(toKey) + "」");
            return;
        }
        if (abandonIfExpired(job)) {
            return;
        }
        advanceAfterSpecIfNeeded(user, requirement, job);
        succeedJob(job);
        recordAction(
                user,
                requireRequirement(requirement.getId()),
                "ARTIFACT_GENERATE_DONE",
                "已生成「" + SceneCatalog.label(toKey) + "」并进入该环节");
    }

    private void runRegenerate(AuthUser user, Requirement requirement, ArtifactGenerationJob job) {
        if (!SceneCatalog.PROTOTYPE.equals(job.getToArtifactKey())) {
            failJob(job, "目前只支持根据需求说明重新生成原型图");
            return;
        }
        int previousCount = artifacts(requirement.getId(), SceneCatalog.PROTOTYPE).size();
        String specBody = notBlank(job.getSourceBody())
                ? job.getSourceBody()
                : currentBody(requirement, SceneCatalog.firstKey(requirement.getSceneKey()));
        GeneratedText generated = generatePrototypeWithRetry(
                user, requirement, regeneratePrototypeHint(requirement, specBody), null);
        if (abandonIfExpired(job)) {
            return;
        }
        if (!generated.ok()) {
            String reason = notBlank(generated.error()) ? generated.error() : "模型未能生成可用的原型图";
            if (currentPrototypeUsable(requirement)) {
                appendMessage(
                        user,
                        requirement,
                        SceneCatalog.PROTOTYPE,
                        "system",
                        "未能根据需求说明重新生成：" + reason + "。已保留当前可用画布和已有版本，可稍后重试，或改用直接编辑。",
                        currentVersionNo(requirement.getId(), SceneCatalog.PROTOTYPE));
                failJob(job, reason);
                return;
            }
            persistPrototypeFallback(user, requirement, reason);
            Integer fallbackVersion = currentVersionNo(requirement.getId(), SceneCatalog.PROTOTYPE);
            appendMessage(
                    user,
                    requirement,
                    SceneCatalog.PROTOTYPE,
                    "system",
                    "未能根据需求说明重新生成："
                            + reason
                            + "。当前画布不是可用界面，已整理一份可点击的本地草稿作为第"
                            + (fallbackVersion == null ? "新" : String.valueOf(fallbackVersion))
                            + "版，请在「可点击预览」中试玩。",
                    fallbackVersion);
            succeedJob(job);
            recordAction(
                    user,
                    requireRequirement(requirement.getId()),
                    "ARTIFACT_REGENERATE_FALLBACK",
                    "重新生成原型图未通过模型校验，已写入可点击的本地草稿");
            return;
        }
        persistVersion(user, requirement, SceneCatalog.PROTOTYPE, generated.text(), "text/html", "MODEL", null);
        Integer versionNo = currentVersionNo(requirement.getId(), SceneCatalog.PROTOTYPE);
        appendMessage(
                user,
                requirement,
                SceneCatalog.PROTOTYPE,
                "system",
                "已根据需求说明重新生成第"
                        + (versionNo == null ? "新" : String.valueOf(versionNo))
                        + "版原型。上一版仍可在版本切换中查看。",
                versionNo);
        if (artifacts(requirement.getId(), SceneCatalog.PROTOTYPE).size() <= previousCount) {
            failJob(job, "重新生成没有写出新的原型版本，已保留原稿。");
            return;
        }
        succeedJob(job);
        recordAction(
                user,
                requireRequirement(requirement.getId()),
                "ARTIFACT_REGENERATE_DONE",
                "已根据需求说明重新生成原型图第" + (versionNo == null ? "新" : String.valueOf(versionNo)) + "版");
    }

    private static String regeneratePrototypeHint(Requirement requirement, String specBody) {
        String source = notBlank(specBody) ? specBody.trim() : nullToEmpty(requirement.getDescription()).trim();
        if (!notBlank(source)) {
            source = "（需求说明暂缺，请按标题「" + requirement.getTitle() + "」生成可点击的界面原型。）";
        }
        return defaultGenerateHint(SceneCatalog.PROTOTYPE)
                + "\n请按已确认的需求说明重新生成完整界面，不要沿用当前画布上的旧稿做增量修改。\n已确认的需求说明：\n"
                + source;
    }

    private void advanceAfterSpecIfNeeded(AuthUser user, Requirement requirement, ArtifactGenerationJob job) {
        Requirement latest = requireRequirement(requirement.getId());
        if (SceneCatalog.isSpecKey(job.getFromArtifactKey()) && "待需求评审".equals(latest.getStatus())) {
            lifecycleService.reviewRequirement(
                    user,
                    latest.getId(),
                    new ReviewDecisionRequest("APPROVED", job.getComment()));
        }
    }

    private void runStartCoding(AuthUser user, Requirement requirement, ArtifactGenerationJob job) {
        Requirement latest = requireRequirement(requirement.getId());
        String previousStatus = latest.getStatus();
        ConfirmArtifactRequest request = requestFrom(job);
        String createdTaskId = null;
        try {
            if (SceneCatalog.isSpecKey(job.getFromArtifactKey()) && "待需求评审".equals(latest.getStatus())) {
                lifecycleService.reviewRequirement(
                        user,
                        latest.getId(),
                        new ReviewDecisionRequest("APPROVED", job.getComment()));
                latest = requireRequirement(requirement.getId());
            }
            if (SceneCatalog.DESIGN.equals(job.getFromArtifactKey())) {
                if ("设计中".equals(latest.getStatus())) {
                    lifecycleService.submitDesignReview(user, latest.getId());
                    latest = requireRequirement(requirement.getId());
                }
                if ("待设计评审".equals(latest.getStatus())) {
                    lifecycleService.reviewDesignDocument(
                            user,
                            latest.getId(),
                            new ReviewDecisionRequest("APPROVED", job.getComment()));
                    latest = requireRequirement(requirement.getId());
                }
            }
            if (abandonIfExpired(job)) {
                revertStatus(latest.getId(), previousStatus);
                return;
            }
            String type = "BUGFIX".equals(SceneCatalog.normalizeScene(latest.getSceneKey())) ? "BUGFIX" : "IMPLEMENT";
            String defectId = decodeDefectId(job.getTaskTitles());
            TaskView task = tryCreateCodingTask(user, latest, type, defectId, request, new ArrayList<>());
            if (task == null) {
                revertStatus(latest.getId(), previousStatus);
                failJob(job, "还不能自动创建编码任务。请在项目管理中补全仓库和工具绑定后重试。");
                return;
            }
            createdTaskId = task.id();
            var started = taskSessionService.start(
                    user,
                    task.id(),
                    new TaskActionRequest("已按项目绑定的工具和仓库自动开工，不再单独创建任务或重新选择绑定"));
            succeedJob(job);
            recordAction(
                    user,
                    requireRequirement(requirement.getId()),
                    "ARTIFACT_CODING_STARTED",
                    "已按项目绑定启动编码，任务状态：" + started.taskStatus());
        } catch (RuntimeException ex) {
            if (createdTaskId != null) {
                cancelQuietly(user, createdTaskId);
            }
            revertStatus(requirement.getId(), previousStatus);
            failJob(job, messageOf(ex));
        }
    }

    private void cancelQuietly(AuthUser user, String taskId) {
        try {
            taskService.cancel(user, taskId, new TaskActionRequest("启动编码失败，已取消刚创建的任务"));
        } catch (RuntimeException ex) {
            log.warn("启动失败后取消任务未成功 task={}: {}", taskId, messageOf(ex));
        }
    }

    private void revertStatus(String requirementId, String previousStatus) {
        if (!notBlank(previousStatus)) {
            return;
        }
        Requirement latest = requireRequirement(requirementId);
        if (previousStatus.equals(latest.getStatus())) {
            return;
        }
        if (RequirementStatusMachine.isClosed(latest.getStatus())
                || RequirementStatusMachine.isReleased(latest.getStatus())
                || "已完成".equals(latest.getStatus())) {
            return;
        }
        latest.setStatus(previousStatus);
        latest.setStatusLocked(false);
        requirementMapper.updateById(latest);
    }

    private void succeedJob(ArtifactGenerationJob job) {
        finishJob(job, ArtifactGenerationJob.SUCCEEDED, null);
    }

    private void failJob(ArtifactGenerationJob job, String error) {
        if (!finishJob(job, ArtifactGenerationJob.FAILED, UpstreamCallErrors.userFacing(error))) {
            return;
        }
        log.warn(
                "生成下一环节失败 requirement={} from={} to={}: {}",
                job.getRequirementId(),
                job.getFromArtifactKey(),
                job.getToArtifactKey(),
                job.getErrorMessage());
    }

    private boolean finishJob(ArtifactGenerationJob job, String status, String error) {
        if (job == null || !notBlank(job.getId())) {
            return false;
        }
        ArtifactGenerationJob latest = artifactGenerationJobMapper.selectById(job.getId());
        if (latest == null || !latest.active()) {
            return false;
        }
        Instant now = Instant.now();
        latest.setStatus(status);
        latest.setErrorMessage(error);
        latest.setFinishedAt(now);
        latest.setHeartbeatAt(now);
        artifactGenerationJobMapper.updateById(latest);
        job.setStatus(latest.getStatus());
        job.setErrorMessage(latest.getErrorMessage());
        job.setFinishedAt(latest.getFinishedAt());
        job.setHeartbeatAt(latest.getHeartbeatAt());
        return true;
    }

    private Duration staleTimeout() {
        return Duration.ofMillis(Math.max(staleMs, 1));
    }

    Instant generationDeadline(ArtifactGenerationJob job, Duration timeout) {
        Duration limit = timeout == null ? Duration.ZERO : timeout;
        Instant start = null;
        if (job != null) {
            if (ArtifactGenerationJob.RUNNING.equals(job.getStatus()) && job.getStartedAt() != null) {
                start = job.getStartedAt();
            } else if (job.getCreatedAt() != null) {
                start = job.getCreatedAt();
            } else if (job.getHeartbeatAt() != null) {
                start = job.getHeartbeatAt();
            }
        }
        if (start == null) {
            start = Instant.EPOCH;
        }
        return start.plus(limit);
    }

    private String timeoutErrorMessage() {
        long minutes = Math.max(1, staleTimeout().toMinutes());
        return "生成超时（超过 " + minutes + " 分钟仍未完成）";
    }

    private void expireStaleJobsFor(String requirementId) {
        if (!notBlank(requirementId)) {
            return;
        }
        for (ArtifactGenerationJob job : jobsOf(requirementId)) {
            expireIfStale(job);
        }
    }

    private boolean expireIfStale(ArtifactGenerationJob job) {
        if (job == null || !job.active()) {
            return false;
        }
        if (Instant.now().isBefore(generationDeadline(job, staleTimeout()))) {
            return false;
        }
        failJob(job, timeoutErrorMessage());
        return true;
    }

    private boolean abandonIfExpired(ArtifactGenerationJob job) {
        if (expireIfStale(job)) {
            return true;
        }
        if (job == null || !notBlank(job.getId())) {
            return true;
        }
        ArtifactGenerationJob latest = artifactGenerationJobMapper.selectById(job.getId());
        return latest == null || !ArtifactGenerationJob.RUNNING.equals(latest.getStatus());
    }

    private int failActiveOlderThan(Duration timeout, boolean runningOnly) {
        Duration limit = timeout == null ? Duration.ZERO : timeout;
        List<ArtifactGenerationJob> found = artifactGenerationJobMapper.selectList(
                new LambdaQueryWrapper<ArtifactGenerationJob>()
                        .in(
                                ArtifactGenerationJob::getStatus,
                                runningOnly
                                        ? List.of(ArtifactGenerationJob.RUNNING)
                                        : List.of(ArtifactGenerationJob.PENDING, ArtifactGenerationJob.RUNNING)));
        if (found == null) {
            return 0;
        }
        Instant now = Instant.now();
        int n = 0;
        for (ArtifactGenerationJob job : found) {
            if (job == null || !job.active()) {
                continue;
            }
            if (runningOnly && !ArtifactGenerationJob.RUNNING.equals(job.getStatus())) {
                continue;
            }
            if (!limit.isZero() && now.isBefore(generationDeadline(job, limit))) {
                continue;
            }
            failJob(job, limit.isZero() ? "生成被中断，请重试。当前仍停在已确认的环节。" : timeoutErrorMessage());
            n++;
        }
        return n;
    }

    private ArtifactGenerationJob activeJob(String requirementId) {
        return jobsOf(requirementId).stream()
                .filter(ArtifactGenerationJob::active)
                .max((a, b) -> createdAt(a).compareTo(createdAt(b)))
                .orElse(null);
    }

    private ArtifactGenerationJob latestJob(String requirementId) {
        return jobsOf(requirementId).stream()
                .max((a, b) -> createdAt(a).compareTo(createdAt(b)))
                .orElse(null);
    }

    private List<ArtifactGenerationJob> jobsOf(String requirementId) {
        List<ArtifactGenerationJob> rows = artifactGenerationJobMapper.selectList(
                new LambdaQueryWrapper<ArtifactGenerationJob>()
                        .eq(ArtifactGenerationJob::getRequirementId, requirementId)
                        .orderByDesc(ArtifactGenerationJob::getCreatedAt));
        if (rows == null) {
            return List.of();
        }
        return rows.stream()
                .filter(item -> requirementId.equals(item.getRequirementId()))
                .toList();
    }

    private static Instant createdAt(ArtifactGenerationJob job) {
        return job.getCreatedAt() == null ? Instant.EPOCH : job.getCreatedAt();
    }

    private ArtifactGenerationJob blockingJob(String requirementId) {
        ArtifactGenerationJob job = latestJob(requirementId);
        if (job == null) {
            return null;
        }
        if (job.active()) {
            return job;
        }
        if (job.failed() && !nextReady(requireRequirement(requirementId), job)) {
            return job;
        }
        return null;
    }

    private boolean nextReady(Requirement requirement, ArtifactGenerationJob job) {
        if (job == null || !notBlank(job.getToArtifactKey())) {
            return false;
        }
        if (ArtifactGenerationJob.REGENERATE.equals(job.getJobType())) {
            return false;
        }
        String toKey = job.getToArtifactKey();
        if (ArtifactGenerationJob.START_CODING.equals(job.getJobType())
                || SceneCatalog.isCodingKey(toKey)) {
            CodingTask task = activeCodingTask(requirement.getId());
            return task != null
                    && !List.of("CANCELLED", "FAILED", "PENDING").contains(task.getStatus());
        }
        if (SceneCatalog.DESIGN.equals(toKey)) {
            return currentDocumentBody(requirement.getId()) != null;
        }
        if (SceneCatalog.isVersionedKey(toKey)) {
            return currentArtifact(requirement.getId(), toKey) != null;
        }
        return false;
    }

    private GenerationView toGenerationView(ArtifactGenerationJob job, List<String> keys) {
        if (job == null || ArtifactGenerationJob.SUCCEEDED.equals(job.getStatus())) {
            return null;
        }
        if (job.failed() && nextReady(requireRequirement(job.getRequirementId()), job)) {
            return null;
        }
        String target = SceneCatalog.label(job.getToArtifactKey());
        String message;
        if (job.active()) {
            if (ArtifactGenerationJob.REGENERATE.equals(job.getJobType())) {
                message = "正在根据需求说明重新生成「" + target + "」。完成后会新增一版并切换过去，不会进入下一环节。";
            } else if (ArtifactGenerationJob.START_CODING.equals(job.getJobType())) {
                message = "正在后台启动编码，完成后才会进入编码环节。";
            } else {
                message = "正在后台生成「" + target + "」，完成后会进入该环节。";
            }
        } else if (ArtifactGenerationJob.REGENERATE.equals(job.getJobType())) {
            message = "根据需求说明重新生成「"
                    + target
                    + "」失败"
                    + (notBlank(job.getErrorMessage()) ? "：" + job.getErrorMessage() : "")
                    + "。已保留当前画布和已有版本，可再点「根据需求说明重新生成」。";
        } else {
            message = (ArtifactGenerationJob.START_CODING.equals(job.getJobType())
                            ? "启动编码失败"
                            : "生成「" + target + "」失败")
                    + (notBlank(job.getErrorMessage()) ? "：" + job.getErrorMessage() : "")
                    + "。当前仍停在已确认的「"
                    + SceneCatalog.label(job.getFromArtifactKey())
                    + "」。";
        }
        return new GenerationView(
                job.getId(),
                job.getJobType(),
                job.getStatus(),
                job.getFromArtifactKey(),
                job.getToArtifactKey(),
                message,
                job.getErrorMessage(),
                job.getStartedAt(),
                job.getFinishedAt(),
                job.getCreatedAt(),
                generationDeadline(job, staleTimeout()));
    }

    public List<ArtifactGenerationJob> latestJobsFor(List<String> requirementIds) {
        if (requirementIds == null || requirementIds.isEmpty()) {
            return List.of();
        }
        return artifactGenerationJobMapper.selectList(
                new LambdaQueryWrapper<ArtifactGenerationJob>()
                        .in(ArtifactGenerationJob::getRequirementId, requirementIds)
                        .orderByDesc(ArtifactGenerationJob::getCreatedAt));
    }

    private static String keyForCoding(Requirement requirement) {
        return SceneCatalog.BUGFIX.equals(SceneCatalog.normalizeScene(requirement.getSceneKey()))
                ? SceneCatalog.FIX_PR
                : SceneCatalog.CODING_PR;
    }

    private static String encodeTaskTitles(ConfirmArtifactRequest request, String defectId) {
        StringBuilder out = new StringBuilder();
        if (defectId != null && !defectId.isBlank()) {
            out.append("defect:").append(defectId.trim());
        }
        if (request != null && request.taskTitles() != null) {
            for (String title : request.taskTitles()) {
                if (title == null || title.isBlank()) {
                    continue;
                }
                if (out.length() > 0) {
                    out.append('\n');
                }
                out.append(title.trim());
            }
        }
        return out.length() == 0 ? null : out.toString();
    }

    private static String decodeDefectId(String taskTitles) {
        if (taskTitles == null || taskTitles.isBlank()) {
            return null;
        }
        for (String line : taskTitles.split("\\n")) {
            if (line.startsWith("defect:")) {
                String id = line.substring("defect:".length()).trim();
                return id.isBlank() ? null : id;
            }
        }
        return null;
    }

    private static ConfirmArtifactRequest requestFrom(ArtifactGenerationJob job) {
        List<String> titles = new ArrayList<>();
        if (notBlank(job.getTaskTitles())) {
            for (String line : job.getTaskTitles().split("\\n")) {
                if (line.startsWith("defect:")) {
                    continue;
                }
                if (!line.isBlank()) {
                    titles.add(line.trim());
                }
            }
        }
        return new ConfirmArtifactRequest(
                job.getTitle(),
                job.getSourceBody(),
                job.getComment(),
                titles.isEmpty() ? null : titles,
                null,
                null,
                null);
    }

    private PendingStart startNextAfterSpec(

            AuthUser user, Requirement requirement, String specBody, String next, List<String> notices) {
        return enqueueGenerateNext(
                user,
                requirement,
                SceneCatalog.firstKey(requirement.getSceneKey()),
                next,
                specBody,
                null,
                notices);
    }

    private PendingStart confirmPrototype(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        String body = request != null && notBlank(request.body())
                ? request.body()
                : currentBody(requirement, SceneCatalog.PROTOTYPE);
        if (!notBlank(body)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先生成或完善原型图再确认");
        }
        RequirementArtifact current = currentArtifact(requirement.getId(), SceneCatalog.PROTOTYPE);
        if (current == null || !body.equals(current.getBody())) {
            persistVersion(user, requirement, SceneCatalog.PROTOTYPE, body, "text/html", "USER_EDIT", null);
        }
        markConfirmed(user, requirement.getId(), SceneCatalog.PROTOTYPE);
        List<String> keys = sceneKeys(user, requirement);
        String next = SceneCatalog.nextKey(keys, SceneCatalog.PROTOTYPE);
        if (SceneCatalog.VISUAL_DESIGN.equals(next) || (next == null && keys.contains(SceneCatalog.VISUAL_DESIGN))) {
            return enqueueGenerateNext(
                    user,
                    requireRequirement(requirement.getId()),
                    SceneCatalog.PROTOTYPE,
                    SceneCatalog.VISUAL_DESIGN,
                    body,
                    request,
                    notices);
        }
        if (SceneCatalog.DESIGN.equals(next) || keys.contains(SceneCatalog.DESIGN)) {
            return enqueueGenerateNext(
                    user,
                    requireRequirement(requirement.getId()),
                    SceneCatalog.PROTOTYPE,
                    SceneCatalog.DESIGN,
                    currentBody(requirement, SceneCatalog.firstKey(requirement.getSceneKey())),
                    request,
                    notices);
        }
        notices.add("原型图已确认。当前场景没有后续的设计稿或设计文档。");
        return new PendingStart(null, notices);
    }

    private PendingStart confirmVisualDesign(
            AuthUser user, Requirement requirement, ConfirmArtifactRequest request, List<String> notices) {
        String body = request != null && notBlank(request.body())
                ? request.body()
                : currentBody(requirement, SceneCatalog.VISUAL_DESIGN);
        if (!notBlank(body)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先完善设计稿再确认");
        }
        RequirementArtifact current = currentArtifact(requirement.getId(), SceneCatalog.VISUAL_DESIGN);
        if (current == null || !body.equals(current.getBody())) {
            persistVersion(
                    user,
                    requirement,
                    SceneCatalog.VISUAL_DESIGN,
                    body,
                    contentTypeForPersist(SceneCatalog.VISUAL_DESIGN, body, current),
                    "USER_EDIT",
                    null);
        }
        markConfirmed(user, requirement.getId(), SceneCatalog.VISUAL_DESIGN);
        return enqueueGenerateNext(
                user,
                requireRequirement(requirement.getId()),
                SceneCatalog.VISUAL_DESIGN,
                SceneCatalog.DESIGN,
                designSourceFor(requirement, body),
                request,
                notices);
    }

    private void ensurePrototypeDraft(AuthUser user, Requirement requirement, String specBody, List<String> notices) {
        if (currentArtifact(requirement.getId(), SceneCatalog.PROTOTYPE) != null) {
            return;
        }
        GeneratedText generated = generatePrototypeWithRetry(
                user, requirement, defaultGenerateHint(SceneCatalog.PROTOTYPE), specBody);
        if (!generated.ok()) {
            String reason = notBlank(generated.error()) ? generated.error() : "模型未能生成可用的原型图";
            persistPrototypeFallback(user, requirement, reason);
            notices.add("模型未能生成可用的原型图：" + reason + "。已整理一份可点击的本地草稿，请审阅或继续修改。");
            appendMessage(user, requirement, SceneCatalog.PROTOTYPE, "system", notices.get(notices.size() - 1), 1);
            return;
        }
        persistVersion(user, requirement, SceneCatalog.PROTOTYPE, generated.text(), "text/html", "MODEL", null);
        appendMessage(user, requirement, SceneCatalog.PROTOTYPE, "system", "已根据需求说明在画布中生成第 1 版原型，可预览操作、用对话修改，或在画布上微调。", 1);
    }

    private void ensureVisualDesignDraft(AuthUser user, Requirement requirement, List<String> notices) {
        if (currentArtifact(requirement.getId(), SceneCatalog.VISUAL_DESIGN) != null) {
            return;
        }
        String prototype = currentPrototypeHtml(requirement.getId());
        GeneratedText generated = generateForKey(
                user,
                requirement,
                SceneCatalog.VISUAL_DESIGN,
                defaultGenerateHint(SceneCatalog.VISUAL_DESIGN),
                prototype);
        if (!generated.ok()) {
            String fallback = fallbackVisualDesign(requirement, prototype, conventionsFor(user, requirement, SceneCatalog.VISUAL_DESIGN), generated.error());
            persistVersion(user, requirement, SceneCatalog.VISUAL_DESIGN, fallback, contentTypeForPersist(SceneCatalog.VISUAL_DESIGN, fallback, null), "FALLBACK", generated.error());
            notices.add("模型未能生成设计稿"
                    + (notBlank(generated.error()) ? "：" + generated.error() : "")
                    + "。已根据已确认原型和适用规约整理一版本地草稿。");
            return;
        }
        persistVersion(user, requirement, SceneCatalog.VISUAL_DESIGN, generated.text(), contentTypeForPersist(SceneCatalog.VISUAL_DESIGN, generated.text(), null), "MODEL", null);
    }

    private GeneratedText generateForKey(
            AuthUser user, Requirement requirement, String key, String instruction, String currentBody) {
        String enriched = enrichInstruction(user, requirement, key, instruction, currentBody);
        GeneratedText generated = generateText(user, requirement, key, enriched, currentBody);
        if (!generated.ok()) {
            return generated;
        }
        if (SceneCatalog.PROTOTYPE.equals(key)) {
            String html = PrototypeHtml.extractHtml(generated.text());
            if (!notBlank(html)) {
                return GeneratedText.failed("模型没有返回可用的 HTML 原型");
            }
            html = PrototypeHtml.materializePlayableBoard(html, requirement);
            if (PrototypeHtml.shouldRejectAsNonUi(html, requirement)) {
                return GeneratedText.failed("模型返回的是说明文档或占位草稿，而不是可操作的界面");
            }
            return GeneratedText.ok(html);
        }
        return generated;
    }

    private GeneratedText generatePrototypeWithRetry(
            AuthUser user, Requirement requirement, String instruction, String currentBody) {
        GeneratedText first = generateForKey(user, requirement, SceneCatalog.PROTOTYPE, instruction, currentBody);
        if (first.ok() || UpstreamCallErrors.isRateLimited(first.error())) {
            return first;
        }
        if (isRejectedNonUi(first.error())) {
            String retryHint = (instruction == null ? "" : instruction)
                    + "\n上次输出已被拒绝，因为它不是可点击的真实界面。必须输出完整单文件 HTML，棋盘、列表、表单都要写成真实 DOM 格子或控件，"
                    + "禁止 ...board...、省略号棋盘或只用文字描述界面。";
            GeneratedText second = generateForKey(user, requirement, SceneCatalog.PROTOTYPE, retryHint, null);
            if (second.ok()) {
                return second;
            }
            if (UpstreamCallErrors.isRateLimited(second.error())) {
                return second;
            }
        }
        return first;
    }

    private static boolean isRejectedNonUi(String error) {
        return error != null && (error.contains("说明文档") || error.contains("占位草稿") || error.contains("不是可操作的界面"));
    }

    private boolean currentPrototypeUsable(Requirement requirement) {
        return PrototypeHtml.isUsable(currentPrototypeHtml(requirement.getId()), requirement);
    }

    private String persistPrototypeFallback(AuthUser user, Requirement requirement, String reason) {
        String fallback = PrototypeHtml.fallback(
                requirement, assetsFor(user, requirement), notBlank(reason) ? reason : "模型未能生成可用的原型图");
        persistVersion(user, requirement, SceneCatalog.PROTOTYPE, fallback, "text/html", "FALLBACK", reason);
        return fallback;
    }

    private String enrichInstruction(
            AuthUser user, Requirement requirement, String key, String instruction, String currentBody) {
        StringBuilder out = new StringBuilder();
        if (SceneCatalog.PROTOTYPE.equals(key) || SceneCatalog.VISUAL_DESIGN.equals(key)) {
            out.append("视觉令牌：页面 #F5F5F7，表面 #FFFFFF / #FAFAFC，分割线 #D2D2D7，文字 #1D1D1F / #6E6E73，主色 #007AFF，链接 #0071E3，悬停 #0A84FF。蓝色只做强调，不要铺满整页。不要编造仓库名或分支名。\n");
            out.append(assetLibraryService.digest(assetsFor(user, requirement))).append("\n");
        }
        if (SceneCatalog.VISUAL_DESIGN.equals(key)) {
            String prototype = currentPrototypeHtml(requirement.getId());
            if (notBlank(prototype)) {
                out.append("已确认或当前的原型 HTML：\n").append(truncate(prototype, 12000)).append("\n");
            }
        }
        out.append(instruction == null ? "" : instruction);
        if ((SceneCatalog.PROTOTYPE.equals(key) || SceneCatalog.VISUAL_DESIGN.equals(key)) && notBlank(currentBody)
                && SceneCatalog.looksLikeHtml(currentBody)) {
            out.append("\n请在当前 HTML 上做增量修改，并输出完整的单文件 HTML。");
        }
        return out.toString();
    }

    private List<AssetLibraryItem> assetsFor(AuthUser user, Requirement requirement) {
        try {
            return assetLibraryService.listItems(user, requirement.getProjectId());
        } catch (RuntimeException ex) {
            log.warn("加载素材库失败 project={}: {}", requirement.getProjectId(), messageOf(ex));
            return List.of();
        }
    }

    private String resolveCurrentKey(Requirement requirement, List<String> keys) {
        ArtifactGenerationJob job = blockingJob(requirement.getId());
        if (job != null && notBlank(job.getFromArtifactKey())) {
            return job.getFromArtifactKey();
        }
        String status = requirement.getStatus();
        if (RequirementStatusMachine.isClosed(status)
                && requirement.getClosedFromStatus() != null
                && !requirement.getClosedFromStatus().isBlank()) {
            status = requirement.getClosedFromStatus();
        }
        if ("待分析".equals(status) || "待需求评审".equals(status) || status == null) {
            return keys == null || keys.isEmpty() ? SceneCatalog.firstKey(requirement.getSceneKey()) : keys.get(0);
        }
        if ("待开发".equals(status) || "开发中".equals(status)) {
            return firstPresent(keys, SceneCatalog.BUGFIX.equals(SceneCatalog.normalizeScene(requirement.getSceneKey()))
                    ? SceneCatalog.FIX_PR
                    : SceneCatalog.CODING_PR);
        }
        if ("测试中".equals(status)) {
            return firstPresent(
                    keys,
                    SceneCatalog.BUGFIX.equals(SceneCatalog.normalizeScene(requirement.getSceneKey()))
                            ? SceneCatalog.REGRESSION
                            : SceneCatalog.TEST);
        }
        if ("待验收".equals(status)) {
            return firstPresent(keys, SceneCatalog.ACCEPTANCE);
        }
        if ("已完成".equals(status) || "已发布".equals(status)) {
            return firstPresent(keys, SceneCatalog.RELEASE);
        }
        if ("设计中".equals(status) || "待设计评审".equals(status)) {
            return resolveDesignPhaseKey(requirement, keys, status);
        }
        return keys == null || keys.isEmpty() ? SceneCatalog.firstKey(requirement.getSceneKey()) : keys.get(0);
    }

    private String resolveDesignPhaseKey(Requirement requirement, List<String> keys, String status) {
        if (SceneCatalog.BUGFIX.equals(SceneCatalog.normalizeScene(requirement.getSceneKey()))) {
            if (keys != null) {
                for (String key : keys) {
                    if (SceneCatalog.PROTOTYPE.equals(key)
                            || SceneCatalog.VISUAL_DESIGN.equals(key)
                            || SceneCatalog.DESIGN.equals(key)
                            || SceneCatalog.DEFECT.equals(key)) {
                        if (SceneCatalog.DEFECT.equals(key)) {
                            continue;
                        }
                        if (SceneCatalog.isVersionedKey(key) && !isConfirmed(requirement.getId(), key)) {
                            return key;
                        }
                        if (SceneCatalog.DESIGN.equals(key)) {
                            return key;
                        }
                    }
                }
            }
            return SceneCatalog.DEFECT;
        }
        boolean hasPrototype = currentArtifact(requirement.getId(), SceneCatalog.PROTOTYPE) != null;
        boolean hasDesign = currentDocumentBody(requirement.getId()) != null;
        boolean legacy = hasDesign && !hasPrototype;
        if (legacy || "待设计评审".equals(status)) {
            return firstPresent(keys, SceneCatalog.DESIGN);
        }
        List<String> walk = keys == null || keys.isEmpty() ? SceneCatalog.FEATURE_KEYS : keys;
        for (String key : walk) {
            if (SceneCatalog.isSpecKey(key)) {
                continue;
            }
            if (SceneCatalog.PROTOTYPE.equals(key)) {
                if (currentArtifact(requirement.getId(), key) == null || !isConfirmed(requirement.getId(), key)) {
                    return SceneCatalog.PROTOTYPE;
                }
                continue;
            }
            if (SceneCatalog.VISUAL_DESIGN.equals(key)) {
                if (currentArtifact(requirement.getId(), key) == null || !isConfirmed(requirement.getId(), key)) {
                    return SceneCatalog.VISUAL_DESIGN;
                }
                continue;
            }
            if (SceneCatalog.DESIGN.equals(key)) {
                return SceneCatalog.DESIGN;
            }
        }
        return firstPresent(keys, SceneCatalog.DESIGN);
    }

    private String firstPresent(List<String> keys, String wanted) {
        if (keys != null && keys.contains(wanted)) {
            return wanted;
        }
        return wanted;
    }

    private String nextAfterSpec(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return SceneCatalog.PROTOTYPE;
        }
        for (String key : keys) {
            if (SceneCatalog.isSpecKey(key)) {
                continue;
            }
            return key;
        }
        return SceneCatalog.DESIGN;
    }

    private List<String> sceneKeys(AuthUser user, Requirement requirement) {
        Project project = projectAccess.requireProjectMember(user, requirement.getProjectId());
        SceneView scene = sceneConfigService.requireEnabled(project, requirement.getSceneKey());
        return artifactKeysFor(requirement, scene);
    }

    private static List<String> artifactKeysFor(Requirement requirement, SceneView scene) {
        if (requirement != null && notBlank(requirement.getArtifactKeys())) {
            return SceneConfigService.readKeys(requirement.getArtifactKeys(), requirement.getSceneKey());
        }
        return scene == null || scene.artifactKeys() == null
                ? SceneCatalog.defaultKeys(requirement == null ? SceneCatalog.FEATURE : requirement.getSceneKey())
                : scene.artifactKeys();
    }

    private static SceneView withArtifactKeys(SceneView scene, List<String> keys) {
        if (scene == null) {
            return null;
        }
        return new SceneView(
                scene.id(),
                scene.projectId(),
                scene.sceneKey(),
                scene.name(),
                scene.enabled(),
                scene.defaultRepositoryId(),
                scene.defaultRepositoryName(),
                scene.defaultRepositoryDirectory(),
                scene.branchNameRule(),
                scene.branchNamePreview(),
                scene.releaseTargetBranch(),
                scene.defaultAgentProfileId(),
                scene.defaultModelProviderId(),
                scene.defaultModelId(),
                keys,
                scene.sortNo());
    }


    private boolean shouldAttachWorkbench(Requirement requirement, String key, String body) {
        if (SceneCatalog.PROTOTYPE.equals(key)) {
            return true;
        }
        if (!SceneCatalog.VISUAL_DESIGN.equals(key)) {
            return false;
        }
        String ct = resolveDisplayContentType(requirement, key, body);
        return ct != null && ct.toLowerCase().contains("html");
    }

    private static String contentTypeForPersist(String key, String body, RequirementArtifact existing) {
        if (SceneCatalog.VISUAL_DESIGN.equals(key)) {
            if (SceneCatalog.looksLikeHtml(body)) {
                return "text/html";
            }
            if (SceneCatalog.looksLikeMarkdownVisual(body)) {
                return "text/markdown";
            }
            if (existing != null && notBlank(existing.getContentType())) {
                return existing.getContentType();
            }
            // New visual designs default to high-fidelity HTML.
            return "text/html";
        }
        if (SceneCatalog.isHtmlKey(key)) {
            return "text/html";
        }
        return "text/markdown";
    }

    private String resolveDisplayContentType(Requirement requirement, String key, String body) {
        if (SceneCatalog.isVersionedKey(key)) {
            RequirementArtifact current = currentArtifact(requirement.getId(), key);
            if (current != null && notBlank(current.getContentType())) {
                return current.getContentType();
            }
        }
        if (SceneCatalog.VISUAL_DESIGN.equals(key)) {
            if (SceneCatalog.looksLikeMarkdownVisual(body)) {
                return "text/markdown";
            }
            return "text/html";
        }
        if (SceneCatalog.isHtmlKey(key)) {
            return "text/html";
        }
        return "text/markdown";
    }

    private void persistVersion(
            AuthUser user,
            Requirement requirement,
            String key,
            String body,
            String contentType,
            String source,
            String notice) {
        if (!notBlank(body)) {
            return;
        }
        List<RequirementArtifact> existing = artifacts(requirement.getId(), key);
        int nextVersion = existing.stream()
                .map(RequirementArtifact::getVersionNo)
                .filter(item -> item != null)
                .max(Integer::compareTo)
                .orElse(0)
                + 1;
        for (RequirementArtifact row : existing) {
            if (Boolean.TRUE.equals(row.getCurrentFlag())) {
                row.setCurrentFlag(false);
                requirementArtifactMapper.updateById(row);
            }
        }
        RequirementArtifact row = new RequirementArtifact();
        row.setId(java.util.UUID.randomUUID().toString());
        row.setRequirementId(requirement.getId());
        row.setArtifactKey(key);
        row.setVersionNo(nextVersion);
        row.setTitle(SceneCatalog.label(key) + " 第" + nextVersion + "版");
        row.setBody(body);
        row.setContentType(contentType);
        row.setCurrentFlag(true);
        row.setSource(source == null ? "MODEL" : source);
        row.setNotice(notice);
        row.setCreatedBy(user.userId());
        row.setCreatedAt(Instant.now());
        requirementArtifactMapper.insert(row);
    }

    private void markConfirmed(AuthUser user, String requirementId, String key) {
        RequirementArtifact current = currentArtifact(requirementId, key);
        if (current == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "还没有可确认的" + SceneCatalog.label(key));
        }
        current.setConfirmedAt(Instant.now());
        current.setConfirmedBy(user.userId());
        requirementArtifactMapper.updateById(current);
    }

    private void appendMessage(
            AuthUser user, Requirement requirement, String key, String role, String body, Integer versionNo) {
        if (!notBlank(body)) {
            return;
        }
        RequirementArtifactMessage message = new RequirementArtifactMessage();
        message.setId(java.util.UUID.randomUUID().toString());
        message.setRequirementId(requirement.getId());
        message.setArtifactKey(key);
        message.setVersionNo(versionNo);
        message.setRole(role);
        message.setBody(body);
        message.setCreatedBy(user == null ? null : user.userId());
        message.setCreatedAt(Instant.now());
        requirementArtifactMessageMapper.insert(message);
    }

    private List<RequirementArtifact> artifacts(String requirementId, String key) {
        return requirementArtifactMapper.selectList(new LambdaQueryWrapper<RequirementArtifact>()
                .eq(RequirementArtifact::getRequirementId, requirementId)
                .eq(RequirementArtifact::getArtifactKey, key)
                .orderByAsc(RequirementArtifact::getVersionNo))
                .stream()
                .filter(item -> requirementId.equals(item.getRequirementId()) && key.equals(item.getArtifactKey()))
                .sorted((a, b) -> Integer.compare(
                        a.getVersionNo() == null ? 0 : a.getVersionNo(),
                        b.getVersionNo() == null ? 0 : b.getVersionNo()))
                .toList();
    }

    private RequirementArtifact currentArtifact(String requirementId, String key) {
        return artifacts(requirementId, key).stream()
                .filter(item -> Boolean.TRUE.equals(item.getCurrentFlag()))
                .reduce((first, second) -> second)
                .orElse(null);
    }

    private Integer currentVersionNo(String requirementId, String key) {
        RequirementArtifact current = currentArtifact(requirementId, key);
        return current == null ? null : current.getVersionNo();
    }

    private String currentPrototypeHtml(String requirementId) {
        RequirementArtifact current = currentArtifact(requirementId, SceneCatalog.PROTOTYPE);
        return current == null ? null : current.getBody();
    }

    private boolean isConfirmed(String requirementId, String key) {
        return artifacts(requirementId, key).stream().anyMatch(item -> item.getConfirmedAt() != null);
    }

    private PrototypeWorkbenchView workbenchFor(String requirementId, String key, String body) {
        List<RequirementArtifact> rows = artifacts(requirementId, key);
        RequirementArtifact current = rows.stream()
                .filter(item -> Boolean.TRUE.equals(item.getCurrentFlag()))
                .reduce((first, second) -> second)
                .orElse(rows.isEmpty() ? null : rows.get(rows.size() - 1));
        List<ArtifactVersionView> versions = rows.stream()
                .map(item -> new ArtifactVersionView(
                        item.getVersionNo(),
                        item.getTitle(),
                        item.getSource(),
                        item.getNotice(),
                        item.getCreatedAt(),
                        Boolean.TRUE.equals(item.getCurrentFlag()),
                        item.getConfirmedAt() != null,
                        item.getBody()))
                .toList();
        List<ArtifactMessageView> messages = requirementArtifactMessageMapper
                .selectList(new LambdaQueryWrapper<RequirementArtifactMessage>()
                        .eq(RequirementArtifactMessage::getRequirementId, requirementId)
                        .eq(RequirementArtifactMessage::getArtifactKey, key)
                        .orderByAsc(RequirementArtifactMessage::getCreatedAt))
                .stream()
                .filter(item -> requirementId.equals(item.getRequirementId()) && key.equals(item.getArtifactKey()))
                .map(item -> new ArtifactMessageView(
                        item.getId(),
                        item.getRole(),
                        item.getBody(),
                        item.getVersionNo(),
                        item.getCreatedAt()))
                .toList();
        String html = current == null ? body : current.getBody();
        String source = current == null ? null : current.getSource();
        String notice = current == null ? null : current.getNotice();
        return new PrototypeWorkbenchView(
                current == null ? null : current.getVersionNo(),
                source,
                notice,
                "FALLBACK".equals(source),
                html,
                versions,
                messages,
                (SceneCatalog.isHtmlKey(key) || SceneCatalog.looksLikeHtml(html))
                        ? PrototypeHtml.listPages(html)
                        : List.of());
    }

    private static String confirmLabelFor(String key, List<String> keys, ArtifactGenerationJob failedJob) {
        if (failedJob != null
                && failedJob.failed()
                && notBlank(failedJob.getToArtifactKey())
                && !ArtifactGenerationJob.REGENERATE.equals(failedJob.getJobType())) {
            if (ArtifactGenerationJob.START_CODING.equals(failedJob.getJobType())) {
                return "重试启动编码";
            }
            return "重试生成" + SceneCatalog.label(failedJob.getToArtifactKey());
        }
        String next = SceneCatalog.nextKey(keys, key);
        if (SceneCatalog.REQUIREMENT.equals(key)) {
            if (SceneCatalog.PROTOTYPE.equals(next)) {
                return "确认需求说明，进入原型图";
            }
            if (SceneCatalog.VISUAL_DESIGN.equals(next)) {
                return "确认需求说明，进入设计稿";
            }
            if (SceneCatalog.DESIGN.equals(next) || next == null) {
                return "确认需求说明，生成设计文档";
            }
        }
        if (SceneCatalog.DEFECT.equals(key)) {
            if (SceneCatalog.PROTOTYPE.equals(next)) {
                return "确认缺陷说明，进入原型图";
            }
            if (SceneCatalog.DESIGN.equals(next)) {
                return "确认缺陷说明，生成设计文档";
            }
        }
        if (SceneCatalog.PROTOTYPE.equals(key) && SceneCatalog.DESIGN.equals(next)) {
            return "确认原型图，进入设计文档";
        }
        return SceneCatalog.confirmLabel(key);
    }

    private String designSourceFor(Requirement requirement, String visualBody) {
        StringBuilder out = new StringBuilder();
        String spec = currentBody(requirement, SceneCatalog.firstKey(requirement.getSceneKey()));
        if (notBlank(spec)) {
            out.append("需求说明：\n").append(spec).append("\n\n");
        }
        if (notBlank(visualBody)) {
            out.append("已确认设计稿：\n").append(visualBody).append("\n\n");
        }
        String prototype = currentPrototypeHtml(requirement.getId());
        if (notBlank(prototype)) {
            out.append("已确认原型（节选）：\n").append(truncate(prototype, 8000)).append("\n");
        }
        return out.toString();
    }

    static String fallbackVisualDesign(
            Requirement requirement, String prototypeHtml, List<com.forgepilot.system.service.GuidanceService.EffectiveItem> conventions, String failureReason) {
        if (SceneCatalog.looksLikeHtml(prototypeHtml)) {
            String banner = notBlank(failureReason)
                    ? "<!-- 本地整理的高保真设计稿草稿：模型未能生成（" + failureReason.trim() + "）。已在已确认原型上加一层视觉状态示意。 -->\n"
                    : "<!-- 本地整理的高保真设计稿草稿：在已确认原型上补充组件状态示意。 -->\n";
            String polish = """
                    <style data-fp-visual-polish>
                    :root { color-scheme: light; }
                    body { background:#F5F5F7 !important; color:#1D1D1F; font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif; }
                    button, .btn, [role=button] { border-radius:10px; transition:background .15s ease, box-shadow .15s ease, opacity .15s ease; }
                    button:hover, .btn:hover, [role=button]:hover { filter:brightness(1.03); box-shadow:0 1px 2px rgba(0,0,0,.06); }
                    button:disabled, .btn:disabled, [disabled] { opacity:.45; cursor:not-allowed; box-shadow:none; }
                    input, select, textarea { border:1px solid #D2D2D7; border-radius:10px; background:#FAFAFC; }
                    input:focus, select:focus, textarea:focus { outline:2px solid rgba(0,122,255,.35); border-color:#007AFF; }
                    .fp-state-demo { margin:12px; padding:12px 14px; border:1px solid #D2D2D7; border-radius:12px; background:#FFFFFF; }
                    .fp-state-demo h3 { margin:0 0 8px; font-size:14px; color:#6E6E73; font-weight:600; }
                    .fp-state-row { display:flex; flex-wrap:wrap; gap:8px; align-items:center; }
                    .fp-chip { display:inline-flex; align-items:center; height:28px; padding:0 10px; border-radius:999px; font-size:12px; }
                    .fp-chip.is-default { background:#F5F5F7; color:#1D1D1F; }
                    .fp-chip.is-hover { background:#0A84FF; color:#fff; }
                    .fp-chip.is-disabled { background:#E5E5EA; color:#8E8E93; }
                    .fp-chip.is-empty { background:#FFF; border:1px dashed #D2D2D7; color:#6E6E73; }
                    .fp-chip.is-success { background:#E8F8EF; color:#1B7F4A; }
                    .fp-chip.is-error { background:#FDECEC; color:#C0392B; }
                    a, .link { color:#0071E3; }
                    a:hover, .link:hover { color:#0A84FF; }
                    </style>
                    <section class="fp-state-demo" id="fp-visual-states" data-page="组件状态">
                      <h3>组件状态示意（设计稿）</h3>
                      <div class="fp-state-row">
                        <span class="fp-chip is-default">默认</span>
                        <span class="fp-chip is-hover">悬停</span>
                        <span class="fp-chip is-disabled">禁用</span>
                        <span class="fp-chip is-empty">空态</span>
                        <span class="fp-chip is-success">成功</span>
                        <span class="fp-chip is-error">错误</span>
                      </div>
                    </section>
                    """;
            String html = prototypeHtml;
            if (html.toLowerCase().contains("</body>")) {
                int idx = html.toLowerCase().lastIndexOf("</body>");
                html = html.substring(0, idx) + polish + html.substring(idx);
            } else {
                html = html + polish;
            }
            if (html.toLowerCase().contains("<head>")) {
                int idx = html.toLowerCase().indexOf("<head>") + 6;
                html = html.substring(0, idx) + "\n" + banner + html.substring(idx);
            } else {
                html = banner + html;
            }
            return html;
        }
        String title = requirement.getTitle() == null ? "设计稿" : requirement.getTitle();
        String reason = notBlank(failureReason) ? failureReason.trim() : "模型未能生成高保真设计稿";
        return """
                <!DOCTYPE html>
                <html lang="zh-CN">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1" />
                  <title>%s 设计稿</title>
                  <style>
                    :root { color-scheme: light; }
                    body { margin:0; font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif; background:#F5F5F7; color:#1D1D1F; }
                    .wrap { max-width:960px; margin:0 auto; padding:24px; }
                    .card { background:#FFFFFF; border:1px solid #D2D2D7; border-radius:16px; padding:20px; box-shadow:0 1px 2px rgba(0,0,0,.04); }
                    h1 { margin:0 0 8px; font-size:24px; }
                    p { color:#6E6E73; line-height:1.6; }
                    .row { display:flex; flex-wrap:wrap; gap:10px; margin-top:16px; }
                    button { height:36px; padding:0 14px; border:0; border-radius:10px; background:#007AFF; color:#fff; font-weight:600; cursor:pointer; }
                    button:hover { background:#0A84FF; }
                    button:disabled { opacity:.45; cursor:not-allowed; }
                    .ghost { background:#F5F5F7; color:#1D1D1F; }
                    .ghost:hover { background:#EBEBF0; }
                    .note { margin-top:14px; padding:10px 12px; border-radius:10px; background:#FAFAFC; border:1px dashed #D2D2D7; color:#6E6E73; font-size:13px; }
                  </style>
                </head>
                <body>
                  <div class="wrap" id="main" data-page="设计稿">
                    <div class="card">
                      <h1>%s</h1>
                      <p>这是本地整理的高保真设计稿草稿（%s）。确认前请继续按意见更新，或待模型恢复后重新生成。</p>
                      <div class="row">
                        <button type="button">主操作</button>
                        <button type="button" class="ghost">次要操作</button>
                        <button type="button" disabled>禁用</button>
                      </div>
                      <div class="note">空态 / 成功 / 错误等状态应在真实页面控件上体现；本页用于保证设计稿始终可预览。</div>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(title, title, reason);
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max) + "\n…（已截断）";
    }


    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String messageOf(Exception ex) {
        String raw;
        if (ex instanceof ResponseStatusException status && status.getReason() != null) {
            raw = status.getReason();
        } else {
            raw = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        }
        return UpstreamCallErrors.userFacing(raw);
    }

    record GeneratedText(String text, String error) {
        static GeneratedText ok(String text) {
            return new GeneratedText(text, null);
        }

        static GeneratedText failed(String error) {
            return new GeneratedText(null, error);
        }

        boolean ok() {
            return notBlank(text);
        }
    }

    record PendingStart(String taskIdToStart, String jobId, List<String> notices) {
        PendingStart(String taskIdToStart, List<String> notices) {
            this(taskIdToStart, null, notices);
        }
    }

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
            List<DocumentReference> documentReferences,
            List<String> notices,
            CloseActionView closeAction,
            GenerationView generation) {}

    public record GenerationView(
            String jobId,
            String jobType,
            String status,
            String fromArtifactKey,
            String toArtifactKey,
            String message,
            String error,
            Instant startedAt,
            Instant finishedAt,
            Instant createdAt,
            Instant timeoutAt) {}

    public record CloseActionView(
            boolean closable,
            boolean reopenable,
            String closedFromStatus,
            String closedReason,
            int activeTaskCount,
            int runningTaskCount,
            String hint) {}

    public record DocumentReference(String id, String scope, String kind, String title, String body, String effectiveNode) {
        public DocumentReference(String id, String scope, String kind, String title, String body) {
            this(id, scope, kind, title, body, null);
        }
    }

    public record ArtifactGroupView(String name, List<ArtifactItemView> artifacts) {}

    public record ArtifactItemView(
            String key,
            String label,
            String group,
            String state,
            String title,
            String body,
            String contentType,
            boolean editable,
            boolean confirmable,
            String confirmLabel,
            String hint,
            PrototypeWorkbenchView workbench) {}

    public record PrototypeWorkbenchView(
            Integer currentVersionNo,
            String source,
            String notice,
            boolean fallback,
            String html,
            List<ArtifactVersionView> versions,
            List<ArtifactMessageView> messages,
            List<PrototypeHtml.PageRef> pages) {}

    public record ArtifactVersionView(
            Integer versionNo,
            String title,
            String source,
            String notice,
            Instant createdAt,
            boolean current,
            boolean confirmed,
            String body) {}

    public record ArtifactMessageView(String id, String role, String body, Integer versionNo, Instant createdAt) {}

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
