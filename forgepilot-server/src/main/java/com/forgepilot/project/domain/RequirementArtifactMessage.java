package com.forgepilot.project.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("requirement_artifact_message")
public class RequirementArtifactMessage {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String requirementId;
    private String artifactKey;
    private Integer versionNo;
    private String role;
    private String body;
    private String createdBy;
    private Instant createdAt;
}
