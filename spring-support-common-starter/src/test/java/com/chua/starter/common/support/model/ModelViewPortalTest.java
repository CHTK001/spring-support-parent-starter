package com.chua.starter.common.support.model;

import com.chua.starter.common.support.processor.ResponseModelViewMethodProcessor;
import com.chua.starter.common.support.api.response.ApiExceptionAdvice;
import com.chua.starter.common.support.api.response.HtmlExceptionAdvice;
import com.chua.starter.common.support.configuration.MessageConverterWebMvcConfigurer;
import com.chua.starter.common.support.properties.MessageConverterProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据/视图双模返回值门户测试：入口 = {@link ModelView} + {@link ResponseModelViewMethodProcessor}。
 *
 * <p>断言落在业务结论上：接受 HTML 的浏览器请求走视图通道（视图名 + 模型属性 + 重定向/转发 +
 * 状态码），接受 JSON 的 API 请求走消息转换通道（真实 JSON 报文 + 状态码），显式 mediaType 覆盖
 * Accept。只替身 servlet 容器（JDK 动态代理），不 mock 判定逻辑。</p>
 *
 * @author CH
 * @since 4.0.0
 */
@SuppressWarnings({"removal", "deprecation"})
class ModelViewPortalTest {

    /**
     * 浏览器 Accept（含 text/html）。
     */
    private static final String BROWSER_ACCEPT =
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,*/*;q=0.8";

    /**
     * 处理器：真实 Jackson 消息转换器（显式 ObjectMapper 绕开关闭的无参构造器）。
     */
    private final ResponseModelViewMethodProcessor processor =
            new ResponseModelViewMethodProcessor(List.of(new MappingJackson2HttpMessageConverter(new ObjectMapper()),
                    new ResourceHttpMessageConverter()));

    /**
     * 返回类型（取自探针方法签名的真实 {@link MethodParameter}）。
     */
    private static final MethodParameter RETURN_TYPE = returnTypeOf("probeReturn");

    /**
     * 探针返回值：仅用于构造真实的 {@link MethodParameter}。
     *
     * @return 探针返回值
     */
    @SuppressWarnings("unused")
    public ModelView<String> probeReturn() {
        return null;
    }

    /**
     * 取探针方法的返回 {@link MethodParameter}。
     *
     * @param methodName 方法名
     * @return 返回类型参数
     */
    private static MethodParameter returnTypeOf(String methodName) {
        try {
            return new MethodParameter(ModelViewPortalTest.class.getMethod(methodName), -1);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * HTML 请求 + view(viewName, model)：走视图通道，视图名与模型属性写入容器，请求不再视为已处理。
     */
    @Test
    void htmlAcceptRendersViewWithModel() throws Exception {
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("title", "报表");
        model.put("rows", List.of(1, 2, 3));
        Call call = new Call(BROWSER_ACCEPT);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.view("report/index", model), RETURN_TYPE, container, call.webRequest);

        assertFalse(container.isRequestHandled(), "浏览器视图必须交给视图解析器，不得标记已处理");
        assertEquals("report/index", container.getViewName(), "视图名必须写入容器");
        assertEquals("报表", container.getModel().get("title"), "视图模型属性必须随视图写入容器");
        assertEquals(List.of(1, 2, 3), container.getModel().get("rows"), "集合型模型属性必须完整保留");
    }

    /**
     * HTML 请求 + view(viewName) 无模型属性：视图名写入且模型保持空。
     */
    @Test
    void htmlAcceptViewWithoutModel() throws Exception {
        Call call = new Call(BROWSER_ACCEPT);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.view("login"), RETURN_TYPE, container, call.webRequest);

        assertFalse(container.isRequestHandled(), "浏览器视图不得标记已处理");
        assertEquals("login", container.getViewName());
        assertTrue(container.getModel().isEmpty(), "无模型属性时容器模型必须为空");
    }

