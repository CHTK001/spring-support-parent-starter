package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.support.ChannelModelDirectoryRequest;

import java.util.Map;

/** 宿主专属模型目录的只读扩展，不得在目录读取中写入渠道资产。 */
public interface AccountChannelModelDirectoryContributor {

    /**
     * 判断该扩展是否提供请求平台的目录。
     * @param request 目录读取参数
     * @return 是否支持
     */
    boolean supports(ChannelModelDirectoryRequest request);

    /**
     * 读取已支持的平台目录，失败继续向调用方传播。
     * @param request 目录读取参数
     * @return models 及目录提示
     */
    Map<String, Object> fetch(ChannelModelDirectoryRequest request);

    /**
     * 读取允许在渠道行创建前预览的宿主虚拟目录。
     * @param providerId 请求的渠道标识
     * @return 虚拟目录；不适用时返回 null，继续执行渠道校验
     */
    default Map<String, Object> fetchVirtual(String providerId) {
        return null;
    }
}
