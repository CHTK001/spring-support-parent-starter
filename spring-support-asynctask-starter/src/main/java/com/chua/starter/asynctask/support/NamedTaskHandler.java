package com.chua.starter.asynctask.support;

import com.chua.asynctask.runtime.TaskContext;
import com.chua.asynctask.spi.TaskHandler;
import com.chua.asynctask.spi.TaskResult;

/**
 * 重命名处理器（注解 {@code value} 覆盖 {@code handler.name()}）。
 *
 * @since 4.0.0.51
 * @author CH
 */
record NamedTaskHandler(String name, TaskHandler delegate) implements TaskHandler {

    @Override
    public TaskResult execute(TaskContext context) throws Exception {
        return delegate.execute(context);
    }
}
