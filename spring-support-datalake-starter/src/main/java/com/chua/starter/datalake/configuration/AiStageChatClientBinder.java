package com.chua.starter.datalake.configuration;

import com.chua.common.support.ai.chat.ChatClient;
import com.chua.datalake.support.stage.ai.AiStageClients;
import com.chua.starter.common.support.ai.ChatClientCatalog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 把宿主装配的 {@link ChatClient} 交给 utils 层的 AI 处理段。
 *
 * <p>处理段是 utils 的 SPI 实现，不能注入 Spring Bean，因此由本类在容器初始化时
 * 调用 {@link AiStageClients#bind(ChatClient)}，关闭时 {@link AiStageClients#unbind()}。</p>
 *
 * <p><b>客户端来源（按序）</b>：</p>
 * <ol>
 *   <li>{@code ChatClient} Bean——宿主显式注册的客户端（自定义场景）；</li>
 *   <li>{@link ChatClientCatalog#getDefault()}——AI 模块（`ChatClientRegistry`）维护的默认客户端，
 *       与 {@code ReleaseAiConfiguration} 取默认客户端的口径一致。</li>
 * </ol>
 *
 * <p>为什么不是「按 SPI 名取」：`ChatClient` 的 SPI 实现（workbuddy / magpie / free-channel / openai …）
 * 构造器都需要 {@code ChatClientSetting}（渠道凭据、地址），{@code getExtension(name)} 取不到，
 * 只有注册中心里已装配好的实例才真正可调用。</p>
 *
 * <p>两种来源都缺失时不启动失败：{@code *-ai} 段在 {@code GET /v2/datalake/stages} 里显示
 * {@code available=false}，被管线引用时按 fail-closed 丢弃并留痕，其它段不受影响。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class AiStageChatClientBinder implements InitializingBean, DisposableBean {

    /**
     * 宿主（可选）显式注册的对话客户端。
     */
    private final ObjectProvider<ChatClient> chatClients;

    /**
     * 宿主（可选）装配的客户端目录，缺省取它的默认客户端。
     */
    private final ObjectProvider<ChatClientCatalog> catalogs;

    /**
     * 构造绑定器。
     *
     * @param chatClients 对话客户端提供者，允许缺失
     * @param catalogs    客户端目录提供者，允许缺失
     */
    public AiStageChatClientBinder(ObjectProvider<ChatClient> chatClients,
                                   ObjectProvider<ChatClientCatalog> catalogs) {
        this.chatClients = chatClients;
        this.catalogs = catalogs;
    }

    @Override
    public void afterPropertiesSet() {
        ChatClient client = chatClients == null ? null : chatClients.getIfAvailable();
        String source = "ChatClient Bean";
        if (client == null) {
            ChatClientCatalog catalog = catalogs == null ? null : catalogs.getIfAvailable();
            if (catalog != null) {
                client = catalog.getDefault();
                source = "ChatClientCatalog#getDefault";
            }
        }
        AiStageClients.bind(client);
        if (client == null) {
            log.info("[datalake-manage] 未装配 ChatClient Bean 与 ChatClientCatalog，AI 处理段不可用（*-ai 段 fail-closed）");
        } else {
            log.info("[datalake-manage] 已绑定 ChatClient，AI 处理段可用：来源={} 实现={}",
                    source, client.getClass().getName());
        }
    }

    @Override
    public void destroy() {
        AiStageClients.unbind();
    }
}
