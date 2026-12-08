package com.forgepilot.project.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import java.time.Instant;
import lombok.Setter;

@Getter
@Setter
@TableName("requirement")
public class Requirement {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String projectId;
    private String code;
    private String title;
    private String description;
    private String background;
    private String scope;
    private String acceptance;
    private String status;
    private Boolean statusLocked;
    private String priority;
    private String ownerId;
    private String sceneKey;
    /** JSON array of artifact keys snapped at create; null = use project scene. */
    private String artifactKeys;
    private String createdBy;
    private String closedFromStatus;
    private String closedReason;
    private String closedBy;
    private Instant closedAt;
}
