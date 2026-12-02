package com.forgepilot.execution.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.forgepilot.execution.domain.CodingTask;
import com.forgepilot.execution.persistence.CodingTaskMapper;
import com.forgepilot.execution.web.TaskActionRequest;
import com.forgepilot.project.lifecycle.RequirementTaskCancellation;
import com.forgepilot.system.auth.AuthUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RequirementTaskCancellationAdapter implements RequirementTaskCancellation {

    private static final Set<String> TERMINAL = Set.of("COMPLETED", "FAILED", "CANCELLED");

    private final CodingTaskMapper codingTaskMapper;
    private final TaskService taskService;
    private final TaskSessionService taskSessionService;

    public RequirementTaskCancellationAdapter(
            CodingTaskMapper codingTaskMapper,
            @Lazy TaskService taskService,
            @Lazy TaskSessionService taskSessionService) {
        this.codingTaskMapper = codingTaskMapper;
        this.taskService = taskService;
        this.taskSessionService = taskSessionService;
    }

    @Override
    public List<TaskCancelAttempt> cancelNonTerminal(AuthUser user, String requirementId, String reason) {
        if (requirementId == null || requirementId.isBlank()) {
            return List.of();
        }
        List<CodingTask> tasks = codingTaskMapper.selectList(new LambdaQueryWrapper<CodingTask>()
                .eq(CodingTask::getRequirementId, requirementId)
                .orderByAsc(CodingTask::getCode));
        List<TaskCancelAttempt> results = new ArrayList<>();
        TaskActionRequest request = new TaskActionRequest(reason);
        for (CodingTask task : tasks) {
            if (task == null || TERMINAL.contains(task.getStatus())) {
                continue;
            }
            String from = task.getStatus();
            try {
                try {
                    taskSessionService.cancelSession(user, task.getId(), request);
                } catch (RuntimeException ignored) {
                    // 没有活动 Session 时走任务取消即可
                }
                CodingTask latest = codingTaskMapper.selectById(task.getId());
                if (latest != null && !TERMINAL.contains(latest.getStatus())) {
                    taskService.cancel(user, task.getId(), request);
                    latest = codingTaskMapper.selectById(task.getId());
                }
                boolean cancelled = latest != null && "CANCELLED".equals(latest.getStatus());
                results.add(new TaskCancelAttempt(
                        task.getId(),
                        task.getCode(),
                        from,
                        cancelled,
                        cancelled ? null : "未能通过现有取消接口结束该任务"));
            } catch (ResponseStatusException ex) {
                results.add(new TaskCancelAttempt(
                        task.getId(),
                        task.getCode(),
                        from,
                        false,
                        ex.getReason() == null ? ex.getMessage() : ex.getReason()));
            } catch (RuntimeException ex) {
                results.add(new TaskCancelAttempt(
                        task.getId(), task.getCode(), from, false, ex.getMessage()));
            }
        }
        return List.copyOf(results);
    }
}
