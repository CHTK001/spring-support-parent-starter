package com.chua.starter.common.support.processor;

import com.chua.starter.common.support.model.ModelView;
import org.springframework.core.MethodParameter;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.util.PatternMatchUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 模型 view
 *
 * <p>处理 {@link ModelView} 返回值：按客户端偏好（显式 mediaType &gt; 请求 Accept）在
 * 「浏览器视图」与「API 消息转换」两条通道间切换。</p>
 * <ul>
 *   <li><b>浏览器视图</b>：Accept 为 HTML 族（或显式 {@code text/html}）时，把返回值的视图名
 *       （含 {@code redirect:} / {@code forward:} 前缀）与视图模型属性（{@code model}）写到
 *       {@link ModelAndViewContainer}，由视图解析器渲染模板；</li>
 *   <li><b>API</b>：其余情况经消息转换器写 {@code data}（JSON/XML…），并携带状态码。</li>
 * </ul>
 *
 * @author CH
 * @since 4.0.0
 */
public class ResponseModelViewMethodProcessor extends RequestResponseBodyMethodProcessor {

    /**
     * Redirectpatterns
     */
    private String redirectPatterns;

    /**
     * 创建 响应模型view方法处理器 实例
     *
     * @param converters 转换器
     */
    public ResponseModelViewMethodProcessor(List<HttpMessageConverter<?>> converters) {
        super(converters);
    }

    /**
     * 设置重定向匹配模式（逗号/斜杠分隔，simpleMatch 语义）。
     *
     * @param redirectPatterns 重定向模式
     */
    public void setRedirectPatterns(String redirectPatterns) {
        this.redirectPatterns = redirectPatterns;
    }

    @Override
    public boolean supportsParameter(MethodParameter returnType) {
        Class<?> paramType = returnType.getParameterType();
        return ModelView.class.isAssignableFrom(paramType);
    }

    @Override
    public boolean supportsReturnType(MethodParameter returnType) {
        Class<?> paramType = returnType.getParameterType();
        return ModelView.class.isAssignableFrom(paramType);
    }

    @Override
    public void handleReturnValue(Object returnValue, MethodParameter returnType, ModelAndViewContainer mavContainer
            , NativeWebRequest webRequest) throws IOException, HttpMediaTypeNotAcceptableException, HttpMessageNotWritableException {
        if (returnValue == null) {
            mavContainer.setRequestHandled(true);
            return;
        }
        ModelView<?> modelView = (ModelView<?>) returnValue;
        Object data = modelView.data();
        HttpStatusCode status = modelView.status();

        if (isViewRequested(modelView, webRequest)) {
            handleViewReturn(modelView, data, status, mavContainer);
            return;
        }

        mavContainer.setRequestHandled(true);
        ServletServerHttpRequest inputMessage = createInputMessage(webRequest);
        ServletServerHttpResponse outputMessage = createOutputMessage(webRequest);
        if (status != null) {
            outputMessage.setStatusCode(status);
        }
        if (data == null) {
            // 空体：仅状态码（如 204 语义），不触发消息转换器
            return;
        }
        applyDownloadHeaders(modelView, outputMessage);
        writeWithMessageConverters(data, returnType, inputMessage, outputMessage);
    }

    /**
     * 写文件下载响应头，不读取或复制 Resource 内容。
     */
    private void applyDownloadHeaders(ModelView<?> modelView, ServletServerHttpResponse outputMessage) {
        String filename = modelView.downloadFilename();
        if (!StringUtils.hasText(filename)) {
            return;
        }
        String safeFilename = sanitizeFilename(filename);
        outputMessage.getHeaders().set(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(safeFilename, StandardCharsets.UTF_8).build().toString());
    }

    private String sanitizeFilename(String filename) {
        StringBuilder builder = new StringBuilder(filename.length());
        for (int i = 0; i < filename.length(); i++) {
            char current = filename.charAt(i);
            builder.append(current <= 0x1F || current == 0x7F || current == '/' || current == '\\'
                    ? '_' : current);
        }
        return builder.length() == 0 ? "download" : builder.toString();
    }

    /**
     * 浏览器视图通道：写视图名（含 redirect:/forward: 前缀）与模型属性，携带状态码。
     */
    private void handleViewReturn(ModelView<?> modelView, Object data, HttpStatusCode status, ModelAndViewContainer mavContainer) {
        String viewName = resolveViewName(modelView, data);
        if (status != null) {
            mavContainer.setStatus(status);
        }
        if (viewName == null) {
            // 无视图目标但请求了 HTML：回退为无视图（避免 500），由容器渲染默认视图
            mavContainer.setRequestHandled(false);
            return;
        }
        mavContainer.setViewName(viewName);
        boolean redirect = isRedirectViewName(viewName);
        boolean forward = viewName.startsWith("forward:");
        if (redirect) {
            RedirectAttributesModelMap redirectModel = new RedirectAttributesModelMap();
            redirectModel.addAllAttributes(modelView.redirectAttributes());
            modelView.flashAttributes().forEach(redirectModel::addFlashAttribute);
            mavContainer.setRedirectModel(redirectModel);
            mavContainer.setRedirectModelScenario(true);
        } else if (forward || !redirect) {
            // 模型属性仅在非重定向（或重定向用于 flash 属性）场景写入；forward 场景同样携带
            mavContainer.getModel().addAllAttributes(modelView.model());
        }
    }

    /**
     * 解析视图名：显式 {@code viewName} 优先，否则 data 为 {@link CharSequence} 时按视图名处理（旧行为）。
     */
    private String resolveViewName(ModelView<?> modelView, Object data) {
        String viewName = modelView.viewName();
        if (StringUtils.hasText(viewName)) {
            return viewName;
        }
        if (data instanceof CharSequence charSequence) {
            return charSequence.toString();
        }
        return null;
    }

    /**
     * 判断客户端是否请求浏览器视图（HTML）。
     * <p>显式 mediaType 优先；未显式时按 Accept 头解析——仅当 Accept 明确包含
     * HTML 族（text/html / application/xhtml+xml 且 q 大于 0）才走视图通道，
     * 通配类型与 application/json 等一律走 API。</p>
     */
    private boolean isViewRequested(ModelView<?> modelView, NativeWebRequest webRequest) {
        MediaType mediaType = modelView.mediaType();
        if (mediaType != null) {
            return isHtmlFamily(mediaType);
        }
        String accept = webRequest.getHeader("accept");
        if (!StringUtils.hasText(accept)) {
            return false;
        }
        try {
            for (MediaType media : MediaType.parseMediaTypes(accept)) {
                if (media.getQualityValue() > 0 && isHtmlFamily(media)) {
                    return true;
                }
            }
        } catch (Exception ignored) {
            // 非法 Accept 头按非 HTML 处理
        }
        return false;
    }

    /**
     * 是否为 HTML 族媒体类型（text/html / application/xhtml+xml）。
     */
    private boolean isHtmlFamily(MediaType mediaType) {
        return MediaType.TEXT_HTML.isCompatibleWith(mediaType)
                || MediaType.APPLICATION_XHTML_XML.isCompatibleWith(mediaType);
    }

    /**
     * Whether the given view name is a redirect view reference.
     *
     * @param viewName the view name to check, never {@code null}
     * @return "true" if the given view name is recognized as a redirect view
     * reference; "false" otherwise.
     */
    protected boolean isRedirectViewName(String viewName) {
        return (StringUtils.hasText(this.redirectPatterns)
                && PatternMatchUtils.simpleMatch(this.redirectPatterns.split(","), viewName))
                || viewName.startsWith("redirect:");
    }
}
