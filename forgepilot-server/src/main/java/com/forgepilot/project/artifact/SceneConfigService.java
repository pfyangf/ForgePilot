package com.forgepilot.project.artifact;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.domain.ProjectRepository;
import com.forgepilot.project.domain.ProjectScene;
import com.forgepilot.project.persistence.ProjectRepositoryMapper;
import com.forgepilot.project.persistence.ProjectSceneMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.project.web.UpdateSceneRequest;
import com.forgepilot.system.auth.AuthUser;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SceneConfigService {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ProjectSceneMapper sceneMapper;
    private final ProjectRepositoryMapper repositoryMapper;
    private final ProjectAccess projectAccess;

    public SceneConfigService(
            ProjectSceneMapper sceneMapper,
            ProjectRepositoryMapper repositoryMapper,
            ProjectAccess projectAccess) {
        this.sceneMapper = sceneMapper;
        this.repositoryMapper = repositoryMapper;
        this.projectAccess = projectAccess;
    }

    public List<SceneView> list(AuthUser user, String projectId) {
        Project project = projectAccess.requireProjectMember(user, projectId);
        return ensureDefaults(project);
    }

    public SceneView get(AuthUser user, String projectId, String sceneKey) {
        return list(user, projectId).stream()
                .filter(item -> item.sceneKey().equals(SceneCatalog.normalizeScene(sceneKey)))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到该场景配置"));
    }

    public SceneView requireEnabled(Project project, String sceneKey) {
        ProjectScene scene = find(project.getId(), SceneCatalog.normalizeScene(sceneKey));
        if (scene == null) {
            ensureDefaults(project);
            scene = find(project.getId(), SceneCatalog.normalizeScene(sceneKey));
        }
        if (scene == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到该场景配置");
        }
        if (!Boolean.TRUE.equals(scene.getEnabled())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "该场景已停用，请先在项目管理中启用");
        }
        return toView(scene, repositories(project.getId()));
    }

    @Transactional
    public SceneView update(AuthUser user, String projectId, String sceneKey, UpdateSceneRequest request) {
        Project project = projectAccess.requireProjectAdmin(user, projectId);
        ensureDefaults(project);
        String key = SceneCatalog.normalizeScene(sceneKey);
        ProjectScene scene = find(projectId, key);
        if (scene == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到该场景配置");
        }
        if (request.name() != null && !request.name().isBlank()) {
            scene.setName(request.name().trim());
        }
        if (request.enabled() != null) {
            scene.setEnabled(request.enabled());
        }
        if (request.branchNameRule() != null && !request.branchNameRule().isBlank()) {
            scene.setBranchNameRule(request.branchNameRule().trim());
        }
        if (request.releaseTargetBranch() != null) {
            scene.setReleaseTargetBranch(blankToNull(request.releaseTargetBranch()));
        }
        scene.setDefaultRepositoryId(normalizeRepo(projectId, request.defaultRepositoryId(), scene.getDefaultRepositoryId()));
        if (requestContains(request, "tool")) {
            scene.setDefaultAgentProfileId(blankToNull(request.defaultAgentProfileId()));
            scene.setDefaultModelProviderId(blankToNull(request.defaultModelProviderId()));
            scene.setDefaultModelId(blankToNull(request.defaultModelId()));
        } else {
            if (request.defaultAgentProfileId() != null) {
                scene.setDefaultAgentProfileId(blankToNull(request.defaultAgentProfileId()));
            }
            if (request.defaultModelProviderId() != null) {
                scene.setDefaultModelProviderId(blankToNull(request.defaultModelProviderId()));
            }
            if (request.defaultModelId() != null) {
                scene.setDefaultModelId(blankToNull(request.defaultModelId()));
            }
        }
        if (request.artifactKeys() != null) {
            scene.setArtifactKeys(writeKeys(sanitizeKeys(key, request.artifactKeys())));
        }
        scene.setUpdatedAt(Instant.now());
        sceneMapper.updateById(scene);
        return toView(scene, repositories(project.getId()));
    }

    @Transactional
    public List<SceneView> ensureDefaults(Project project) {
        List<ProjectRepository> repos = repositories(project.getId());
        List<SceneView> views = new ArrayList<>();
        views.add(ensureOne(project, SceneCatalog.FEATURE, repos));
        views.add(ensureOne(project, SceneCatalog.BUGFIX, repos));
        return views;
    }

    public SceneView toView(ProjectScene scene, List<ProjectRepository> repos) {
        ProjectRepository repo = repos.stream()
                .filter(item -> item.getId().equals(scene.getDefaultRepositoryId()))
                .findFirst()
                .orElse(null);
        String target = scene.getReleaseTargetBranch();
        if (target == null || target.isBlank()) {
            target = repo == null || repo.getDefaultBranch() == null || repo.getDefaultBranch().isBlank()
                    ? "main"
                    : repo.getDefaultBranch();
        }
        return new SceneView(
                scene.getId(),
                scene.getProjectId(),
                scene.getSceneKey(),
                scene.getName(),
                Boolean.TRUE.equals(scene.getEnabled()),
                scene.getDefaultRepositoryId(),
                repo == null ? null : repo.getDisplayName(),
                repo == null ? null : repo.getLocalDirectoryName(),
                scene.getBranchNameRule() == null ? SceneCatalog.DEFAULT_BRANCH_RULE : scene.getBranchNameRule(),
                BranchNameRules.preview(scene.getBranchNameRule(), "REQ-DEMO-1"),
                target,
                scene.getDefaultAgentProfileId(),
                scene.getDefaultModelProviderId(),
                scene.getDefaultModelId(),
                readKeys(scene.getArtifactKeys(), scene.getSceneKey()),
                scene.getSortNo() == null ? 0 : scene.getSortNo());
    }

    public record SceneView(
            String id,
            String projectId,
            String sceneKey,
            String name,
            boolean enabled,
            String defaultRepositoryId,
            String defaultRepositoryName,
            String defaultRepositoryDirectory,
            String branchNameRule,
            String branchNamePreview,
            String releaseTargetBranch,
            String defaultAgentProfileId,
            String defaultModelProviderId,
            String defaultModelId,
            List<String> artifactKeys,
            int sortNo) {}

    private SceneView ensureOne(Project project, String sceneKey, List<ProjectRepository> repos) {
        ProjectScene existing = find(project.getId(), sceneKey);
        if (existing != null) {
            return toView(existing, repos);
        }
        ProjectRepository first = repos.isEmpty() ? null : repos.get(0);
        Instant now = Instant.now();
        ProjectScene scene = new ProjectScene();
        scene.setId(UUID.randomUUID().toString());
        scene.setProjectId(project.getId());
        scene.setSceneKey(sceneKey);
        scene.setName(SceneCatalog.defaultName(sceneKey));
        scene.setEnabled(true);
        scene.setDefaultRepositoryId(first == null ? null : first.getId());
        scene.setBranchNameRule(SceneCatalog.DEFAULT_BRANCH_RULE);
        scene.setReleaseTargetBranch(
                first == null || first.getDefaultBranch() == null || first.getDefaultBranch().isBlank()
                        ? "main"
                        : first.getDefaultBranch());
        scene.setDefaultAgentProfileId(project.getDefaultAgentProfileId());
        scene.setDefaultModelProviderId(project.getDefaultModelProviderId());
        scene.setDefaultModelId(project.getDefaultModelId());
        scene.setArtifactKeys(writeKeys(SceneCatalog.defaultKeys(sceneKey)));
        scene.setSortNo(SceneCatalog.BUGFIX.equals(sceneKey) ? 1 : 0);
        scene.setCreatedAt(now);
        scene.setUpdatedAt(now);
        sceneMapper.insert(scene);
        return toView(scene, repos);
    }

    private ProjectScene find(String projectId, String sceneKey) {
        return sceneMapper.selectOne(new LambdaQueryWrapper<ProjectScene>()
                .eq(ProjectScene::getProjectId, projectId)
                .eq(ProjectScene::getSceneKey, sceneKey));
    }

    private List<ProjectRepository> repositories(String projectId) {
        return repositoryMapper.selectList(new LambdaQueryWrapper<ProjectRepository>()
                .eq(ProjectRepository::getProjectId, projectId)
                .orderByAsc(ProjectRepository::getLocalDirectoryName));
    }

    private String normalizeRepo(String projectId, String requested, String fallback) {
        if (requested == null) {
            return fallback;
        }
        if (requested.isBlank()) {
            return null;
        }
        ProjectRepository repo = repositoryMapper.selectById(requested);
        if (repo == null || !projectId.equals(repo.getProjectId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "默认仓库不属于该项目");
        }
        return repo.getId();
    }

    private static boolean requestContains(UpdateSceneRequest request, String ignored) {
        return request.defaultAgentProfileId() != null
                || request.defaultModelProviderId() != null
                || request.defaultModelId() != null;
    }

    public static List<String> sanitizeKeys(String sceneKey, List<String> keys) {
        LinkedHashSet<String> allowed = new LinkedHashSet<>(SceneCatalog.defaultKeys(sceneKey));
        allowed.addAll(SceneCatalog.FEATURE_OPTIONAL_KEYS);
        allowed.add(SceneCatalog.DESIGN);
        List<String> defaults = SceneCatalog.defaultKeys(sceneKey);
        List<String> next = new ArrayList<>();
        if (keys != null) {
            for (String key : keys) {
                if (key != null && allowed.contains(key) && !next.contains(key)) {
                    next.add(key);
                }
            }
        }
        for (String key : defaults) {
            if (!next.contains(key) && !SceneCatalog.isOptionalKey(sceneKey, key)) {
                int insertAt = 0;
                int defaultIndex = defaults.indexOf(key);
                for (int i = 0; i < defaultIndex; i++) {
                    int pos = next.indexOf(defaults.get(i));
                    if (pos >= 0) {
                        insertAt = pos + 1;
                    }
                }
                next.add(Math.min(insertAt, next.size()), key);
            }
        }
        return List.copyOf(next);
    }

    public static List<String> readKeys(String json, String sceneKey) {
        if (json == null || json.isBlank()) {
            return SceneCatalog.defaultKeys(sceneKey);
        }
        try {
            List<String> keys = JSON.readValue(json, new TypeReference<>() {});
            return sanitizeKeys(sceneKey, keys);
        } catch (Exception ex) {
            return SceneCatalog.defaultKeys(sceneKey);
        }
    }

    public static String writeKeys(List<String> keys) {
        try {
            return JSON.writeValueAsString(keys);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
