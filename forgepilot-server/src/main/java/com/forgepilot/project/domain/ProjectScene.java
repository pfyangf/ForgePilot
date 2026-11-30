package com.forgepilot.project.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("project_scene")
public class ProjectScene {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String projectId;
    private String sceneKey;
    private String name;
    private Boolean enabled;
    private String defaultRepositoryId;
    private String branchNameRule;
    private String releaseTargetBranch;
    private String defaultAgentProfileId;
    private String defaultModelProviderId;
    private String defaultModelId;
    private String artifactKeys;
    private Integer sortNo;
    private Instant createdAt;
    private Instant updatedAt;
}
