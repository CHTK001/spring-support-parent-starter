package com.chua.starter.common.support.logger;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.reflection.ReflectUtils;
import com.chua.common.support.utils.AnnotationUtils;
import com.chua.common.support.utils.MapUtils;
import com.chua.common.support.utils.StringUtils;
import com.chua.spring.support.utils.RequestUtils;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.support.StaticMethodMatcherPointcutAdvisor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Lazy;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.ParserContext;
import org.springframework.expression.common.TemplateParserContext;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static com.chua.common.support.constant.NameConstant.*;

/**
 * 抽象日志切入点顾问
 * <p>提供日志切面的通用功能，包括参数提取、SpEL表达式解析、Swagger注解识别等</p>
 *
 * @author CH
 * @since 2024-01-01
 */
@Lazy
@Slf4j
public abstract class AbstractLoggerPointcutAdvisor extends StaticMethodMatcherPointcutAdvisor implements InitializingBean {

    /**
     * 请求指纹头
     */
    public static final String X_REQ_FINGERPRINT = "x-req-fingerprint";

    @Autowired
    protected HttpServletRequest request; // 请求

    @Autowired
    protected HttpServletResponse response; // 响应

    @Autowired
    protected ApplicationContext applicationContext; // application上下文

    /**
     * 按类名解析注解类型。
     *
     * @param className 全限定类名，不能为 null
     * @return 注解类型；类不存在时返回 null
     */
    @SuppressWarnings("unchecked")
    private static Class<? extends Annotation> resolveAnnotationClass(String className) {
        Class<?> clazz = ReflectUtils.forName(className);
        if (clazz == null) {
            return null;
        }
        return (Class<? extends Annotation>) clazz.asSubclass(Annotation.class);
    }

    /**
     * Swagger 3.x Operation 注解类
     */
    private static final Class<? extends Annotation> OPERATION = resolveAnnotationClass("io.swagger.v3.oas.annotations.Operation");

    /**
     * Swagger 2.x apioperation 注解类
     */
    private static final Class<? extends Annotation> API_OPERATION = resolveAnnotationClass("io.swagger.annotations.ApiOperation");

    /**
     * spel 表达式缓存，避免每次调用都重新解析
     */
    private static final ConcurrentHashMap<String, Expression> EXPRESSION_CACHE = new ConcurrentHashMap<>();
    private static final ExpressionParser EXPRESSION_PARSER = new SpelExpressionParser(); // EXPRESSION_PARSER
    private static final ParserContext TEMPLATE_PARSER_CONTEXT = new TemplateParserContext(); // templateparser上下文

    @Override
    public void afterPropertiesSet() throws Exception {
        this.setAdvice(new MethodInterceptor() {
            @Nullable
            @Override
            public Object invoke(@Nonnull MethodInvocation invocation) throws Throwable {
                return invokeValue(invocation);
            }
        });
    }

    /**
     * 执行方法并记录日志
     *
     * @param invocation 方法调用
     * @return 方法返回值
     * @throws Throwable 方法执行异常
     */
    protected Object invokeValue(MethodInvocation invocation) throws Throwable {
        Object proceed = null;
        Throwable throwable = null;
        long startTime = System.currentTimeMillis();
        try {
            proceed = invocation.proceed();
        } catch (Throwable e) {
            throwable = e;
        }
        /**
         * 创建operate日志记录器。
         * @param proceed proceed
         * @param throwable 抛出
         * @param invocation invocation
         * @param startTime 启动时间
         */
        createOperateLogger(proceed, throwable, invocation, startTime);
        if (null != throwable) {
            throw throwable;
        }
        return proceed;
    }

    /**
     * 创建操作日志
     * <p>子类需要实现此方法来构建具体的日志信息对象并发布事件</p>
     *
     * @param proceed    方法执行结果
     * @param throwable  方法执行异常，为空表示执行成功
     * @param invocation 方法调用信息
     * @param startTime  方法执行开始时间戳
     */
    protected abstract void createOperateLogger(Object proceed, Throwable throwable, MethodInvocation invocation, long startTime);

    /**
     * 获取操作名称
     * <p>优先级：注解name > Swagger 3.x Operation.summary > Swagger 2.x ApiOperation.value</p>
     *
     * @param annotationName 注解中指定的名称
     * @param method         方法对象
     * @return 操作名称，如果无法获取返回null
     */
    protected String getName(String annotationName, Method method) {
        if (StringUtils.isNotBlank(annotationName)) {
            return annotationName;
        }

        // 从 Swagger 3.x 注解获取
        if (null != OPERATION) {
            Annotation declaredAnnotation = method.getDeclaredAnnotation(OPERATION);
            if (null != declaredAnnotation) {
                Map<String, Object> annotationAttributes = AnnotationUtils.getAnnotationAttributes(declaredAnnotation);
                String summary = MapUtils.getString(annotationAttributes, "summary");
                if (StringUtils.isNotBlank(summary)) {
                    return summary;
                }
            }
        }

        // 从 Swagger 2.x 注解获取（兼容老版本）
        if (null != API_OPERATION) {
            Annotation declaredAnnotation = method.getDeclaredAnnotation(API_OPERATION);
            if (null != declaredAnnotation) {
                Map<String, Object> annotationAttributes = AnnotationUtils.getAnnotationAttributes(declaredAnnotation);
                String value = MapUtils.getString(annotationAttributes, "value");
                if (StringUtils.isNotBlank(value)) {
                    return value;
                }
            }
        }

        return null;
    }

