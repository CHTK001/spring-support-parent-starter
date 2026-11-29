package com.chua.starter.common.support.ai;

/**
 * 业务模块消费的同步文本对话契约，不暴露 AI 模块的模型、路由或持久层实现。
 *
 * <p>调用方通过可选 Bean 取用；缺少实现时应明确报告能力不可用。
 * 默认模型的解析、可用性判断与实际调用由实现方使用同一条模型解析链完成。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface TextChatService {

    /**
     * 检查模型配置，不发送推理请求。
     *
     * @param model 模型名称，空时使用当前生效的默认模型
     * @return 与实际调用采用相同模型解析方式的可用状态
     */
    Status probe(String model);

    /**
     * 同步生成文本，保留实现方的鉴权、路由、限流与用量记录。
     *
     * @param request 文本生成参数
     * @return 文本生成结果
     */
    Result generate(Request request);

    /**
     * 文本生成请求。
     *
     * @param prompt 用户提示词
     * @param model 模型名称，空时使用当前生效的默认模型
     * @param systemPrompt 系统提示词
     * @param callType 调用来源，供用量与审计记录使用
     */
    record Request(String prompt, String model, String systemPrompt, String callType) { }

    /**
     * 配置探测结果。
     *
     * @param available 是否可调用
     * @param model 已解析的模型
     * @param reason 不可用原因
     */
    record Status(boolean available, String model, String reason) { }

    /**
     * 生成结果。
     *
     * @param success 是否成功
     * @param text 生成文本
     * @param model 实际使用的模型
     * @param errorMessage 失败原因
     */
    record Result(boolean success, String text, String model, String errorMessage) { }
}
