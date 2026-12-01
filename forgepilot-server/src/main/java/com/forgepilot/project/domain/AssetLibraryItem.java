package com.forgepilot.project.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("asset_library_item")
public class AssetLibraryItem {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String tenantId;
    private String projectId;
    private String kind;
    private String name;
    private String description;
    private String mimeType;
    private String content;
    @TableField("binary_content")
    private byte[] binaryContent;
    private Integer sortNo;
    private Boolean enabled;
    private String createdBy;
    private Instant createdAt;
    private Instant updatedAt;
}
