package com.chua.starter.server.support.service.impl;

import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.chua.starter.server.support.entity.MonitorServer;
import com.chua.starter.server.support.mapper.MonitorServerMapper;
import com.chua.starter.server.support.pojo.ServerOptionVO;
import com.chua.starter.server.support.service.MonitorServerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 被监控服务器主机服务实现，提供服务器基础 CRUD 与下拉选项能力。
 *
 * @since 2026-07-28
 * @author CH
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonitorServerServiceImpl extends ServiceImpl<MonitorServerMapper, MonitorServer>
        implements MonitorServerService {

    /**
     * 获取服务器下拉选项（标识 与名称），用于布局复制等场景的目标服务器选择。
     *
     * @return 服务器选项列表
     */
    @Override
    public List<ServerOptionVO> listOptions() {
        return list().stream()
                .map(server -> new ServerOptionVO(server.getServerId(), server.getServerName()))
                .collect(Collectors.toList());
    }
}
