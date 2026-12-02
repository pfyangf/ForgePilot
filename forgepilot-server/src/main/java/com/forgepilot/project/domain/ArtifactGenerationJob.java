package com.forgepilot.project.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@TableName("artifact_generation_job")
public class ArtifactGenerationJob {

    public static final String GENERATE_NEXT = "GENERATE_NEXT";
    public static final String START_CODING = "START_CODING";
    public static final String REGENERATE = "REGENERATE";
    public static final String PENDING = "PENDING";
    public static final String RUNNING = "RUNNING";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;
    private String requirementId;
    private String fromArtifactKey;
    private String toArtifactKey;
    private String jobType;
    private String status;
    private String sourceBody;
    private String title;
    private String comment;
    private String taskTitles;
    private String errorMessage;
    private String requestedBy;
    private Instant createdAt;
    private Instant startedAt;
    private Instant heartbeatAt;
    private Instant finishedAt;

    public boolean active() {
        return PENDING.equals(status) || RUNNING.equals(status);
    }

    public boolean failed() {
        return FAILED.equals(status);
    }
}
