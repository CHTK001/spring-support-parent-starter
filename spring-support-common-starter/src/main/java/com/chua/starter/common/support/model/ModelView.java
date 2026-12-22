package com.chua.starter.common.support.model;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;

import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 模型视图（双模返回值）
 *
 * <p>Controller 返回本类型时，由 {@code ResponseModelViewMethodProcessor} 按客户端偏好决定
 * 走「浏览器视图」还是「API 消息转换」两条通道：
 * <ul>
 *   <li><b>API（默认）</b>：{@link #create(Object)} 以 JSON 序列化 {@link #data()}，媒体类型按
 *       请求 Accept / 显式 {@link #mediaType()} 协商；</li>
 *   <li><b>浏览器视图</b>：{@link #view(String)} / {@link #view(String, Map)} 显式指定模板名与
 *       视图模型属性，Accept 含 text/html 时渲染模板；{@link #redirect(String)} /
 *       {@link #forward(String)} 走 302 / 服务端转发。</li>
 * </ul>
 *
 * @param <T>       数据类型
 * @param data      数据（API 通道的响应体；浏览器视图且未显式给 {@code viewName} 时，
 *                  CharSequence 按视图名处理，兼容旧行为）
 * @param mediaType 期望响应媒体类型；非 {@code null} 时优先于请求 Accept；为
 *                  {@link MediaType#TEXT_HTML} 族时走浏览器视图通道
 * @param viewName  浏览器视图名（支持 {@code redirect:} / {@code forward:} 前缀）；与
 *                  {@link #model()} 共同构成模板渲染目标，可为 {@code null}
 * @param model     视图模型属性（渲染模板用的变量），可为空
 * @param status    响应状态码；视图通道写入 {@code ModelAndViewContainer}，API 通道写入响应状态
 * @param redirectAttributes 重定向 URL 参数，交给 {@code RedirectAttributesModelMap} 格式化
 * @param flashAttributes    重定向后一次性可读的 Flash 属性
 * @param downloadFilename   下载文件名；非空时 API 通道写入 attachment 响应头
 * @author CH
 * @since 4.0.0
 */
public record ModelView<T>(
        T data,
        MediaType mediaType,
        String viewName,
        Map<String, Object> model,
        HttpStatus status,
        Map<String, Object> redirectAttributes,
        Map<String, Object> flashAttributes,
        String downloadFilename) {

    /**
     * 紧凑构造器：模型属性防御性不可变拷贝（允许 null 值），null 归一为空表。
     */
    public ModelView {
        model = immutableCopy(model);
        redirectAttributes = immutableCopy(redirectAttributes);
        flashAttributes = immutableCopy(flashAttributes);
    }

    /**
     * 兼容旧构造：仅数据 + 媒体类型，不携带视图目标与状态码。
     *
     * @param data      数据
     * @param mediaType 媒体类型
     */
    public ModelView(T data, MediaType mediaType) {
        this(data, mediaType, null, Map.of(), null, Map.of(), Map.of(), null);
    }

    /**
     * 创建模型view实例
     *
     * @param data 数据内容
     * @param <T>  数据类型
     * @return ModelView实例，默认使用JSON媒体类型（API 通道）
     */
    public static <T> ModelView<T> create(T data) {
        return new ModelView<>(data, MediaType.APPLICATION_JSON, null, Map.of(), null, Map.of(), Map.of(), null);
    }

    /**
     * 显式 API 通道（与 {@link #create(Object)} 等价，语义更明确）。
     *
     * @param data 数据内容
     * @param <T>  数据类型
     * @return ModelView实例
     */
    public static <T> ModelView<T> data(T data) {
        return create(data);
    }

    /**
     * 指定浏览器视图名（非重定向/转发，无模型属性）。
     *
     * @param viewName 视图名
     * @return ModelView实例
     */
    public static ModelView<String> view(String viewName) {
        return new ModelView<>(null, MediaType.TEXT_HTML, viewName, Map.of(), null, Map.of(), Map.of(), null);
    }

    /**
     * 指定浏览器视图名与视图模型属性（模板变量）。
     *
     * @param viewName 视图名
     * @param model    视图模型属性
     * @return ModelView实例
     */
    public static ModelView<String> view(String viewName, Map<String, Object> model) {
        return new ModelView<>(null, MediaType.TEXT_HTML, viewName, model, null, Map.of(), Map.of(), null);
    }

    /**
     * 302 重定向（视图名带 {@code redirect:} 前缀）。
     *
     * @param url 重定向目标地址
     * @return ModelView实例
     */
    public static ModelView<String> redirect(String url) {
        return new ModelView<>(null, MediaType.TEXT_HTML, "redirect:" + url, Map.of(), null, Map.of(), Map.of(), null);
    }

    /**
     * 302 重定向并附加 URL 查询参数。
     *
     * @param url        重定向目标地址
     * @param attributes 重定向 URL 参数
     * @return ModelView实例
     */
    public static ModelView<String> redirect(String url, Map<String, Object> attributes) {
        return new ModelView<>(null, MediaType.TEXT_HTML, "redirect:" + url, Map.of(), null, attributes, Map.of(), null);
    }

    /**
     * 302 重定向并同时附加 URL 查询参数与 Flash 属性。
     *
     * @param url               重定向目标地址
     * @param attributes        重定向 URL 参数
     * @param flashAttributes   重定向后一次性可读的属性
     * @return ModelView实例
     */
    public static ModelView<String> redirect(String url, Map<String, Object> attributes,
                                             Map<String, Object> flashAttributes) {
        return new ModelView<>(null, MediaType.TEXT_HTML, "redirect:" + url, Map.of(), null,
                attributes, flashAttributes, null);
    }

    /**
     * 302 重定向并附加 Flash 属性。
     *
     * @param url            重定向目标地址
     * @param flashAttributes 重定向后一次性可读的属性
     * @return ModelView实例
     */
    public static ModelView<String> redirectWithFlash(String url, Map<String, Object> flashAttributes) {
        return redirect(url, Map.of(), flashAttributes);
    }

    /**
     * 服务端转发（视图名带 {@code forward:} 前缀）。
     *
     * @param path 转发目标路径
     * @return ModelView实例
     */
    public static ModelView<String> forward(String path) {
        return new ModelView<>(null, MediaType.TEXT_HTML, "forward:" + path, Map.of(), null, Map.of(), Map.of(), null);
    }

    /**
     * 文件下载，使用 attachment 处置方式并保持 Resource 流式输出。
     *
     * @param resource 文件资源
     * @param filename 下载文件名
     * @return 文件下载 ModelView
     */
    public static ModelView<Resource> download(Resource resource, String filename) {
        return download(resource, filename, MediaType.APPLICATION_OCTET_STREAM);
    }

    /**
     * 文件下载，使用指定媒体类型。
     *
     * @param resource  文件资源
     * @param filename  下载文件名
     * @param mediaType 文件媒体类型
     * @return 文件下载 ModelView
     */
    public static ModelView<Resource> download(Resource resource, String filename, MediaType mediaType) {
        return new ModelView<>(resource, mediaType, null, Map.of(), null, Map.of(), Map.of(), filename);
    }

    /**
     * 字节数组下载。
     *
     * @param content  文件内容
     * @param filename 下载文件名
     * @return 文件下载 ModelView
     */
    public static ModelView<Resource> download(byte[] content, String filename) {
        return download(new ByteArrayResource(content), filename);
    }

    /**
     * 输入流下载，响应转换器负责消费输入流，不在此处预读。
     *
     * @param input    文件输入流
     * @param filename 下载文件名
     * @return 文件下载 ModelView
     */
    public static ModelView<Resource> download(InputStream input, String filename) {
        return download(new InputStreamResource(input), filename);
    }

    /**
     * 携带响应状态码。
     *
     * @param status 状态码
     * @return 新 ModelView 实例
     */
    public ModelView<T> withStatus(HttpStatus status) {
        return new ModelView<>(data, mediaType, viewName, model, status, redirectAttributes, flashAttributes, downloadFilename);
    }

    /**
     * 覆盖媒体类型。
     *
     * @param mediaType 媒体类型
     * @return 新 ModelView 实例
     */
    public ModelView<T> withMediaType(MediaType mediaType) {
        return new ModelView<>(data, mediaType, viewName, model, status, redirectAttributes, flashAttributes, downloadFilename);
    }

    /**
     * 覆盖视图模型属性。
     *
     * @param model 视图模型属性
     * @return 新 ModelView 实例
     */
    public ModelView<T> withModel(Map<String, Object> model) {
        return new ModelView<>(data, mediaType, viewName, model, status, redirectAttributes, flashAttributes, downloadFilename);
    }

    /**
     * 追加单个视图模型属性。
     *
     * @param key   键
     * @param value 值
     * @return 新 ModelView 实例
     */
    public ModelView<T> withAttribute(String key, Object value) {
        Map<String, Object> merged = new LinkedHashMap<>(model);
        merged.put(key, value);
        return new ModelView<>(data, mediaType, viewName,
                Collections.unmodifiableMap(new LinkedHashMap<>(merged)), status,
                redirectAttributes, flashAttributes, downloadFilename);
    }

    /**
     * 追加重定向 URL 参数。
     *
     * @param key   参数名
     * @param value 参数值
     * @return 新 ModelView 实例
     */
    public ModelView<T> withRedirectAttribute(String key, Object value) {
        Map<String, Object> merged = new LinkedHashMap<>(redirectAttributes);
        merged.put(key, value);
        return new ModelView<>(data, mediaType, viewName, model, status, merged, flashAttributes, downloadFilename);
    }

    /**
     * 追加 Flash 属性。
     *
     * @param key   属性名
     * @param value 属性值
     * @return 新 ModelView 实例
     */
    public ModelView<T> withFlashAttribute(String key, Object value) {
        Map<String, Object> merged = new LinkedHashMap<>(flashAttributes);
        merged.put(key, value);
        return new ModelView<>(data, mediaType, viewName, model, status, redirectAttributes, merged, downloadFilename);
    }

    /**
     * 覆盖重定向 URL 参数。
     *
     * @param attributes 重定向 URL 参数
     * @return 新 ModelView 实例
     */
    public ModelView<T> withRedirectAttributes(Map<String, Object> attributes) {
        return new ModelView<>(data, mediaType, viewName, model, status, attributes, flashAttributes, downloadFilename);
    }

    /**
     * 覆盖 Flash 属性。
     *
     * @param attributes Flash 属性
     * @return 新 ModelView 实例
     */
    public ModelView<T> withFlashAttributes(Map<String, Object> attributes) {
        return new ModelView<>(data, mediaType, viewName, model, status, redirectAttributes, attributes, downloadFilename);
    }

    /**
     * 覆盖下载文件名。
     *
     * @param filename 下载文件名；传 null 清除下载标识
     * @return 新 ModelView 实例
     */
    public ModelView<T> withDownloadFilename(String filename) {
        return new ModelView<>(data, mediaType, viewName, model, status, redirectAttributes, flashAttributes, filename);
    }

    /**
     * 兼容五组件构造器。
     *
     * @param data      数据
     * @param mediaType 媒体类型
     * @param viewName  视图名
     * @param model     视图模型
     * @param status    响应状态
     */
    public ModelView(T data, MediaType mediaType, String viewName, Map<String, Object> model, HttpStatus status) {
        this(data, mediaType, viewName, model, status, Map.of(), Map.of(), null);
    }

    /**
     * 兼容七组件构造器。
     */
    public ModelView(T data, MediaType mediaType, String viewName, Map<String, Object> model, HttpStatus status,
                     Map<String, Object> redirectAttributes, Map<String, Object> flashAttributes) {
        this(data, mediaType, viewName, model, status, redirectAttributes, flashAttributes, null);
    }

    /**
     * 复制模型属性并保持 null 值。
     */
    private static Map<String, Object> immutableCopy(Map<String, Object> source) {
        return source == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }
}
