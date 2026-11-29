package com.chua.starter.ai.support.manage.common;

import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.manage.controller.AccountChannelCatalogController;
import com.chua.starter.account.manage.controller.AccountChannelConnectionController;
import com.chua.starter.account.manage.controller.AccountChannelManagementController;
import com.chua.starter.account.manage.controller.AccountChannelModelController;
import com.chua.starter.account.manage.controller.AccountChannelModelDirectoryController;
import com.chua.starter.account.manage.controller.AccountChannelModelImportController;
import com.chua.starter.account.manage.controller.AccountChannelSyncController;
import com.chua.starter.account.manage.support.AccountApiExceptionAdvice;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 渠道入口迁入账号模块后，保留 AI 宿主既有的异常响应语义。
 *
 * <p>管理入口的显式校验继续使用原业务信封，底层账号异常仍进入原管理兜底；
 * 同步 AI 消费产生的业务异常、结构化明细及上游限流继续复用原处理器。此适配只覆盖迁移的
 * 渠道控制器，账号模块独立使用时不需要 AI 实现。</p>
 *
 * @author CH
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {
        AccountChannelManagementController.class,
        AccountChannelConnectionController.class,
        AccountChannelModelController.class,
        AccountChannelCatalogController.class,
        AccountChannelModelDirectoryController.class,
        AccountChannelModelImportController.class,
        AccountChannelSyncController.class
})
@RequiredArgsConstructor
public class ChannelManagementExceptionAdvice {

    /** 必填请求参数错误的解释器。 */
    private final AccountApiExceptionAdvice accountAdvice;
    /** AI 业务异常及结构化明细的既有解释器。 */
    private final AiApiExceptionAdvice aiAdvice;
    /** 原管理入口对限流与未知异常的既有解释器。 */
    private final GlobalApiExceptionHandler fallback;

    /**
     * 保留 AI 业务异常的 HTTP 状态、错误码和明细。
     *
     * @param ex 同步消费产生的业务异常
     * @return 原 AI 错误响应
     */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<?> handleAiException(ApiException ex) {
        return aiAdvice.handleApiException(ex);
    }

    /**
     * 保留迁移前管理入口显式校验的业务信封。
     *
     * @param ex 管理输入或可见性校验异常
     * @return 原管理业务错误响应
     */
    @ExceptionHandler(ChannelManagementException.class)
    public ResponseEntity<?> handleManagementException(ChannelManagementException ex) {
        return aiAdvice.handleApiException(new ApiException(
                ApiErrorCode.valueOf(ex.getErrorCode().name()), ex.getMessage()));
    }

    /**
     * 底层账号异常沿用迁移前管理入口的兜底映射。
     *
     * @param ex 账号业务异常
     * @return 原管理入口的错误响应
     */
    @ExceptionHandler(com.chua.starter.account.common.ApiException.class)
    public ResponseEntity<?> handleAccountException(com.chua.starter.account.common.ApiException ex) {
        return fallback.handleException(ex);
    }

    /**
     * 缺少必填参数仍返回参数名与 HTTP 400。
     *
     * @param ex 缺参异常
     * @return 原参数错误响应
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<?> handleMissingParam(MissingServletRequestParameterException ex) {
        return accountAdvice.handleMissingParam(ex);
    }

    /**
     * 保留原管理入口的限流识别与内部错误映射。
     *
     * @param ex 未被业务分支处理的异常
     * @return 原管理入口的错误响应
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleException(Exception ex) {
        return fallback.handleException(ex);
    }
}