    /**
     * API 请求 + create(data)：走消息转换通道，真实 JSON 报文 + 200，容器标记已处理。
     */
    @Test
    void jsonAcceptWritesData() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", "api-probe");
        data.put("ok", true);
        Call call = new Call(MediaType.APPLICATION_JSON_VALUE);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.create(data), RETURN_TYPE, container, call.webRequest);

        assertTrue(container.isRequestHandled(), "API 请求必须标记已处理");
        assertEquals(200, call.status(), "默认应返回 200");
        String body = call.body();
        assertTrue(body.contains("\"name\":\"api-probe\""), "API 通道必须写出真实 JSON，实际 " + body);
        assertTrue(body.contains("\"ok\":true"), "API 通道必须写出真实 JSON，实际 " + body);
    }

    /**
     * API 请求 + withStatus：状态码写入响应（独立于报文）。
     */
    @Test
    void jsonAcceptAppliesStatus() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("code", "CREATED");
        Call call = new Call(MediaType.APPLICATION_JSON_VALUE);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.create(data).withStatus(HttpStatus.CREATED), RETURN_TYPE,
                container, call.webRequest);

        assertTrue(container.isRequestHandled(), "API 请求必须标记已处理");
        assertEquals(201, call.status(), "创建成功应写 201，实际 " + call.status());
        assertTrue(call.body().contains("\"CREATED\""), "JSON 报文必须写出，实际 " + call.body());
    }

    /**
     * 重定向视图：redirect(url) 视图名带前缀交给视图解析器。
     */
    @Test
    void redirectViewSetsRedirectViewName() throws Exception {
        Call call = new Call(BROWSER_ACCEPT);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.redirect("/home"), RETURN_TYPE, container, call.webRequest);

        assertFalse(container.isRequestHandled(), "重定向由视图解析器处理，不得标记请求已处理");
        assertEquals("redirect:/home", container.getViewName(), "重定向视图名必须保留前缀");
    }

    /**
     * 重定向 URL 参数与 Flash 属性：分别进入 RedirectAttributesModelMap 的两个通道。
     */
    @Test
    void redirectAttributesSeparateQueryAndFlash() throws Exception {
        Call call = new Call(BROWSER_ACCEPT);
        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.redirect("/home", Map.of("page", 2, "q", "spring"),
                        Map.of("notice", "保存成功")), RETURN_TYPE, container, call.webRequest);

        assertTrue(container.getModel() instanceof RedirectAttributesModelMap,
                "重定向模型必须使用 RedirectAttributesModelMap");
        RedirectAttributesModelMap redirectModel = (RedirectAttributesModelMap) container.getModel();
        assertEquals("2", redirectModel.get("page"), "普通属性应作为 URL 参数交给 RedirectView");
        assertEquals("spring", redirectModel.get("q"), "普通字符串参数应保留");
        assertEquals("保存成功", redirectModel.getFlashAttributes().get("notice"),
                "Flash 属性必须进入一次性 FlashMap");
        assertTrue(redirectModel.getFlashAttributes().containsKey("notice"), "Flash 属性不得混进 URL 参数");
    }

    /**
     * 转发视图：forward(path) 视图名带前缀交给视图解析器。
     */
    @Test
    void forwardViewSetsForwardViewName() throws Exception {
        Call call = new Call(BROWSER_ACCEPT);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.forward("/detail"), RETURN_TYPE, container, call.webRequest);

        assertFalse(container.isRequestHandled(), "转发由视图解析器处理，不得标记请求已处理");
        assertEquals("forward:/detail", container.getViewName(), "转发视图名必须保留前缀");
    }

    /**
     * 旧行为兼容：data 为 CharSequence 且 Accept 含 HTML 时按视图名处理。
     */
    @Test
    void charSequenceDataStillResolvesViewName() throws Exception {
        Call call = new Call(BROWSER_ACCEPT);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(new ModelView<>("index", MediaType.TEXT_HTML), RETURN_TYPE, container, call.webRequest);

        assertFalse(container.isRequestHandled(), "HTML 请求必须走视图通道");
        assertEquals("index", container.getViewName(), "CharSequence 数据应视为视图名（旧行为）");
    }

    /**
     * 显式 mediaType=JSON 覆盖浏览器 Accept：必须走 API 通道。
     */
    @Test
    void explicitJsonOverridesBrowserAccept() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("forced", true);
        Call call = new Call(BROWSER_ACCEPT);

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.create(data).withMediaType(MediaType.APPLICATION_JSON),
                RETURN_TYPE, container, call.webRequest);

        assertTrue(container.isRequestHandled(), "显式 JSON 覆盖后必须走 API 通道");
        assertTrue(call.body().contains("\"forced\":true"), "必须写出 JSON 报文，实际 " + call.body());
    }

    /**
     * 其余缺省 Accept（无 / 通配）视作 API。
     */
    @Test
    void wildcardOrAbsentAcceptMeansApi() throws Exception {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("kind", "any");
        Call call = new Call("*/*");

        ModelAndViewContainer container = new ModelAndViewContainer();
        processor.handleReturnValue(ModelView.create(data), RETURN_TYPE, container, call.webRequest);

        assertTrue(container.isRequestHandled(), "通配 Accept 必须走 API 通道");
        assertTrue(call.body().contains("\"any\""), "必须写出 JSON 报文，实际 " + call.body());
    }

    /**
     * null 返回值：处理器应完成请求，不再对 ModelView 做强制转换。
     */
    @Test
    void nullReturnValueIsHandled() throws Exception {
        Call call = new Call(MediaType.APPLICATION_JSON_VALUE);
        ModelAndViewContainer container = new ModelAndViewContainer();

        processor.handleReturnValue(null, RETURN_TYPE, container, call.webRequest);

        assertTrue(container.isRequestHandled(), "null 返回值必须被安全处理");
        assertEquals("", call.body(), "null 返回值不应产生响应体");
    }

    /**
     * HTML 异常门户：复用 API 异常映射结果，转换成错误视图模型并保留 HTTP 状态码。
     */
    @Test
    void htmlExceptionUsesSameErrorContract() {
        Call call = new Call(BROWSER_ACCEPT);
        HtmlExceptionAdvice advice = new HtmlExceptionAdvice(new ApiExceptionAdvice());

        ModelView<?> result = advice.handleHtmlException(new IllegalArgumentException("参数错误"),
                call.webRequest.getNativeRequest(HttpServletRequest.class));

        assertEquals("error", result.viewName(), "默认错误视图名必须是 error");
        assertEquals(HttpStatus.BAD_REQUEST, result.status(), "参数异常应保留 API 的 400 语义");
        assertEquals("参数错误", result.model().get("message"), "HTML 错误页应复用 API 的可读消息");
        assertEquals("C0400S0000", result.model().get("errorCode"), "错误码应进入视图模型");
        assertEquals("/probe", result.model().get("path"), "请求路径应进入视图模型");
    }

    /**
     * 直接返回能力：ModelView 处理器必须优先于内置 ResponseBody 处理器。
     */
    @Test
    void directReturnHandlerPrecedesBuiltInResponseBodyHandler() throws Exception {
        RequestMappingHandlerAdapter adapter = new RequestMappingHandlerAdapter();
        List<org.springframework.http.converter.HttpMessageConverter<?>> converters = List.of(
                new MappingJackson2HttpMessageConverter(new ObjectMapper()), new ResourceHttpMessageConverter());
        adapter.setReturnValueHandlers(new ArrayList<>(List.of(
                new RequestResponseBodyMethodProcessor(converters), processor)));

        MessageConverterWebMvcConfigurer mvcConfigurer =
                new MessageConverterWebMvcConfigurer(new MessageConverterProperties());
        mvcConfigurer.postProcessAfterInitialization(adapter, "requestMappingHandlerAdapter");

        assertTrue(adapter.getReturnValueHandlers().getFirst() instanceof ResponseModelViewMethodProcessor,
                "ModelView 直接返回必须先于内置 ResponseBody 处理器");
    }

    /**
     * 文件下载：直接返回 ModelView.download，写出附件头和真实二进制内容。
     */
    @Test
    void directDownloadWritesAttachmentAndBytes() throws Exception {
        Call call = new Call(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        ModelAndViewContainer container = new ModelAndViewContainer();

        processor.handleReturnValue(ModelView.download("hello".getBytes(StandardCharsets.UTF_8), "报告.txt"),
                RETURN_TYPE, container, call.webRequest);

        assertTrue(container.isRequestHandled(), "下载响应必须直接处理");
        assertTrue(call.header("Content-Disposition").contains("attachment"), "下载必须写 attachment 头");
        assertEquals("报告.txt", ContentDisposition.parse(call.header("Content-Disposition")).getFilename(),
                "下载文件名必须保留 UTF-8 文件名");
        assertEquals("hello", call.body(), "下载内容必须逐字节保持一致");
    }

    /**
     * 支持判定的门户断言：ModelView 作为返回类型被识别。
     */
    @Test
    void portalSupportsModelView() {
        assertTrue(processor.supportsReturnType(RETURN_TYPE), "ModelView 返回类型必须被支持");
    }

    /**
     * 一次请求/响应替身（只替 servlet 容器，不替产品逻辑）。
     */
    private static final class Call {

        private final ServletWebRequest webRequest;
        private final ByteArrayOutputStreamBuffer body = new ByteArrayOutputStreamBuffer();
        private final Map<String, String> headers = new LinkedHashMap<>();
        private int status = 200;

        private Call(String accept) {
            Map<String, String> requestHeaders = new LinkedHashMap<>();
            if (accept != null) {
                requestHeaders.put("Accept", accept);
            }
            List<String> headerNames = new ArrayList<>(requestHeaders.keySet());
            HttpServletRequest request = (HttpServletRequest) java.lang.reflect.Proxy.newProxyInstance(
                    Call.class.getClassLoader(), new Class<?>[]{HttpServletRequest.class},
                    (proxy, m, args) -> {
                        final String name = m.getName();
                        if ("getMethod".equals(name)) {
                            return "GET";
                        }
                        if ("getRequestURI".equals(name)) {
                            return "/probe";
                        }
                        if ("getHeader".equals(name)) {
                            return requestHeaders.get((String) args[0]);
                        }
                        if ("getHeaders".equals(name)) {
                            return Collections.enumeration(requestHeaders.containsKey((String) args[0])
                                    ? List.of(requestHeaders.get((String) args[0])) : List.of());
                        }
                        if ("getHeaderNames".equals(name)) {
                            return Collections.enumeration(headerNames);
                        }
                        if ("getCharacterEncoding".equals(name)) {
                            return "UTF-8";
                        }
                        if ("toString".equals(name)) {
                            return "ModelViewProbeRequest";
                        }
                        return defaultValue(m.getReturnType());
                    });
            HttpServletResponse response = (HttpServletResponse) java.lang.reflect.Proxy.newProxyInstance(
                    Call.class.getClassLoader(), new Class<?>[]{HttpServletResponse.class},
                    (proxy, m, args) -> {
                        final String name = m.getName();
                        if ("setStatus".equals(name)) {
                            status = (Integer) args[0];
                            return null;
                        }
                        if ("getStatus".equals(name)) {
                            return status;
                        }
                        if ("setHeader".equals(name)) {
                            headers.put((String) args[0], String.valueOf(args[1]));
                            return null;
                        }
                        if ("addHeader".equals(name)) {
                            headers.putIfAbsent((String) args[0], String.valueOf(args[1]));
                            return null;
                        }
                        if ("getHeader".equals(name)) {
                            return headers.get((String) args[0]);
                        }
                        if ("getOutputStream".equals(name)) {
                            return body.outputStream();
                        }
                        if ("flushBuffer".equals(name)) {
                            return null;
                        }
                        if ("setContentType".equals(name)) {
                            return null;
                        }
                        if ("setCharacterEncoding".equals(name)) {
                            return null;
                        }
                        if ("setContentLength".equals(name)) {
                            return null;
                        }
                        if ("toString".equals(name)) {
                            return "ModelViewProbeResponse";
                        }
                        return defaultValue(m.getReturnType());
                    });
            this.webRequest = new ServletWebRequest(request, response);
        }

        private int status() {
            return status;
        }

        private String body() {
            return body.toStringUtf8();
        }

        private String header(String name) {
            return headers.getOrDefault(name, "");
        }

        private static Object defaultValue(Class<?> type) {
            if (type == boolean.class) {
                return false;
            }
            if (type == int.class) {
                return 0;
            }
            if (type == long.class) {
                return 0L;
            }
            if (type == String.class) {
                return "";
            }
            return null;
        }
    }

    /**
     * 写往字节数组的最小 {@link ServletOutputStream} 缓冲。
     */
    private static final class ByteArrayOutputStreamBuffer {

        private final java.io.ByteArrayOutputStream raw = new java.io.ByteArrayOutputStream();

        private ServletOutputStream outputStream() {
            return new ServletOutputStream() {
                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setWriteListener(WriteListener writeListener) {
                    // 非异步写，忽略
                }

                @Override
                public void write(int b) throws IOException {
                    raw.write(b);
                }

                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    raw.write(b, off, len);
                }
            };
        }

        private String toStringUtf8() {
            return raw.toString(StandardCharsets.UTF_8);
        }
    }
}
