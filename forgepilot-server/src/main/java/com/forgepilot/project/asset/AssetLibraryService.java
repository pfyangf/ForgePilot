package com.forgepilot.project.asset;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forgepilot.project.asset.PrototypeHtml.ApplyResult;
import com.forgepilot.project.domain.AssetLibraryItem;
import com.forgepilot.project.domain.Project;
import com.forgepilot.project.persistence.AssetLibraryItemMapper;
import com.forgepilot.project.service.ProjectAccess;
import com.forgepilot.system.auth.AuthUser;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AssetLibraryService {

    public static final int MAX_UPLOAD_BYTES = 2 * 1024 * 1024;
    private static final int PREVIEW_LIMIT = 200 * 1024;
    private static final Set<String> IMAGE_TYPES = Set.of(
            "image/png", "image/jpeg", "image/jpg", "image/gif", "image/webp", "image/svg+xml");

    private final AssetLibraryItemMapper assetMapper;
    private final ProjectAccess projectAccess;

    public AssetLibraryService(AssetLibraryItemMapper assetMapper, ProjectAccess projectAccess) {
        this.assetMapper = assetMapper;
        this.projectAccess = projectAccess;
    }

    public List<AssetItemView> list(AuthUser user, String projectId) {
        return listItems(user, projectId).stream().map(this::toView).toList();
    }

    public List<AssetLibraryItem> listItems(AuthUser user, String projectId) {
        Project project = projectAccess.requireProjectMember(user, projectId);
        List<AssetLibraryItem> rows = assetMapper.selectList(new LambdaQueryWrapper<AssetLibraryItem>()
                .eq(AssetLibraryItem::getEnabled, true)
                .and(wrapper -> wrapper
                        .isNull(AssetLibraryItem::getProjectId)
                        .or()
                        .eq(AssetLibraryItem::getProjectId, project.getId()))
                .orderByAsc(AssetLibraryItem::getSortNo)
                .orderByAsc(AssetLibraryItem::getName));
        List<AssetLibraryItem> scoped = new ArrayList<>();
        for (AssetLibraryItem item : rows) {
            if (item.getProjectId() != null) {
                scoped.add(item);
            } else if (item.getTenantId() == null || item.getTenantId().isBlank() || item.getTenantId().equals(user.tenantId())) {
                scoped.add(item);
            }
        }
        scoped.sort(Comparator.comparing((AssetLibraryItem item) -> item.getSortNo() == null ? 0 : item.getSortNo())
                .thenComparing(item -> item.getName() == null ? "" : item.getName()));
        return scoped;
    }

    public AssetLibraryItem requireInScope(AuthUser user, String projectId, String assetId) {
        AssetLibraryItem item = assetMapper.selectById(assetId);
        if (item == null || Boolean.FALSE.equals(item.getEnabled())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "素材不存在或已停用");
        }
        Project project = projectAccess.requireProjectMember(user, projectId);
        boolean platform = item.getProjectId() == null
                && (item.getTenantId() == null || item.getTenantId().isBlank() || item.getTenantId().equals(user.tenantId()));
        boolean projectScoped = project.getId().equals(item.getProjectId());
        if (!platform && !projectScoped) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "素材不在当前项目范围内");
        }
        return item;
    }

    public AssetItemView uploadImage(AuthUser user, String projectId, String name, MultipartFile file) {
        Project project = projectAccess.requireProjectMember(user, projectId);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择要上传的图片");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "图片不能超过 2MB");
        }
        String mime = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if ("image/jpg".equals(mime)) {
            mime = "image/jpeg";
        }
        if (!IMAGE_TYPES.contains(mime)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "只支持上传 PNG、JPEG、GIF、WebP 或 SVG 图片");
        }
        String display = (name == null || name.isBlank()) ? originalName(file.getOriginalFilename()) : name.trim();
        try {
            AssetLibraryItem item = new AssetLibraryItem();
            item.setId(UUID.randomUUID().toString());
            item.setTenantId(user.tenantId());
            item.setProjectId(project.getId());
            item.setKind(mime.contains("svg") ? "ILLUSTRATION" : "IMAGE");
            item.setName(display);
            item.setDescription("项目上传的图片素材");
            item.setMimeType(mime);
            byte[] bytes = file.getBytes();
            item.setBinaryContent(bytes);
            if (mime.contains("svg")) {
                item.setContent(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
            } else if (bytes.length <= PREVIEW_LIMIT) {
                item.setContent(PrototypeHtml.dataUri(itemWithBytes(mime, bytes)));
            }
            item.setSortNo(1000);
            item.setEnabled(true);
            item.setCreatedBy(user.userId());
            item.setCreatedAt(Instant.now());
            item.setUpdatedAt(Instant.now());
            assetMapper.insert(item);
            return toView(item);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "上传失败：" + ex.getMessage());
        }
    }

    public ApplyResult apply(String html, AssetLibraryItem item) {
        return PrototypeHtml.applyAsset(html, item);
    }

    public String digest(List<AssetLibraryItem> items) {
        return PrototypeHtml.libraryDigest(items);
    }

    public AssetItemView toView(AssetLibraryItem item) {
        String preview = previewOf(item);
        return new AssetItemView(
                item.getId(),
                item.getKind(),
                item.getName(),
                item.getDescription(),
                item.getMimeType(),
                "COLOR".equalsIgnoreCase(item.getKind()) || "COMPONENT".equalsIgnoreCase(item.getKind())
                        ? item.getContent()
                        : null,
                preview,
                item.getProjectId() == null,
                item.getSortNo());
    }

    private String previewOf(AssetLibraryItem item) {
        if ("COLOR".equalsIgnoreCase(item.getKind())) {
            return item.getContent();
        }
        if (item.getContent() != null && item.getContent().stripLeading().startsWith("<svg")) {
            return item.getContent();
        }
        String dataUri = PrototypeHtml.dataUri(item);
        if (dataUri != null && dataUri.length() <= PREVIEW_LIMIT * 2) {
            return dataUri;
        }
        return null;
    }

    private static AssetLibraryItem itemWithBytes(String mime, byte[] bytes) {
        AssetLibraryItem item = new AssetLibraryItem();
        item.setMimeType(mime);
        item.setBinaryContent(bytes);
        return item;
    }

    private static String originalName(String filename) {
        if (filename == null || filename.isBlank()) {
            return "未命名图片";
        }
        String name = filename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    public record AssetItemView(
            String id,
            String kind,
            String name,
            String description,
            String mimeType,
            String content,
            String preview,
            boolean platform,
            Integer sortNo) {}
}
