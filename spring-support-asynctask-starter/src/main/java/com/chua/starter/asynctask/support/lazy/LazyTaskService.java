package com.chua.starter.asynctask.support.lazy;

import com.chua.common.support.task.lazy.LazyAggregationConfig;
import com.chua.common.support.task.lazy.LazyRecord;
import com.chua.common.support.task.lazy.LazyTask;
import com.chua.common.support.task.lazy.LazyTaskBuilder;
import com.chua.common.support.task.lazy.TaskPortal;

import java.lang.reflect.Array;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lazy 聚合任务内存注册表与业务服务。
 *
 * <p>每个任务对应一个 {@link LazyTask} 实例，创建时始终挂批次监听器以保留最近输出批次供任务中心查看；
 * 任务窗口、去重、排序、关闭等规则全部委托 utils 的 {@code TaskPortal} / {@code LazyTask}，
 * 本服务只负责注册表、批次保留上限、请求校验与视图组装。</p>
 *
 * <p>内存容量有界：同时最多保留 {@value #MAX_TASKS} 个任务，每个任务只保留最近
 * {@value #MAX_RETAINED_BATCHES} 个输出批次；关闭或移除任务会释放其窗口资源。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class LazyTaskService implements AutoCloseable {

    /**
     * 同时保留的最大任务数
     */
    public static final int MAX_TASKS = 64;

    /**
     * 每个任务保留的最大批次数
     */
    public static final int MAX_RETAINED_BATCHES = 20;

    /**
     * 任务注册表：taskId → 托管任务
     */
    private final Map<String, ManagedTask> tasks = new ConcurrentHashMap<>();

    /**
     * 列出当前内存中的全部 Lazy 任务（创建时间倒序）。
     *
     * @return 任务视图列表
     */
    public List<LazyTaskView> list() {
        return tasks.values().stream()
                .map(this::view)
                .sorted(Comparator.comparingLong(LazyTaskView::createdAt)
                        .reversed()
                        .thenComparing(LazyTaskView::taskId))
                .toList();
    }

    /**
     * 创建并启动一个 Lazy 聚合任务。
     *
     * @param request 创建请求
     * @return 任务视图
     */
    public synchronized LazyTaskView create(LazyTaskCreateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求不能为空");
        }
        if (tasks.size() >= MAX_TASKS) {
            throw new IllegalStateException("Lazy 任务数已达上限(" + MAX_TASKS + ")，请先移除不再使用的任务");
        }
        String desiredId = trimToNull(request.taskId());
        if (desiredId != null && tasks.containsKey(desiredId)) {
            throw new IllegalArgumentException("Lazy 任务已存在: " + desiredId);
        }
        String plugin = trimToNull(request.plugin());
        String converter = trimToNull(request.converter());
        long windowMillis = request.windowMillis() == null
                ? LazyTask.DEFAULT_WINDOW_MILLIS : request.windowMillis();
        int maxRecords = request.maxRecords() == null
                ? LazyTask.DEFAULT_MAX_RECORDS : request.maxRecords();
        boolean autoFlush = request.autoFlush() == null || request.autoFlush();

        ManagedTask holder = new ManagedTask(plugin == null ? "auto" : plugin,
                converter == null ? "auto" : converter, autoFlush);
        LazyTaskBuilder builder = TaskPortal.lazy(plugin);
        if (converter != null) {
            builder.converter(converter);
        }
        builder.windowMillis(windowMillis)
                .maxRecords(maxRecords)
                .autoFlush(autoFlush)
                .onBatch((taskId, batch) -> capture(holder, batch));
        if (desiredId != null) {
            builder.taskId(desiredId);
        }
        LazyTask task = builder.open();
        if (tasks.containsKey(task.taskId())) {
            task.close();
            throw new IllegalStateException("Lazy 任务 ID 冲突: " + task.taskId());
        }
        holder.task = task;
        tasks.put(task.taskId(), holder);
        return view(holder);
    }

    /**
     * 查询单个任务视图。
     *
     * @param taskId 任务标识
     * @return 任务视图
     */
    public LazyTaskView detail(String taskId) {
        return view(require(taskId));
    }

    /**
     * 向任务投递一条或多条原始数据。
     *
     * @param taskId  任务标识
     * @param request 投递请求
     * @return 更新后的任务视图
     */
    public LazyTaskView add(String taskId, LazyTaskAddRequest request) {
        if (request == null || request.data() == null) {
            throw new IllegalArgumentException("data 不能为空");
        }
        ManagedTask holder = require(taskId);
        LazyTask task = holder.task;
        for (Object item : flatten(request.data())) {
            if (item != null) {
                task.add(item);
            }
        }
        return view(holder);
    }

    /**
     * 惰性查看当前窗口记录（不清空窗口）。
     *
     * @param taskId 任务标识
     * @return 当前窗口记录与统计
     */
    public LazyTaskRecordsView peek(String taskId) {
        ManagedTask holder = require(taskId);
        LazyTask task = holder.task;
        // close() 已把未刷窗口作为最终批次输出；closed LazyTask 不接受 peek() 调用。
        // 任务中心仍应能查看关闭任务的统计与已保留 batches，因此关闭后当前窗口视为空。
        List<LazyRecord> records = task.isClosed() ? List.of() : task.peek();
        return new LazyTaskRecordsView(task.taskId(), records, task.stats());
    }

    /**
     * 结束当前窗口并输出有序唯一记录（同时计入任务批次）。
     *
     * @param taskId 任务标识
     * @return 输出记录与统计
     */
    public LazyTaskRecordsView flush(String taskId) {
        ManagedTask holder = require(taskId);
        LazyTask task = holder.task;
        List<LazyRecord> records = task.flush();
        return new LazyTaskRecordsView(task.taskId(), records, task.stats());
    }

    /**
     * 查询任务保留的输出批次（最近批次优先）。
     *
     * @param taskId 任务标识
     * @return 批次列表
     */
    public List<LazyTaskBatchView> batches(String taskId) {
        ManagedTask holder = require(taskId);
        synchronized (holder.batches) {
            return List.copyOf(holder.batches);
        }
    }

    /**
     * 关闭任务（幂等）；关闭后任务仍保留在注册表中供查看，写入与 flush 会被拒绝。
     *
     * @param taskId 任务标识
     * @return 关闭后的任务视图
     */
    public LazyTaskView close(String taskId) {
        ManagedTask holder = require(taskId);
        holder.task.close();
        return view(holder);
    }

    /**
     * 移除任务：若任务尚未关闭则先关闭并释放窗口资源，然后从注册表删除。
     *
     * @param taskId 任务标识
     * @return true 表示已移除
     */
    public synchronized boolean delete(String taskId) {
        String id = trimToNull(taskId);
        if (id == null) {
            throw new IllegalArgumentException("taskId 不能为空");
        }
        ManagedTask removed = tasks.remove(id);
        if (removed == null) {
            throw new IllegalArgumentException("Lazy 任务不存在: " + taskId);
        }
        removed.task.close();
        return true;
    }

    /**
     * 一次性聚合：不创建常驻任务，直接对输入做去重排序并返回结果。
     *
     * @param request 聚合请求
     * @return 有序唯一记录
     */
    public List<LazyRecord> aggregate(LazyTaskAggregateRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("请求不能为空");
        }
        long windowMillis = request.windowMillis() == null
                ? LazyTask.DEFAULT_WINDOW_MILLIS : request.windowMillis();
        int maxRecords = request.maxRecords() == null
                ? LazyTask.DEFAULT_MAX_RECORDS : request.maxRecords();
        LazyAggregationConfig config = new LazyAggregationConfig(
                request.plugin(), request.converter(), windowMillis, maxRecords,
                null, null, null);
        return config.aggregate(request.data());
    }

    /**
     * 关闭全部任务并清空注册表（容器关闭 / 测试清理）。
     */
    @Override
    public void close() {
        for (ManagedTask holder : tasks.values()) {
            try {
                holder.task.close();
            } catch (RuntimeException ignored) {
                // 关闭清理阶段不因单个任务异常阻断其余任务
            }
        }
        tasks.clear();
    }

    /**
     * 取任务或抛业务异常。
     *
     * @param taskId 任务标识
     * @return 托管任务
     */
    private ManagedTask require(String taskId) {
        String id = trimToNull(taskId);
        if (id == null) {
            throw new IllegalArgumentException("taskId 不能为空");
        }
        ManagedTask holder = tasks.get(id);
        if (holder == null) {
            throw new IllegalArgumentException("Lazy 任务不存在: " + taskId);
        }
        return holder;
    }

    /**
     * 组装任务视图。
     *
     * @param holder 托管任务
     * @return 视图
     */
    private LazyTaskView view(ManagedTask holder) {
        LazyTask task = holder.task;
        int batchCount;
        long batchTotal;
        synchronized (holder.batches) {
            batchCount = holder.batches.size();
            batchTotal = holder.batchTotal;
        }
        return new LazyTaskView(task.taskId(), holder.plugin, holder.converter,
                task.windowMillis(), task.maxRecords(), holder.autoFlush, task.isClosed(),
                holder.createdAt, task.stats(), batchCount, batchTotal);
    }

    /**
     * 捕获输出批次（窗口到期 / 手动 flush / 溢出轮转 / close 收尾）。
     *
     * @param holder 托管任务
     * @param batch  输出批次
     */
    private void capture(ManagedTask holder, List<LazyRecord> batch) {
        if (batch == null || batch.isEmpty()) {
            return;
        }
        synchronized (holder.batches) {
            holder.batchTotal++;
            holder.batchSeq++;
            holder.batches.addFirst(new LazyTaskBatchView(
                    holder.batchSeq, System.currentTimeMillis(), List.copyOf(batch)));
            while (holder.batches.size() > MAX_RETAINED_BATCHES) {
                holder.batches.removeLast();
            }
        }
    }

    /**
     * 展开输入：集合 / Iterable / 数组逐元素展开，其它作为单条输入。
     *
     * @param data 原始输入
     * @return 条目列表
     */
    private static List<Object> flatten(Object data) {
        if (data instanceof Collection<?> collection) {
            return new ArrayList<>(collection);
        }
        if (data instanceof Iterable<?> iterable) {
            List<Object> items = new ArrayList<>();
            for (Object item : iterable) {
                items.add(item);
            }
            return items;
        }
        if (data != null && data.getClass().isArray()) {
            int length = Array.getLength(data);
            List<Object> items = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                items.add(Array.get(data, i));
            }
            return items;
        }
        return List.of(data);
    }

    /**
     * 去空白并归一空串。
     *
     * @param value 原值
     * @return 归一结果或 null
     */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 托管任务：LazyTask 实例 + 请求元数据 + 保留批次。
     */
    private static final class ManagedTask {

        /**
         * Lazy 任务实例（open 后回填）
         */
        private volatile LazyTask task;

        /**
         * 展示用事件插件名
         */
        private final String plugin;

        /**
         * 展示用数据转换器名
         */
        private final String converter;

        /**
         * 是否启用定时窗口自动刷新
         */
        private final boolean autoFlush;

        /**
         * 创建时间
         */
        private final long createdAt = System.currentTimeMillis();

        /**
         * 保留的批次（最近批次在队首）
         */
        private final Deque<LazyTaskBatchView> batches = new ArrayDeque<>();

        /**
         * 最近批次序号
         */
        private long batchSeq;

        /**
         * 累计批次总数
         */
        private long batchTotal;

        /**
         * 构造托管任务。
         *
         * @param plugin    展示用插件名
         * @param converter 展示用转换器名
         * @param autoFlush 是否自动刷新
         */
        private ManagedTask(String plugin, String converter, boolean autoFlush) {
            this.plugin = plugin;
            this.converter = converter;
            this.autoFlush = autoFlush;
        }
    }
}
