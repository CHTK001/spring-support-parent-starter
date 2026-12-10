package com.chua.starter.asynctask.support.store;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 异步任务台账 Mapper。
 *
 * @since 4.0.0.51
 * @author CH
 */
@Mapper
public interface AsyncTaskMapper extends BaseMapper<SysAsyncTaskEntity> {
}
