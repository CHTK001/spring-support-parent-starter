package com.chua.starter.job.support.handler;

import com.chua.starter.job.support.annotation.Job;
import com.chua.starter.job.support.dispatch.JobDefinition;
import com.chua.starter.job.support.dispatch.JobRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import com.chua.common.support.utils.CollectionUtils;

/**
 * {@link Job} 注解扫描器, 负责注册本地任务处理器, 并在单例初始化完成后
 * 将扫描到的任务定义同步到 {@link JobRepository} (MyBatis/入内存)。
 *
 * @since 4.0.0.42
 * @author CH
 */
@Slf4j
public class JobAnnotationScanner implements BeanPostProcessor, SmartInitializingSingleton, ApplicationContextAware {

    /**
     * 收集到的 作业definition 列表 (在 post处理之后initialization 阶段累积)
     */
    private final List<JobDefinition> collectedDefinitions = new ArrayList<>();

    /**
     * Spring 上下文 (用于 之后单例instantiated 阶段按类型查找 作业仓库)
     */
    private ApplicationContext applicationContext;

    /**
     * 设置调度配置（用于把 @Job 定义同步到外部引擎时统一分组）。
     *
     * @param properties 调度配置
     */
    public void setJobProperties(com.chua.starter.job.support.JobProperties properties) {
        this.jobProperties = properties;
    }

    /**
     * 调度配置（可空）
     */
    private com.chua.starter.job.support.JobProperties jobProperties;

