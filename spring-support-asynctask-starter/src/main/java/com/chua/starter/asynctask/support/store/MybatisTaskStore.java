package com.chua.starter.asynctask.support.store;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chua.asynctask.runtime.TaskState;
import com.chua.asynctask.store.TaskSnapshot;
import com.chua.asynctask.store.TaskStore;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * MyBatis 台账实现（{@code sys_async_task}）。
 *
 * <p>写路径是「按主键 upsert」：先查再插/更新，避免依赖方言特有的
 * {@code INSERT ... ON DUPLICATE KEY}，保持三库可用。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
public class MybatisTaskStore implements TaskStore {

    /**
     * 结果字段长度上限（与表定义一致）
     */
    private static final int RESULT_MAX = 4000;

    /**
     * Mapper
     */
    private final AsyncTaskMapper mapper;

    /**
     * 构造。
     *
     * @param mapper Mapper
     */
    public MybatisTaskStore(AsyncTaskMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void save(TaskSnapshot snapshot) {
        if (snapshot == null || snapshot.taskId() == null) {
            return;
        }
        SysAsyncTaskEntity entity = toEntity(snapshot);
        if (mapper.selectById(entity.getTaskId()) == null) {
            mapper.insert(entity);
        } else {
            mapper.updateById(entity);
        }
    }

    @Override
    public void update(TaskSnapshot snapshot) {
        save(snapshot);
    }

    @Override
    public TaskSnapshot find(String taskId) {
        if (taskId == null) {
            return null;
        }
        SysAsyncTaskEntity entity = mapper.selectById(taskId);
        return entity == null ? null : toSnapshot(entity);
    }

    @Override
    public List<TaskSnapshot> listByTrace(String taskTraceId, int limit) {
        if (taskTraceId == null) {
            return List.of();
        }
        LambdaQueryWrapper<SysAsyncTaskEntity> wrapper = Wrappers.<SysAsyncTaskEntity>lambdaQuery()
                .eq(SysAsyncTaskEntity::getTaskTraceId, taskTraceId)
                .orderByDesc(SysAsyncTaskEntity::getCreatedAt);
        return select(wrapper, limit);
    }

    @Override
    public List<TaskSnapshot> recent(TaskState state, int limit) {
        LambdaQueryWrapper<SysAsyncTaskEntity> wrapper = Wrappers.<SysAsyncTaskEntity>lambdaQuery()
                .eq(state != null, SysAsyncTaskEntity::getState, state == null ? null : state.name())
                .orderByDesc(SysAsyncTaskEntity::getCreatedAt);
        return select(wrapper, limit);
    }

    @Override
    public List<TaskSnapshot> findByState(TaskState state, int limit) {
        return recent(state, limit);
    }

    /**
     * 分页查询并转换。
     *
     * @param wrapper 条件
     * @param limit   条数
     * @return 快照列表
     */
    private List<TaskSnapshot> select(LambdaQueryWrapper<SysAsyncTaskEntity> wrapper, int limit) {
        Page<SysAsyncTaskEntity> page = mapper.selectPage(new Page<>(1, Math.max(limit, 1)), wrapper);
        return page.getRecords().stream().map(MybatisTaskStore::toSnapshot).collect(Collectors.toList());
    }

    /**
     * 实体转换。
     *
     * @param snapshot 快照
     * @return 实体
     */
    private static SysAsyncTaskEntity toEntity(TaskSnapshot snapshot) {
        SysAsyncTaskEntity entity = new SysAsyncTaskEntity();
        entity.setTaskId(snapshot.taskId());
        entity.setTaskTraceId(snapshot.taskTraceId());
        entity.setParentTaskId(snapshot.parentTaskId());
        entity.setHandler(snapshot.handler());
        entity.setParam(truncate(snapshot.param(), 512));
        entity.setState(snapshot.state() == null ? null : snapshot.state().name());
        entity.setAttempt(snapshot.attempt());
        entity.setReplay(snapshot.replay());
        entity.setDepth(snapshot.depth());
        entity.setPlanAt(snapshot.planAt());
        entity.setCreatedAt(snapshot.createdAt());
        entity.setStartAt(snapshot.startAt());
        entity.setFinishAt(snapshot.finishAt());
        entity.setCostMs(snapshot.costMs());
        entity.setError(truncate(snapshot.error(), 1000));
        entity.setResult(truncate(snapshot.result(), RESULT_MAX));
        entity.setNodeId(snapshot.nodeId());
        entity.setOwnerUserId(snapshot.ownerUserId());
        entity.setTags(snapshot.tags() == null || snapshot.tags().isEmpty()
                ? null : String.join(",", snapshot.tags()));
        return entity;
    }

    /**
     * 实体转换。
     *
     * @param entity 实体
     * @return 快照
     */
    private static TaskSnapshot toSnapshot(SysAsyncTaskEntity entity) {
        Set<String> tags = new LinkedHashSet<>();
        if (entity.getTags() != null && !entity.getTags().isBlank()) {
            for (String tag : entity.getTags().split(",")) {
                if (!tag.isBlank()) {
                    tags.add(tag.trim());
                }
            }
        }
        return new TaskSnapshot(
                entity.getTaskId(),
                entity.getTaskTraceId(),
                entity.getParentTaskId(),
                entity.getHandler(),
                entity.getParam(),
                entity.getState() == null ? null : TaskState.valueOf(entity.getState()),
                entity.getAttempt() == null ? 0 : entity.getAttempt(),
                entity.getReplay() == null ? 1 : entity.getReplay(),
                entity.getDepth() == null ? 1 : entity.getDepth(),
                entity.getPlanAt() == null ? 0L : entity.getPlanAt(),
                entity.getCreatedAt() == null ? 0L : entity.getCreatedAt(),
                entity.getStartAt() == null ? 0L : entity.getStartAt(),
                entity.getFinishAt() == null ? 0L : entity.getFinishAt(),
                entity.getCostMs() == null ? 0L : entity.getCostMs(),
                entity.getError(),
                entity.getResult(),
                entity.getNodeId(),
                entity.getOwnerUserId(),
                tags);
    }

    /**
     * 按列宽截断。
     *
     * @param value 原值
     * @param max   上限
     * @return 截断后的值
     */
    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
