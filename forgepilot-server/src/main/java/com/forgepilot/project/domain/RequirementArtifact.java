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
@TableName("requirement_artifact")
public class RequirementArtifact {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String requirementId;
    private String artifactKey;
    private Integer versionNo;
    private String title;
    private String body;
    private String contentType;
    @TableField("current_flag")
    private Boolean currentFlag;
    private String source;
    private String notice;
    private Instant confirmedAt;
    private String confirmedBy;
    private String createdBy;
    private Instant createdAt;
}
