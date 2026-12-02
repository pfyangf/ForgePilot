package com.forgepilot.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.forgepilot.execution.persistence.CodingTaskMapper;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.domain.Requirement;
import com.forgepilot.project.persistence.AnalysisDraftMapper;
import com.forgepilot.project.persistence.DefectMapper;
import com.forgepilot.project.persistence.ProjectMapper;
import com.forgepilot.project.persistence.RequirementDocumentMapper;
import com.forgepilot.project.persistence.RequirementMapper;
import com.forgepilot.project.persistence.ReviewMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.system.auth.AuthUser;
import com.forgepilot.system.port.ModelProviderPort;
import com.forgepilot.system.service.GuidanceService.EffectiveItem;
import com.forgepilot.system.port.ModelProviderPort.PlatformModelRequest;
import com.forgepilot.system.web.GenerateDraftRequest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.server.ResponseStatusException;

class AiDraftServiceTest {

    private final ProjectAccess projectAccess = mock(ProjectAccess.class);
    private final ProjectMapper projectMapper = mock(ProjectMapper.class);
    private final RequirementMapper requirementMapper = mock(RequirementMapper.class);
    private final AnalysisDraftMapper analysisDraftMapper = mock(AnalysisDraftMapper.class);
    private final RequirementDocumentMapper documentMapper = mock(RequirementDocumentMapper.class);
    private final ReviewMapper reviewMapper = mock(ReviewMapper.class);
    private final DefectMapper defectMapper = mock(DefectMapper.class);
    private final CodingTaskMapper codingTaskMapper = mock(CodingTaskMapper.class);
    private final ModelProviderPort modelProviderPort = mock(ModelProviderPort.class);
    private final GuidanceService guidanceService = mock(GuidanceService.class);
    private AiDraftService service;

