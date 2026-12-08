package com.forgepilot.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forgepilot.execution.domain.CodingTask;
import com.forgepilot.execution.persistence.CodingTaskMapper;
import com.forgepilot.project.domain.AnalysisDraft;
import com.forgepilot.project.domain.Defect;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.domain.Requirement;
import com.forgepilot.project.domain.RequirementDocument;
import com.forgepilot.project.domain.Review;
import com.forgepilot.project.persistence.AnalysisDraftMapper;
import com.forgepilot.project.persistence.DefectMapper;
import com.forgepilot.project.persistence.ProjectMapper;
import com.forgepilot.project.persistence.RequirementDocumentMapper;
import com.forgepilot.project.persistence.RequirementMapper;
import com.forgepilot.project.persistence.ReviewMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.system.auth.AuthUser;
import com.forgepilot.system.port.ModelProviderPort;
import com.forgepilot.system.guidance.EffectiveNode;
import com.forgepilot.system.service.GuidanceService.EffectiveItem;
import com.forgepilot.system.port.ModelProviderPort.PlatformModelRequest;
import com.forgepilot.system.web.GenerateDraftRequest;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AiDraftService {

    private final ProjectAccess projectAccess;
    private final ProjectMapper projectMapper;
    private final RequirementMapper requirementMapper;
    private final AnalysisDraftMapper analysisDraftMapper;
    private final RequirementDocumentMapper documentMapper;
    private final ReviewMapper reviewMapper;
    private final DefectMapper defectMapper;
    private final CodingTaskMapper codingTaskMapper;
    private final ModelProviderPort modelProviderPort;
    private final GuidanceService guidanceService;

    public AiDraftService(
            ProjectAccess projectAccess,
            ProjectMapper projectMapper,
            RequirementMapper requirementMapper,
            AnalysisDraftMapper analysisDraftMapper,
            RequirementDocumentMapper documentMapper,
            ReviewMapper reviewMapper,
            DefectMapper defectMapper,
            CodingTaskMapper codingTaskMapper,
            ModelProviderPort modelProviderPort,
            GuidanceService guidanceService) {
        this.projectAccess = projectAccess;
        this.projectMapper = projectMapper;
        this.requirementMapper = requirementMapper;
        this.analysisDraftMapper = analysisDraftMapper;
        this.documentMapper = documentMapper;
        this.reviewMapper = reviewMapper;
        this.defectMapper = defectMapper;
        this.codingTaskMapper = codingTaskMapper;
        this.modelProviderPort = modelProviderPort;
        this.guidanceService = guidanceService;
    }

    public DraftView generate(AuthUser user, GenerateDraftRequest request) {
        Context context = resolve(user, request);
        String prompt = buildPrompt(request.scene().trim().toUpperCase(Locale.ROOT), request.hint(), context);
        String text = modelProviderPort.complete(
                new PlatformModelRequest(
                        context.providerId, context.modelId, prompt, conversationKey(context)));
        if (text == null || text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型没有返回可用文本");
        }
        String scene = request.scene().trim().toUpperCase(Locale.ROOT);
        String cleaned = DraftSanitizer.sanitize(scene, text);
        if (cleaned == null || cleaned.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型没有返回可用文本");
        }
        return new DraftView(scene, cleaned, context.providerId, context.modelId);
    }

    private Context resolve(AuthUser user, GenerateDraftRequest request) {
        Requirement requirement = null;
        CodingTask task = null;
        Defect defect = null;
        if (request.taskId() != null && !request.taskId().isBlank()) {
            task = codingTaskMapper.selectById(request.taskId());
            if (task == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "任务不存在");
            }
            requirement = requirementMapper.selectById(task.getRequirementId());
        } else if (request.requirementId() != null && !request.requirementId().isBlank()) {
            requirement = requirementMapper.selectById(request.requirementId());
        }
        if (request.defectId() != null && !request.defectId().isBlank()) {
            defect = defectMapper.selectById(request.defectId());
            if (defect == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "缺陷不存在");
            }
            if (requirement == null) {
                requirement = requirementMapper.selectById(defect.getRequirementId());
            }
        }
        String projectId = request.projectId();
        if ((projectId == null || projectId.isBlank()) && requirement != null) {
            projectId = requirement.getProjectId();
        }
        if (projectId == null || projectId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先选择项目或需求，再生成草稿");
        }
        projectAccess.requireProjectMember(user, projectId);
        Project project = projectMapper.selectById(projectId);
        if (project == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "项目不存在");
        }
        if (requirement != null && !projectId.equals(requirement.getProjectId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "需求不属于该项目");
        }
        String providerId = firstNonBlank(
                request.modelProviderId(),
                task == null ? null : task.getModelProviderId(),
                project.getDefaultModelProviderId());
        String modelId = firstNonBlank(
                request.modelId(), task == null ? null : task.getModelId(), project.getDefaultModelId());
        if (providerId == null || modelId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未配置模型，无法生成。请先在项目或任务中绑定模型和 Provider。");
        }
        return new Context(project, requirement, task, defect, providerId, modelId);
    }

    private String buildPrompt(String scene, String hint, Context context) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是 ForgePilot 平台的研发助手。请使用简体中文直接输出可编辑的草稿正文。不要解释过程，不要复述本提示中的任何指令、格式要求或元评论，不要对需求与项目是否匹配发表评论，不要使用 Markdown 代码围栏包裹全文。\n");
        appendContext(prompt, scene, context);
        if (hint != null && !hint.isBlank()) {
            prompt.append("\n用户补充：\n").append(hint.trim()).append("\n");
        }
        prompt.append("\n任务：\n");
        prompt.append(switch (scene) {
            case "REQUIREMENT_ANALYSIS" -> "根据用户提出的需求和项目上下文，写出可直接确认的需求说明，只包含：背景、目标、范围、待确认问题（必要时可补验收要点）。只写这件事本身的需求内容。不要写「规范与约束」章节，不要把平台/公司/项目规约或提交说明规则写入正文，也不要复述输出格式要求。";
            case "REQUIREMENT_REVIEW" -> "根据需求正文和分析稿写出需求评审意见，先给结论（建议通过 / 建议修改），再列要点。";
            case "DESIGN_REWRITE" -> "根据需求、分析稿、适用规约和已有设计（如有）重写一份可直接确认的设计文档。必须使用简体中文，并包含这些章节：背景与目标、功能说明与页面结构、交互说明、技术方案、数据与校验、规范与约束、验收标准。「规范与约束」应引用上下文中的适用规约文档（写明层次和标题），并补充与本需求相关的界面、代码和测试约束。不要把平台/公司提交规则原文整段粘贴进正文，完整条文由页面「文档引用」展示。不要只重复需求原文，不要编造仓库名或分支名，不要把其他项目的约束搬过来。";
            case "DESIGN_REVIEW" -> "根据设计文档写出设计评审意见，先给结论，再列与需求或实现风险相关的要点。";
            case "TASK_BRIEF" -> "根据需求、分析、设计和任务标题写出任务说明：目标、实现要点、验收对照。不要编造仓库或分支名。";
            case "CODE_REVIEW" -> "根据任务说明、交付说明和已有证据写出代码审核意见：验证是否通过、变更是否对齐任务，最后给出建议结论（可通过 / 要求修改）。审核通过不会自动合并。";
            case "ACCEPTANCE" -> "根据需求、任务完成情况和缺陷状态写出验收清单草稿，并给出建议结论。未关闭的 OPEN / IN_FIX 缺陷应阻止验收通过。";
            case "TEST_POINTS" -> "根据需求、设计和任务说明列出回归测试要点，每条一行，尽量可执行。";
            case "DEFECT_DESCRIPTION" -> "根据上下文写出缺陷描述：现象、复现步骤、期望结果、严重程度建议。";
            case "RELEASE_NOTES" -> "根据已验收的需求写出发布说明，简要列出变更和注意事项。";
            case "PROTOTYPE_HTML" -> "根据需求说明、适用规约和素材库，输出一份完整、可直接点击操作的单文件 HTML 界面原型。只输出 HTML 文档本身，不要解释过程，不要输出需求说明或设计文档。必须使用简体中文文案。视觉令牌为苹果科技白+蓝：页面 #F5F5F7，表面 #FFFFFF / #FAFAFC，分割线 #D2D2D7，文字 #1D1D1F / #6E6E73，主色 #007AFF，链接 #0071E3，悬停 #0A84FF。蓝色只做强调，不要把整页铺成蓝色。主区域必须是真实界面：按钮、输入、列表、棋盘格子等都要用 HTML/CSS 实际画出来，禁止用省略号、...board...、此处为棋盘、占位虚线或大段规则说明代替界面。例如「五子棋对战」必须出现可见的 15×15 棋盘格子、当前行棋方、悔棋/重开，点击格子即可落子；规则只能作为次要说明。脚本必须写在 script 标签中并用事件监听，不要使用内联 onclick。每个主要区块加上 id 或 data-page。优先使用用户补充中列出的素材库资源（图标、标识、组件、色板）。不要编造仓库名或分支名，不要引入未提供的外部脚本。若用户给了当前稿和修改意见，请在当前稿上做增量修改后输出完整 HTML。";
            case "VISUAL_DESIGN" -> "根据已确认的 HTML 原型、需求说明和适用规约，输出一份高保真、可直接点击预览的单文件 HTML「设计稿」（不是 Markdown 视觉说明，也不是技术方案）。只输出 HTML 文档本身，不要解释过程。必须使用简体中文文案。视觉令牌为苹果科技白+蓝：页面 #F5F5F7，表面 #FFFFFF / #FAFAFC，分割线 #D2D2D7，文字 #1D1D1F / #6E6E73，主色 #007AFF，链接 #0071E3，悬停 #0A84FF。蓝色只做强调，不要把整页铺成蓝色。在保持已确认原型的页面流程与布局的前提下提高视觉保真度，并为关键控件补齐真实状态（默认、悬停、禁用、空态、成功/错误等，按页面需要）。脚本必须写在 script 标签中并用事件监听，不要使用内联 onclick。每个主要区块加上 id 或 data-page。优先使用用户补充中列出的素材库资源。不要编造仓库名或分支名，不要引入未提供的外部脚本。若用户给了当前稿和修改意见，请在当前稿上做增量修改后输出完整 HTML。";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不支持的生成场景：" + scene);
        });
        return prompt.toString();
    }

    private void appendContext(StringBuilder prompt, String scene, Context context) {
        prompt.append("项目：").append(context.project.getName()).append("\n");
        appendConventions(prompt, scene, context.project);
        if (context.requirement != null) {
            Requirement requirement = context.requirement;
            prompt.append("需求编号：")
                    .append(blankToDash(requirement.getCode()))
                    .append("  标题：")
                    .append(blankToDash(requirement.getTitle()))
                    .append("  状态：")
                    .append(blankToDash(requirement.getStatus()))
                    .append("\n");
            appendBlock(prompt, "需求正文", requirementBody(requirement));
            AnalysisDraft analysis = latestAnalysis(requirement.getId());
            if (analysis != null) {
                appendBlock(prompt, analysis.getConfirmedAt() == null ? "分析稿" : "已确认分析稿", analysis.getBody());
            }
            RequirementDocument document = currentDocument(requirement.getId());
            if (document != null) {
                appendBlock(prompt, "当前设计文档 " + blankToDash(document.getTitle()), document.getBody());
            }
            List<Review> reviews = reviewMapper.selectList(new LambdaQueryWrapper<Review>()
                    .in(Review::getSubjectId, document == null
                            ? List.of(requirement.getId())
                            : List.of(requirement.getId(), document.getId()))
                    .orderByDesc(Review::getCreatedAt));
            if (reviews != null && !reviews.isEmpty()) {
                StringBuilder text = new StringBuilder();
                for (Review review : reviews) {
                    text.append("- ")
                            .append(blankToDash(review.getSubjectType()))
                            .append(" / ")
                            .append(blankToDash(review.getDecision()))
                            .append("：")
                            .append(blankToDash(review.getComment()))
                            .append("\n");
                }
                appendBlock(prompt, "评审结论", text.toString());
            }
        }
        if (context.task != null) {
            CodingTask task = context.task;
            prompt.append("任务编号：")
                    .append(blankToDash(task.getCode()))
                    .append("  标题：")
                    .append(blankToDash(task.getTitle()))
                    .append("  类型：")
                    .append(blankToDash(task.getTaskType()))
                    .append("  状态：")
                    .append(blankToDash(task.getStatus()))
                    .append("\n");
            appendBlock(prompt, "任务说明", task.getDescription());
        }
        if (context.defect != null) {
            Defect defect = context.defect;
            prompt.append("缺陷编号：")
                    .append(blankToDash(defect.getCode()))
                    .append("  标题：")
                    .append(blankToDash(defect.getTitle()))
                    .append("  状态：")
                    .append(blankToDash(defect.getStatus()))
                    .append("\n");
            appendBlock(prompt, "缺陷描述", defect.getDescription());
        }
    }

    private AnalysisDraft latestAnalysis(String requirementId) {
        List<AnalysisDraft> drafts = analysisDraftMapper.selectList(new LambdaQueryWrapper<AnalysisDraft>()
                .eq(AnalysisDraft::getRequirementId, requirementId)
                .isNotNull(AnalysisDraft::getConfirmedAt)
                .orderByDesc(AnalysisDraft::getConfirmedAt));
        if (drafts == null || drafts.isEmpty()) {
            drafts = analysisDraftMapper.selectList(new LambdaQueryWrapper<AnalysisDraft>()
                    .eq(AnalysisDraft::getRequirementId, requirementId));
        }
        return drafts == null || drafts.isEmpty() ? null : drafts.get(0);
    }

    private RequirementDocument currentDocument(String requirementId) {
        List<RequirementDocument> documents = documentMapper.selectList(new LambdaQueryWrapper<RequirementDocument>()
                .eq(RequirementDocument::getRequirementId, requirementId)
                .orderByDesc(RequirementDocument::getUpdatedAt));
        return documents == null || documents.isEmpty() ? null : documents.get(0);
    }

    private static String requirementBody(Requirement requirement) {
        StringBuilder body = new StringBuilder();
        appendNamed(body, "标题", requirement.getTitle());
        appendNamed(body, "说明", requirement.getDescription());
        appendNamed(body, "背景", requirement.getBackground());
        appendNamed(body, "范围", requirement.getScope());
        appendNamed(body, "验收标准", requirement.getAcceptance());
        return body.toString().trim();
    }

    private static void appendNamed(StringBuilder body, String title, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (!body.isEmpty()) {
            body.append("\n\n");
        }
        body.append(title).append("：\n").append(value.trim());
    }

    private void appendConventions(StringBuilder prompt, String scene, Project project) {
        if (project == null || guidanceService == null) {
            return;
        }
        List<EffectiveItem> items = guidanceService.applicableConventions(
                project.getTenantId(), project.getId(), EffectiveNode.ofDraftScene(scene));
        if (items == null || items.isEmpty()) {
            return;
        }
        StringBuilder body = new StringBuilder();
        for (EffectiveItem item : items) {
            body.append("- [")
                    .append(blankToDash(item.scope()))
                    .append("] ")
                    .append(blankToDash(item.title()))
                    .append("：")
                    .append(item.body() == null ? "" : item.body().trim())
                    .append("\n");
        }
        appendBlock(prompt, conventionBlockTitle(scene), body.toString());
    }

    static String conventionBlockTitle(String scene) {
        if (DraftSanitizer.isRequirementScene(scene)) {
            return "适用规约（仅作生成时的参考上下文，不要写入草稿正文，不要单独写「规范与约束」章节，也不要复述平台/公司提交规则原文）";
        }
        if ("DESIGN_REWRITE".equals(scene)) {
            return "适用规约（请在「规范与约束」中引用这些文档的层次和标题，并补充与本需求相关的约束。不要把平台/公司提交规则原文整段粘贴进正文，完整条文由页面「文档引用」展示）";
        }
        if ("VISUAL_DESIGN".equals(scene) || "PROTOTYPE_HTML".equals(scene)) {
            return "适用规约（仅作生成高保真界面时的参考上下文，不要写进 HTML 正文成文档案章节，也不要把提交规则原文整段粘贴进去）";
        }
        return "适用规约（仅作参考上下文，不要把提交规则原文整段粘贴进草稿，完整条文由页面「文档引用」展示）";
    }

    private static void appendBlock(StringBuilder prompt, String title, String body) {

        if (body == null || body.isBlank()) {
            return;
        }
        prompt.append(title).append("：\n").append(clip(body, 6000)).append("\n\n");
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String blankToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private static String conversationKey(Context context) {
        if (context.task != null && context.task.getId() != null && !context.task.getId().isBlank()) {
            return "task:" + context.task.getId().strip();
        }
        if (context.requirement != null
                && context.requirement.getId() != null
                && !context.requirement.getId().isBlank()) {
            return "requirement:" + context.requirement.getId().strip();
        }
        if (context.defect != null && context.defect.getId() != null && !context.defect.getId().isBlank()) {
            return "defect:" + context.defect.getId().strip();
        }
        return "project:" + context.project.getId();
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "\n…（已截断）";
    }

    private static final class Context {
        private final Project project;
        private final Requirement requirement;
        private final CodingTask task;
        private final Defect defect;
        private final String providerId;
        private final String modelId;

        private Context(
                Project project,
                Requirement requirement,
                CodingTask task,
                Defect defect,
                String providerId,
                String modelId) {
            this.project = project;
            this.requirement = requirement;
            this.task = task;
            this.defect = defect;
            this.providerId = providerId;
            this.modelId = modelId;
        }
    }

    public record DraftView(String scene, String text, String modelProviderId, String modelId) {}
}
