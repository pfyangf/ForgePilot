package com.forgepilot.project.lifecycle;

import com.forgepilot.system.auth.AuthUser;
import java.util.List;

/**
 * 关闭需求时复用平台已有的任务/会话取消能力。没有额外的进程强杀或远端 PR 关闭。
 */
public interface RequirementTaskCancellation {

    List<TaskCancelAttempt> cancelNonTerminal(AuthUser user, String requirementId, String reason);

    record TaskCancelAttempt(
            String taskId, String taskCode, String fromStatus, boolean cancelled, String message) {}
}