    @BeforeEach
    void setUp() {
        service = new AiDraftService(
                projectAccess,
                projectMapper,
                requirementMapper,
                analysisDraftMapper,
                documentMapper,
                reviewMapper,
                defectMapper,
                codingTaskMapper,
                modelProviderPort,
                guidanceService);
        Project project = new Project();
        project.setId("p1");
        project.setTenantId("tenant");
        project.setName("示例项目");
        project.setDefaultModelProviderId("prov");
        project.setDefaultModelId("gpt-5");
        when(projectMapper.selectById("p1")).thenReturn(project);
        when(guidanceService.applicableConventions(org.mockito.ArgumentMatchers.eq("tenant"), org.mockito.ArgumentMatchers.eq("p1"), org.mockito.ArgumentMatchers.any()))
                .thenAnswer(inv -> {
                    String key = inv.getArgument(2);
                    if ("CODING_PR".equals(key) || "FIX_PR".equals(key)) {
                        return List.of(
                                new EffectiveItem("PLATFORM", "提交说明", "平台要求写明动机", "g1", "CONVENTION", "ENGINEERING"),
                                new EffectiveItem("TENANT", "提交说明", "公司要求带工单号", "g2", "CONVENTION", "ENGINEERING"));
                    }
                    if ("REQUIREMENT".equals(key) || "DEFECT".equals(key)) {
                        return List.of(
                                new EffectiveItem(
                                        "PLATFORM",
                                        "需求说明规约",
                                        "应写清背景、目标、范围",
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
                    if ("DESIGN".equals(key) || "PROTOTYPE".equals(key) || "VISUAL_DESIGN".equals(key)) {
                        return List.of(
                                new EffectiveItem(
                                        "PLATFORM", "设计文档规约", "须包含规定章节", "g-design", "CONVENTION", "DESIGN"),
                                new EffectiveItem(
                                        "PLATFORM",
                                        "确认或编辑与正文边界",
                                        "须确认或编辑后再进入下一环节",
                                        "g-global",
                                        "CONVENTION",
                                        "GLOBAL"));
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
        Requirement requirement = new Requirement();
        requirement.setId("r1");
        requirement.setProjectId("p1");
        requirement.setCode("REQ-PAY-1");
        requirement.setTitle("支付");
        requirement.setDescription("支持支付");
        when(requirementMapper.selectById("r1")).thenReturn(requirement);
        when(analysisDraftMapper.selectList(any())).thenReturn(List.of());
        when(documentMapper.selectList(any())).thenReturn(List.of());
        when(reviewMapper.selectList(any())).thenReturn(List.of());
    }

    @Test
    void generateUsesProviderAndReturnsEditableText() {
        when(modelProviderPort.complete(any())).thenReturn("验收清单草稿");
        var draft = service.generate(
                user(),
                new GenerateDraftRequest("ACCEPTANCE", "p1", "r1", null, null, null, null, null));
        assertThat(draft.text()).isEqualTo("验收清单草稿");
        assertThat(draft.scene()).isEqualTo("ACCEPTANCE");
        ArgumentCaptor<PlatformModelRequest> captor = ArgumentCaptor.forClass(PlatformModelRequest.class);
        verify(modelProviderPort).complete(captor.capture());
        assertThat(captor.getValue().providerId()).isEqualTo("prov");
        assertThat(captor.getValue().modelId()).isEqualTo("gpt-5");
        assertThat(captor.getValue().conversationKey()).isEqualTo("requirement:r1");
        assertThat(captor.getValue().prompt()).contains("REQ-PAY-1").contains("写出验收清单");
        assertThat(captor.getValue().prompt()).contains("须确认或编辑后再进入下一环节");
        assertThat(captor.getValue().prompt()).doesNotContain("平台要求写明动机");
        assertThat(captor.getValue().prompt()).doesNotContain("公司要求带工单号");
        assertThat(captor.getValue().prompt()).doesNotContain("web 不直接访问支付库");
    }

    @Test
    void designPromptAsksForCompleteSectionsAndConventions() {
        when(modelProviderPort.complete(any())).thenReturn("完整设计文档");
        var draft = service.generate(
                user(),
                new GenerateDraftRequest("DESIGN_REWRITE", "p1", "r1", null, null, "请写设计", null, null));
        assertThat(draft.text()).isEqualTo("完整设计文档");
        ArgumentCaptor<PlatformModelRequest> captor = ArgumentCaptor.forClass(PlatformModelRequest.class);
        verify(modelProviderPort).complete(captor.capture());
        String prompt = captor.getValue().prompt();
        assertThat(prompt)
                .contains("背景与目标")
                .contains("功能说明与页面结构")
                .contains("交互说明")
                .contains("技术方案")
                .contains("数据与校验")
                .contains("规范与约束")
                .contains("验收标准")
                .contains("适用规约")
                .contains("引用这些文档的层次和标题")
                .contains("文档引用")
                .contains("须包含规定章节")
                .contains("须确认或编辑后再进入下一环节")
                .doesNotContain("平台要求写明动机")
                .doesNotContain("公司要求带工单号")
                .doesNotContain("必须写入「规范与约束」")
                .doesNotContain("web 不直接访问支付库");
    }

    @Test
    void requirementPromptKeepsConventionsAsContextAndDoesNotAskToInlineThem() {
        when(modelProviderPort.complete(any())).thenReturn("""
                我们需要回答中文简体，不要 markdown 代码围栏包裹全文。必须将适用规约写入「规范与约束」。

                ## 背景

                增加五子棋对战。

                ## 目标

                两名玩家可以轮流落子。
                """);
        var draft = service.generate(
                user(),
                new GenerateDraftRequest("REQUIREMENT_ANALYSIS", "p1", "r1", null, null, "请写需求说明", null, null));
        assertThat(draft.text())
                .contains("## 背景")
                .contains("增加五子棋对战")
                .doesNotContain("我们需要回答中文简体")
                .doesNotContain("不要 markdown 代码围栏")
                .doesNotContain("必须将适用规约写入");
        ArgumentCaptor<PlatformModelRequest> captor = ArgumentCaptor.forClass(PlatformModelRequest.class);
        verify(modelProviderPort).complete(captor.capture());
        String prompt = captor.getValue().prompt();
        assertThat(prompt)
                .contains("背景")
                .contains("目标")
                .contains("范围")
                .contains("待确认问题")
                .contains("应写清背景、目标、范围")
                .contains("须确认或编辑后再进入下一环节")
                .contains("不要写入草稿正文")
                .doesNotContain("平台要求写明动机")
                .doesNotContain("公司要求带工单号")
                .doesNotContain("必须写入「规范与约束」")
                .doesNotContain("包含背景、目标、范围、关键约束")
                .doesNotContain("web 不直接访问支付库");
    }

    @Test
    void codingReviewPromptIncludesEngineeringConventionsOnly() {
        when(modelProviderPort.complete(any())).thenReturn("建议结论：可通过");
        var draft = service.generate(
                user(),
                new GenerateDraftRequest("CODE_REVIEW", "p1", "r1", null, null, "请写评审", null, null));
        assertThat(draft.text()).contains("可通过");
        ArgumentCaptor<PlatformModelRequest> captor = ArgumentCaptor.forClass(PlatformModelRequest.class);
        verify(modelProviderPort).complete(captor.capture());
        assertThat(captor.getValue().prompt())
                .contains("平台要求写明动机")
                .contains("公司要求带工单号")
                .doesNotContain("应写清背景、目标、范围")
                .doesNotContain("须包含规定章节")
                .doesNotContain("web 不直接访问支付库");
    }

    @Test
    void generateFailsWhenModelIsNotConfigured() {
        Project project = new Project();
        project.setId("p1");
        project.setName("示例项目");
        when(projectMapper.selectById("p1")).thenReturn(project);
        assertThatThrownBy(() -> service.generate(
                        user(),
                        new GenerateDraftRequest("TASK_BRIEF", "p1", "r1", null, null, null, null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("未配置模型");
    }

    private static AuthUser user() {
        return new AuthUser("u1", "demo", "演示", "tenant", List.of("MEMBER"), List.of("projects"));
    }
}