    /**
     * 根据方法名自动识别操作模块类型
     *
     * @param method 方法对象
     * @return 操作模块名称
     */
    protected String getModule(Method method) {
        String name = method.getName().toUpperCase();
        if (name.contains(SAVE) || name.contains(INSERT) || name.contains(ADD)) {
            return "添加";
        }
        if (name.contains(UPDATE) || name.contains(MODIFY)) {
            return "修改";
        }
        if (name.contains(DELETE) || name.contains(DROP) || name.contains(REMOVE)) {
            return "删除";
        }
        if (name.contains(RESET)) {
            return "重置";
        }
        return "查询";
    }

    /**
     * 构建请求参数的JSON字符串
     *
     * @param invocation 方法调用信息
     * @return 参数的JSON字符串，如果无参数或构建失败返回null
     */
    protected String buildParamJson(MethodInvocation invocation) {
        List<Object> params = new LinkedList<>();
        for (Object argument : invocation.getArguments()) {
            if (null == argument) {
                continue;
            }
            Class<?> aClass = argument.getClass();
            String typeName = aClass.getTypeName();
            if (HttpServletResponse.class.isAssignableFrom(aClass)
                    || HttpServletRequest.class.isAssignableFrom(aClass)
                    || typeName.startsWith("org.spring")
                    || typeName.startsWith("javax")
                    || typeName.startsWith("java")) {
                continue;
            }
            params.add(argument);
        }

        try {
            return maskSensitiveParams(Json.prettyFormat(params));
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * 脱敏请求参数中的敏感字段值。
     *
     * <p>登录等接口的参数对象会原样序列化进操作日志，详情页可直接读到
     * {@code password} 等明文。按与登录扩展信息清理同一口径的键名片段
     * （{@code password/passwd/salt/totp/secret/credential/card/token}）匹配，
     * 命中键的值替换为 {@code ***}，只改日志副本，不触碰业务入参本身。</p>
     *
     * @param json 参数 JSON 文本
     * @return 脱敏后的 JSON；入参为空原样返回
     */
    static String maskSensitiveParams(String json) {
        if (json == null || json.isEmpty()) {
            return json;
        }
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
                "(?i)(\"(?:[^\"\\\\]|\\\\.)*(?:password|passwd|salt|totp|secret|credential|card|token)(?:[^\"\\\\]|\\\\.)*\"\\s*:\\s*)\"(?:[^\"\\\\]|\\\\.)*\"");
        return pattern.matcher(json).replaceAll("$1\"***\"");
    }

    /**
     * 解析spel表达式内容
     *
     * @param content    表达式内容
     * @param invocation 方法调用信息
     * @param proceed    方法返回值
     * @return 解析后的内容
     */
    protected String getContent(String content, MethodInvocation invocation, Object proceed) {
        if (StringUtils.isEmpty(content)) {
            return "";
        }

        // 复用缓存的 Expression，避免每次重新解析
        Expression expression = EXPRESSION_CACHE.computeIfAbsent(content,
                key -> EXPRESSION_PARSER.parseExpression(key, TEMPLATE_PARSER_CONTEXT));

        EvaluationContext evaluationContext = new StandardEvaluationContext();
        Method method = invocation.getMethod();
        Object[] arguments = invocation.getArguments();
        for (int i = 0; i < arguments.length; i++) {
            evaluationContext.setVariable("$arg" + i, arguments[i]);
            // 别名：模板里写 #{#arg0} 比 #{#$arg0} 更易读，且不依赖 SpEL
            // 是否把 '$' 当合法标识符起始字符（旧写法 $arg0 保留，行为不变）。
            evaluationContext.setVariable("arg" + i, arguments[i]);
        }
        evaluationContext.setVariable("$method", method);
        evaluationContext.setVariable("$result", proceed);

        return Optional.ofNullable(expression.getValue(evaluationContext)).orElse(content).toString();
    }

    /**
     * 发布日志事件
     *
     * @param event 日志事件对象
     */
    protected void publishEvent(Object event) {
        applicationContext.publishEvent(event);
    }

    /**
     * 获取用户标识
     *
     * <p>解析顺序（网关头/会话 → 请求令牌）与实现细节统一在
     * {@link OperatorResolver}：操作日志切面与备份中心的操作日志写入器共用同一份解析，
     * 不各写一套令牌回退。</p>
     *
     * @return 用户ID
     */
    protected String getUserId() {
        return OperatorResolver.userId();
    }

    /**
     * 获取用户名
     *
     * <p>回退策略同 {@link #getUserId()}，共用 {@link OperatorResolver}。</p>
     *
     * @return 用户名
     */
    protected String getUsername() {
        return OperatorResolver.username();
    }

    /**
     * 获取客户端IP
     *
     * @return 客户端IP
     */
    protected String getClientIp() {
        return RequestUtils.getIpAddress(request);
    }

    /**
     * 获取请求URL
     *
     * @return 请求URL
     */
    protected String getRequestUrl() {
        return RequestUtils.getUrl(request);
    }

    /**
     * 获取请求头
     *
     * @param name 头名称
     * @return 头值
     */
    protected String getHeader(String name) {
        return RequestUtils.getHeader(request, name);
    }
}

