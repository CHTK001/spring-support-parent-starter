package com.chua.starter.common.support.api.response;

import com.chua.common.support.exception.AuthenticationException;
import com.chua.common.support.exception.RemoteExecutionException;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.exception.BusinessException;
import com.chua.starter.common.support.model.ModelView;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.dao.DataAccessException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLSyntaxErrorException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;

/**
 * 浏览器异常视图处理器。
 *
 * <p>只匹配 HTML Accept。API 请求继续由 {@link ApiExceptionAdvice} 返回原有
 * {@code ReturnResult}，浏览器请求则把同一错误码、消息与请求上下文放进 ModelView，交给
 * 宿主的 {@code error} 视图渲染。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@ControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class HtmlExceptionAdvice implements EnvironmentAware {

    private final ApiExceptionAdvice apiExceptionAdvice;
    private final DataAccessExceptionAdvice dataAccessExceptionAdvice;
    private String viewName = "error";

    /**
     * 创建浏览器异常视图处理器。
     *
     * @param apiExceptionAdvice 既有 API 异常映射器
     */
    public HtmlExceptionAdvice(ApiExceptionAdvice apiExceptionAdvice) {
        this(apiExceptionAdvice, null);
    }

    /**
     * 创建带可选数据库异常映射的浏览器处理器。
     *
     * @param apiExceptionAdvice 既有 API 异常映射器
     * @param dataAccessExceptionAdvice 数据访问异常映射器，可为空
     */
    public HtmlExceptionAdvice(ApiExceptionAdvice apiExceptionAdvice,
                               DataAccessExceptionAdvice dataAccessExceptionAdvice) {
        this.apiExceptionAdvice = apiExceptionAdvice;
        this.dataAccessExceptionAdvice = dataAccessExceptionAdvice;
    }

    @Override
    public void setEnvironment(Environment environment) {
        viewName = environment.getProperty("plugin.api.exception.html-view", "error");
    }

    /**
     * HTML 异常响应。produces 让 JSON 客户端继续落到现有 API 异常处理器。
     *
     * @param e       异常
     * @param request 当前请求
     * @return 浏览器错误视图
    */
    @ExceptionHandler(value = Exception.class,
            produces = {MediaType.TEXT_HTML_VALUE, MediaType.APPLICATION_XHTML_XML_VALUE})
    public ModelView<?> handleHtmlException(Exception e, HttpServletRequest request) {
        ReturnResult<?> result = e instanceof DataAccessException dataAccessException
                && dataAccessExceptionAdvice != null
                ? dataAccessExceptionAdvice.resolveForView(dataAccessException)
                : apiExceptionAdvice.resolveForView(e);
        HttpStatus status = resolveStatus(e);
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("errorCode", result == null ? "S9999C0000" : result.getCode());
        model.put("message", result == null || result.getMsg() == null ? "请求处理失败" : result.getMsg());
        model.put("data", result == null ? null : result.getData());
        model.put("status", status.value());
        model.put("method", request.getMethod());
        model.put("path", request.getRequestURI());
        model.put("traceId", traceId(request));
        model.put("timestamp", Instant.now().toString());
        return ModelView.view(viewName, model).withStatus(status);
    }

    private HttpStatus resolveStatus(Exception e) {
        if (e instanceof ResponseStatusException responseStatusException) {
            HttpStatus resolved = HttpStatus.resolve(responseStatusException.getStatusCode().value());
            return resolved == null ? HttpStatus.INTERNAL_SERVER_ERROR : resolved;
        }
        if (e instanceof AuthenticationException) {
            return HttpStatus.UNAUTHORIZED;
        }
        if (e instanceof HttpRequestMethodNotSupportedException) {
            return HttpStatus.METHOD_NOT_ALLOWED;
        }
        if (e instanceof HttpMediaTypeNotSupportedException) {
            return HttpStatus.UNSUPPORTED_MEDIA_TYPE;
        }
        if (e instanceof BindException || e instanceof MethodArgumentNotValidException
                || e instanceof jakarta.validation.ConstraintViolationException
                || e instanceof MissingServletRequestParameterException
                || e instanceof MethodArgumentTypeMismatchException || e instanceof TypeMismatchException
                || e instanceof HttpMessageNotReadableException || e instanceof com.fasterxml.jackson.core.JsonProcessingException
                || e instanceof SQLIntegrityConstraintViolationException) {
            return HttpStatus.BAD_REQUEST;
        }
        if (e instanceof NoHandlerFoundException || e instanceof NoResourceFoundException) {
            return HttpStatus.NOT_FOUND;
        }
        if (e instanceof MaxUploadSizeExceededException) {
            return HttpStatus.PAYLOAD_TOO_LARGE;
        }
        if (e instanceof BusinessException || e instanceof IllegalArgumentException
                || e instanceof MethodArgumentTypeMismatchException || e instanceof NumberFormatException) {
            return HttpStatus.BAD_REQUEST;
        }
        if (e instanceof IllegalStateException) {
            return HttpStatus.CONFLICT;
        }
        if (e instanceof UnsupportedOperationException) {
            return HttpStatus.NOT_IMPLEMENTED;
        }
        if (e instanceof CancellationException) {
            return HttpStatus.GONE;
        }
        if (e instanceof RejectedExecutionException || e instanceof UnknownHostException
                || e instanceof ConnectException || e instanceof SocketTimeoutException
                || e instanceof TimeoutException) {
            return HttpStatus.SERVICE_UNAVAILABLE;
        }
        if (e instanceof RemoteExecutionException) {
            return HttpStatus.BAD_REQUEST;
        }
        if (e instanceof DataAccessException || e instanceof SQLException) {
            return HttpStatus.INTERNAL_SERVER_ERROR;
        }
        Throwable cause = e.getCause();
        if (cause instanceof Exception nested && cause != e) {
            return resolveStatus(nested);
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    private String traceId(HttpServletRequest request) {
        String traceId = request.getHeader("X-Trace-Id");
        if (traceId == null || traceId.isBlank()) {
            Object value = request.getAttribute("X-Trace-Id");
            traceId = value == null ? "no-trace" : String.valueOf(value);
        }
        return traceId;
    }
}
