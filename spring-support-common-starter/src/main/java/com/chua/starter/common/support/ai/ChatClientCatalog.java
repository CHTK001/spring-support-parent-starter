package com.chua.starter.common.support.ai;

import com.chua.common.support.ai.chat.ChatClient;

import java.util.List;
import java.util.Set;

/**
 * 已装配对话客户端的只读目录，由客户端所属模块实现并维护。
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface ChatClientCatalog {

    /**
     * 获取默认客户端。
     *
     * @return 默认客户端，未装配时为空
     */
    ChatClient getDefault();

    /**
     * 获取已装配的全部客户端。
     *
     * @return 客户端列表
     */
    List<ChatClient> getAll();

    /**
     * 获取已登记的供应商标识。
     *
     * @return 供应商标识集合
     */
    Set<String> getProviders();

    /**
     * 获取已登记的模型名称。
     *
     * @return 模型名称集合
     */
    Set<String> getModels();
}