    @Override
    /**
     * Post处理之后initialization
     * @param bean 对象
     * @param beanName 字符串
     * @return 返回值
     * @throws BeansException 异常
    */
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        Class<?> targetClass = ClassUtils.getUserClass(bean);
        java.util.Map<Method, Job> annotated = null;
        try {
            annotated = MethodIntrospector.selectMethods(
                    targetClass,
                    (MethodIntrospector.MetadataLookup<Job>) method ->
                            AnnotatedElementUtils.findMergedAnnotation(method, Job.class));
        } catch (Throwable ex) {
            log.error("[job] 扫描 @Job 失败, bean={}", beanName, ex);
        }
        if (CollectionUtils.isEmpty(annotated)) {
            return bean;
        }
        for (java.util.Map.Entry<Method, Job> entry : annotated.entrySet()) {
            /**
             * 注册处理器。
             * @param bean Bean
             * @param targetClass 目标类
             * @param entry.getKey( entry.获取键(
             */
            registerHandler(bean, targetClass, entry.getKey(), entry.getValue());
        }
        return bean;
    }

    @Override
    /**
     * 之后单例instantiated
    */
    public void afterSingletonsInstantiated() {
        log.info("[job] @Job 扫描完成, 共注册 {} 个处理器", JobHandlerFactory.getInstance().size());
 // 同步到 作业仓库, 让 作业Leader循环 调度时能查到任务
        if (collectedDefinitions.isEmpty() || applicationContext == null) {
            return;
        }
        try {
            JobRepository repository = applicationContext.getBeanProvider(JobRepository.class)
                    .getIfAvailable();
            if (repository != null) {
                for (JobDefinition definition : collectedDefinitions) {
                    repository.upsert(definition);
                }
                log.info("[job] @Job 任务定义同步到仓库 {} 条", collectedDefinitions.size());
            }
            // 外部引擎（如 PowerJob）也以 @Job 声明为来源，按集群分组同步一次。
            // 缺省分组的 @Job 继承 plugin.job.cluster.group，保证与基座扫描口径一致。
            com.chua.starter.job.support.engine.JobEngine engine =
                    applicationContext.getBeanProvider(com.chua.starter.job.support.engine.JobEngine.class)
                            .getIfAvailable();
            if (engine != null && !com.chua.starter.job.support.engine.LocalJobEngine.NAME.equals(engine.name())) {
                String defaultGroup = jobProperties == null ? "default"
                        : jobProperties.getCluster().getGroup();
                for (JobDefinition definition : collectedDefinitions) {
                    if (definition.getGroup() == null || definition.getGroup().isBlank()) {
                        definition.setGroup(defaultGroup);
                    }
                    try {
                        engine.declare(toSpec(definition));
                    } catch (RuntimeException ex) {
                        log.warn("[job] @Job 同步到外部引擎失败 engine={} name={} cause={}",
                                engine.name(), definition.getName(), ex.getMessage());
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[job] @Job 任务仓库同步失败 cause={}", ex.getMessage());
        }
    }

    /**
     * 把注解扫描得到的定义转成引擎规格。
     *
     * @param definition 注解定义
     * @return 任务规格
     */
    private static com.chua.starter.job.support.dispatch.JobSpec toSpec(JobDefinition definition) {
        com.chua.starter.job.support.dispatch.JobSpec spec =
                new com.chua.starter.job.support.dispatch.JobSpec();
        spec.setJobKey(definition.getName());
        spec.setJobName(definition.getJobName() == null ? definition.getName() : definition.getJobName());
        spec.setDesc(definition.getDesc());
        spec.setGroup(definition.getGroup());
        spec.setEnabled(definition.isEnabled());
        spec.setExecuteTimeout(definition.getExecuteTimeoutSec());
        spec.setFailRetry(definition.getFailRetry());
        spec.setRetryInterval(definition.getRetryIntervalSec());
        spec.setConcurrentPolicy(definition.getConcurrentPolicy());
        spec.setGlueType(definition.getGlueType());
        if (definition.getCron() != null && !definition.getCron().isBlank()) {
            spec.setScheduleType(com.chua.starter.job.support.dispatch.JobSpec.TYPE_CRON);
            spec.setScheduleTime(definition.getCron());
        } else if (definition.getFixedRateMs() > 0) {
            spec.setScheduleType(com.chua.starter.job.support.dispatch.JobSpec.TYPE_FIXED);
            spec.setScheduleTime(String.valueOf(definition.getFixedRateMs()));
        } else if (definition.getFixedDelayMs() > 0) {
            spec.setScheduleType(com.chua.starter.job.support.dispatch.JobSpec.TYPE_DELAY);
            spec.setScheduleTime(String.valueOf(definition.getFixedDelayMs()));
        } else {
            spec.setScheduleType(com.chua.starter.job.support.dispatch.JobSpec.TYPE_NONE);
        }
        return spec;
    }

    @Override
    /**
     * 设置application上下文
     * @param applicationContext 参数
     * @return 返回值
     * @throws BeansException 异常
    */
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
    }

    /**
     * 注册单个处理器。
     *
     * @param bean        业务 Bean
     * @param targetClass 业务类
     * @param method      执行 方法
     * @param job         {@link Job} 注解
     */
    private void registerHandler(Object bean, Class<?> targetClass, Method method, Job job) {
        if (job == null) {
            return;
        }
        String name = job.value();
        if (!StringUtils.hasText(name)) {
            /**
             * illegal状态异常。
             * @param 不能为空 不能为空
             * @param targetClass.getName( Targetclass.getname(
             * @return illegal状态异常的结果
             */
            throw new IllegalStateException("@Job value 不能为空, target=" + targetClass.getName());
        }
        if (method.getParameterCount() > 0) {
            throw new IllegalStateException("@Job 方法必须无参, target="
                    + targetClass.getName() + "#" + method.getName());
        }
        Method initMethod = resolveLifecycleMethod(targetClass, job.init(), "init");
        Method destroyMethod = resolveLifecycleMethod(targetClass, job.destroy(), "destroy");

        BeanJobHandler handler = new BeanJobHandler(
                name,
                job.desc(),
                bean,
                method,
                initMethod,
                destroyMethod
        );
        if (JobHandlerFactory.getInstance().contains(name)) {
            /**
             * illegal状态异常。
             * @param 名冲突 名冲突
             * @param name 名称
             * @return illegal状态异常的结果
             */
            throw new IllegalStateException("@Job 名冲突, name=" + name);
        }
        JobHandlerFactory.getInstance().register(handler);
 // 收集 作业definition 用于同步到仓库
        JobDefinition definition = new JobDefinition();
        definition.setName(name);
        definition.setCron(job.cron());
        definition.setFixedDelayMs(job.fixedDelay());
        definition.setFixedRateMs(job.fixedRate());
        definition.setEnabled(true);
        definition.setDesc(job.desc());
        definition.setGroup(job.group());
        synchronized (collectedDefinitions) {
            collectedDefinitions.add(definition);
        }
        log.info("[job] 注册处理器 name={} desc={}", name, job.desc());
    }

    /**
     * 解析生命周期方法, 未配置时返回 空。
     *
     * @param targetClass 业务类
     * @param methodName  方法名
     * @param lifecycle   阶段名
     * @return 方法, 允许为 空
     */
    private Method resolveLifecycleMethod(Class<?> targetClass, String methodName, String lifecycle) {
        if (!StringUtils.hasText(methodName)) {
            return null;
        }
        Method found = ReflectionUtils.findMethod(targetClass, methodName);
        if (found == null) {
            throw new IllegalStateException(lifecycle + " 方法未找到: "
                    + targetClass.getName() + "#" + methodName);
        }
        if (found.getParameterCount() > 0) {
            throw new IllegalStateException(lifecycle + " 方法必须无参: "
                    + targetClass.getName() + "#" + methodName);
        }
        return found;
    }
}
