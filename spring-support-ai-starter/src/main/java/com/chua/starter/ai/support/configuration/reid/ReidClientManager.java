package com.chua.starter.ai.support.configuration.reid;

import com.chua.common.support.utils.StringUtils;
import com.chua.deeplearning.support.face.FaceDetector;
import com.chua.deeplearning.support.face.FacePipeline;
import com.chua.deeplearning.support.feature.FeatureExtractor;
import com.chua.deeplearning.support.reid.DefaultPersonTrack;
import com.chua.deeplearning.support.reid.FaceReidPipeline;
import com.chua.deeplearning.support.reid.PersonTrack;
import com.chua.starter.ai.capability.setting.GlobalSettingReader;
import com.chua.starter.ai.capability.setting.UserIdentityProvider;
import com.chua.starter.ai.support.configuration.face.FaceClientManager;
import com.chua.starter.ai.support.configuration.face.FaceSettingsChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * 人脸重识别客户端管理器。
 *
 * <p>按账号缓存 {@code face} 分组配置对应的检测管线、两套特征提取器和临时轨迹。
 * 包装实例按账号分开，ONNX 权重仍由底层引擎按模型标识复用。个人配置变更仅失效该账号，
 * 全局配置变更失效所有账号；下一次请求在对应账号身份下重建。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReidClientManager {

    /**
     * 配置分组：人脸重识别管线与人脸识别共享 {@code face} 分组，
     * 不再新建独立的 {@code reid} 配置分组。
     */
    private static final String GROUP = "face";

    /**
     * 默认同人判定阈值。
     */
    private static final float DEFAULT_THRESHOLD = 0.5f;

    /**
     * 默认检测置信度阈值（低阈值，尽量多检出模糊/远处人脸）。
     *
     * <p>必须低于 ReID 阈值，否则「不合规」这一档永远不可达：检测阶段就把
     * 低于本值的框过滤掉了，分流看不到它们。</p>
     */
    private static final float DEFAULT_DETECTOR_THRESHOLD = 0.2f;

    /**
     * 默认人脸识别分流阈值：检测置信度 >= 此值走人脸识别，否则走重识别。
     */
    private static final float DEFAULT_FACE_THRESHOLD = 0.5f;

    /**
     * 默认 ReID 阈值：低于人脸阈值但达到此值走重识别；低于此值判为不合规。
     */
    private static final float DEFAULT_REID_THRESHOLD = 0.35f;

    /**
     * 默认 1:N 相似度阈值（人脸识别与 ReID 检索共用兜底）。
     */
    private static final double DEFAULT_MATCH_THRESHOLD = 0.5d;

    /**
     * 默认归并时间窗（秒）。
     */
    private static final int DEFAULT_GAP_SECONDS = 30;

    /**
     * 默认轨迹容量上限。
     */
    private static final int DEFAULT_MAX_TRACKS = 10000;

    /**
     * 默认轨迹保留时长（秒）；0 表示永久。
     */
    private static final int DEFAULT_TTL_SECONDS = 0;

    /**
     * 全局设置读取器。
     */
    private final GlobalSettingReader settingReader;

    /**
     * 人脸客户端管理器（共享检测模型）。
     */
    private final FaceClientManager faceClientManager;

    /**
     * 当前用户身份提供者（要求已登录）
     */
    private final UserIdentityProvider userIdentityProvider;

    /**
     * 按账号隔离的运行实例，由本管理器的同步方法保护。
     */
    private final Map<String, Runtime> runtimes = new HashMap<>();

    /**
     * 某账号的不可变运行实例，两套特征与检测器同时发布。
     *
     * @param pipeline 重识别管线
     * @param track 临时轨迹管理器
     * @param featureExtractor 重识别特征提取器
     * @param faceFeatureExtractor 人脸特征提取器
     * @param detector 检测管线
     * @param lowThresholdDetector 重识别低阈值检测管线
     */
    private record Runtime(FaceReidPipeline pipeline, PersonTrack track,
                           FeatureExtractor featureExtractor, FeatureExtractor faceFeatureExtractor,
                           FacePipeline detector, FacePipeline lowThresholdDetector) {
    }

    /**
     * 在当前账号的配置上下文内构建轻量包装，模型权重仍由底层引擎复用。
     *
     * @return 当前账号的运行实例；未配置模型时为空
     */
    private synchronized Runtime currentRuntime() {
        String account = userIdentityProvider.requireUserId();
        Runtime current = runtimes.get(account);
        if (current == null) {
            current = buildRuntime();
            if (current != null) {
                runtimes.put(account, current);
            }
        }
        return current;
    }

    /**
     * 当前生效的重识别管线（懒构建）。
     *
     * @return 管线；检测或特征模型未配置时返回 {@code null}
     */
    public FaceReidPipeline currentPipeline() {
        Runtime current = currentRuntime();
        return current == null ? null : current.pipeline();
    }

    /**
     * 当前生效的轨迹管理器（懒构建）。
     *
     * @return 轨迹管理器；管线未就绪时返回 {@code null}
     * @deprecated 轨迹按账号隔离，业务侧应使用 {@link #newTrack()} 为每个账号新建一份。
     */
    @Deprecated
    public PersonTrack currentTrack() {
        Runtime current = currentRuntime();
        return current == null ? null : current.track();
    }

    /**
     * 按当前配置新建一个轨迹管理器。
     *
     * <p><b>每个账号一份。</b>轨迹记录的是「这个账号的摄像头看到了谁」，
     * 共享一份会让 A 账号的观测命中 B 账号的轨迹 —— 既是数据越权，
     * 也会产生「认错人」的假阳性。轨迹管理器只存特征与元数据，很轻；
     * 真正重的是 ONNX 模型，那部分由本类单例共享。</p>
     *
     * @return 轨迹管理器
     */
    public PersonTrack newTrack() {
        return new DefaultPersonTrack(
                readThreshold(),
                settingReader.getInt(GROUP, "track_max_tracks", DEFAULT_MAX_TRACKS),
                settingReader.getInt(GROUP, "track_ttl_seconds", DEFAULT_TTL_SECONDS) * 1000L,
                settingReader.getInt(GROUP, "track_gap_seconds", DEFAULT_GAP_SECONDS) * 1000L);
    }

    /**
     * 当前生效的检测管线。
     *
     * @return 检测管线；未就绪时返回 {@code null}
     */
    public FacePipeline currentDetector() {
        Runtime current = currentRuntime();
        return current == null ? null : current.detector();
    }

    /**
     * 当前生效的**低阈值**检测管线（重识别专用）。
     *
     * <p>与 {@link #currentDetector()} 的区别只在<b>检测置信度阈值</b>：
     * 本管线用 {@code face.reid_detector_threshold}（默认 0.3），尽量多检出；
     * 人脸识别那条链路用本分组的检测阈值（默认 0.5），宁可漏检也不误检。</p>
     *
     * @return 低阈值检测管线；未就绪时返回 {@code null}
     */
    public FacePipeline currentLowThresholdDetector() {
        Runtime current = currentRuntime();
        return current == null ? null : current.lowThresholdDetector();
    }

    /**
     * 人脸识别分流阈值。
     *
     * <p><b>检测到的脸的置信度：</b>= 此值的人脸走人脸识别（1:N 定库检索，清晰人脸），
     * < 此值的人脸走重识别（跨帧轨迹，模糊/远处/侧脸）—— 两者基于同一批检测框，
     * 只是由：<b>是否清晰</b> 分流到不同的回答方式。</p>
     *
     * @return 分流阈值
     */
    public float faceThreshold() {
        BigDecimal value = settingReader.getDecimalOrNull(GROUP, "face_threshold");
        return value == null ? DEFAULT_FACE_THRESHOLD : value.floatValue();
    }

    /**
     * 当前生效的**重识别**特征提取器。
     *
     * <p>用于跨帧轨迹归并与 ReID 1:N 检索，取 {@code reid_feature_model}，
     * 留空回落 {@code feature_model}。要「认人」请用 {@link #currentFaceFeatureExtractor()}。</p>
     *
     * @return 特征提取器；未就绪时返回 {@code null}
     */
    public FeatureExtractor currentFeatureExtractor() {
        Runtime current = currentRuntime();
        return current == null ? null : current.featureExtractor();
    }

    /**
     * 当前生效的**人脸识别**特征提取器（{@code feature_model}）。
     *
     * <p><b>为什么要与人脸重识别分开。</b>重识别底库要存两个特征值：
     * 人脸特征用于「这是谁」（1:N 定库），ReID 特征用于「这个人去过哪」（轨迹归并）。
     * 两者必须是同一个模型产出的向量才能各自比对；混用一个提取器会让
     * 「只换了 ReID 模型」变成「把人脸识别也换成了别的模型」。</p>
     *
     * @return 人脸识别特征提取器；未就绪时返回 {@code null}
     */
    public FeatureExtractor currentFaceFeatureExtractor() {
        Runtime current = currentRuntime();
        return current == null ? null : current.faceFeatureExtractor();
    }

    /**
     * 重识别能力是否就绪。
     *
     * @return 就绪返回 true
     */
    public boolean available() {
        return currentPipeline() != null;
    }

    /**
     * 全局配置变更监听：人脸分组更新后热重建。
     *
     * @param event 配置变更事件
     */
    @EventListener
    public synchronized void onSettingsChanged(FaceSettingsChangedEvent event) {
        if (event == null || !GROUP.equals(event.group())) {
            return;
        }
        if (event.userScoped()) {
            runtimes.remove(event.userId());
            return;
        }
        rebuild();
    }

    /**
     * 配置热更新：按最新配置重建重识别实例。
     *
     * <p><b>重建会清空已有轨迹。</b>归并阈值与时间窗变了之后，旧轨迹是按旧参数归并出来的，
     * 留着会让「按新参数解释旧轨迹」得出错误结论（例如新阈值下本该分开的两条轨迹被当成一条）。
     * 与其留下语义不一致的数据，不如清空重建。</p>
     */
    public synchronized void rebuild() {
        runtimes.clear();
        log.info("[ReidClientManager] 人脸重识别实例已失效，下次请求按各账号配置重建");
    }

    /**
     * 按当前配置构建重识别实例。
     *
     * <p>由当前账号配置构建检测与特征的轻量包装，业务轨迹另按账号与分组创建。</p>
     *
     * @return 完整实例；未配置模型时为空
     */
    private Runtime buildRuntime() {
        // 禁止取共享缓存：它可能由另一个账号先初始化。
        FacePipeline sharedDetector = faceClientManager.buildPipelineWith(null);
        if (sharedDetector == null) {
            log.info("[Reid] 人脸检测模型未配置，重识别能力未启用");
            return null;
        }
        // 特征模型分两套：
        //   人脸识别：feature_model      → 1:N 认人
        //   重识别  ：reid_feature_model → 跨帧轨迹归并（留空回落人脸特征模型）
        // 两套特征在入库时各算一次、各写一个向量库，检索时各用各的。
        String faceModel = settingReader.getStr(GROUP, "feature_model");
        String reidModel = settingReader.getStr(GROUP, "reid_feature_model");
        boolean reidOwnModel = StringUtils.isNotBlank(reidModel);
        if (!reidOwnModel || StringUtils.isBlank(faceModel)) {
            reidModel = faceModel;
        }
        if (StringUtils.isBlank(faceModel)) {
            log.info("[Reid] 人脸特征模型未配置，重识别能力未启用");
            return null;
        }
        String device = settingReader.getStr(GROUP, "device");
        FeatureExtractor faceExtractor = createExtractor(faceModel, device);
        FeatureExtractor reidExtractor = reidOwnModel && !reidModel.equals(faceModel)
                ? createExtractor(reidModel, device)
                : faceExtractor;

        // 低阈值检测管线：重识别专用，尽量多检出模糊/远处人脸。
        // 构建失败时退回共享管线（阈值高一点而已，不影响功能，只是少检出一些）。
        FacePipeline lowDetector = buildLowThresholdDetector(sharedDetector);
        // 管线里的轨迹用一份临时实例：共享实例本身不承载任何账号的轨迹，
        // 业务侧会用各自账号的轨迹管理器另建管线。
        PersonTrack accountTrack = newTrack();
        FaceReidPipeline accountPipeline = new FaceReidPipeline(lowDetector, reidExtractor, accountTrack);
        log.info("[Reid] 重识别实例就绪: 人脸特征模型={}, 重识别特征模型={}({}), 阈值={}, 归并窗口={}s, 容量={}, 低阈值检测={},"
                        + " 识别分流={}, ReID 分流={}",
                faceModel, reidModel, reidOwnModel ? "ReID 专用" : "复用人脸特征模型",
                readThreshold(),
                settingReader.getInt(GROUP, "track_gap_seconds", DEFAULT_GAP_SECONDS),
                settingReader.getInt(GROUP, "track_max_tracks", DEFAULT_MAX_TRACKS),
                readLowDetectorThreshold(), faceThreshold(), reidThreshold());
        return new Runtime(accountPipeline, accountTrack, reidExtractor, faceExtractor,
                sharedDetector, lowDetector);
    }

    /**
     * 按模型标识创建特征提取器（可带设备）。
     *
     * @param modelId 模型标识
     * @param device  设备（可空）
     * @return 特征提取器
     */
    private static FeatureExtractor createExtractor(String modelId, String device) {
        FeatureExtractor extractor = FeatureExtractor.create(modelId);
        if (StringUtils.isNotBlank(device)) {
            extractor = extractor.device(device);
        }
        return extractor;
    }

    /**
     * 构建**低阈值**检测管线。
     *
     * <p><b>为什么要单独一份检测管线。</b>人脸识别分组的检测阈值是「宁可漏检也不误检」
     * （默认 0.5），而重识别要「尽量多检出」—— 远处、模糊、侧脸才是重识别的主场
     * （清晰人脸走人脸识别即可）。两者对同一批框的取舍正好相反，共用一个阈值
     * 就必须二选一。</p>
     *
     * <p><b>不会重复加载 ONNX 权重</b>：底层 Translator 由引擎按 modelId 缓存，
     * 这里只是换了阈值参数再取一次翻译器，模型权重仍是同一份。</p>
     *
     * <p>构建失败时返回入参（共享管线）—— 阈值高一些而已，只是少检出一些模糊脸，
     * 不该因此让整个重识别能力不可用。</p>
     *
     * @param sharedDetector 共享检测管线（兜底用）
     * @return 低阈值检测管线
     */
    private FacePipeline buildLowThresholdDetector(FacePipeline sharedDetector) {
        float threshold = readLowDetectorThreshold();
        String detectorModel = settingReader.getStr(GROUP, "detector_model");
        if (StringUtils.isBlank(detectorModel)) {
            // 没有独立的检测模型名：无法自建低阈值管线，退回共享的。
            log.debug("[Reid] 未配置独立检测模型，低阈值检测退回共享管线（阈值 {}）", threshold);
            return sharedDetector;
        }
        try {
            // minConfidence 是检测之后的置信度过滤：把「框的置信度 >= 阈值」这一层
            // 放到管线里做，于是低阈值管线与共享管线共用同一个 ONNX 翻译器，
            // 只是各用一个置信度下限。
            //
            // 注意：ONNX 翻译器自身的内置阈值（ScrFD 默认 0.70）是**更严**的一层，
            // 改不动 —— 但它作用在模型原始输出上，而 minConfidence 作用在翻译器
            // 已经放行的框上。实际效果：minConfidence 越低，能进入后续分流的框越多。
            FacePipeline built = FacePipeline.builder()
                    .detector(detectorModel)
                    .minConfidence(threshold)
                    .build();
            if (built == null) {
                return sharedDetector;
            }
            log.info("[Reid] 低阈值检测管线就绪: 模型={}, 置信度下限={}", detectorModel, threshold);
            return built;
        } catch (Exception ex) {
            log.warn("[Reid] 构建低阈值检测管线失败（退回共享管线）: model={} -> {}",
                    detectorModel, ex.getMessage());
            return sharedDetector;
        }
    }

    /**
     * 读取重识别专用的低阈值检测置信度阈值。
     *
     * @return 阈值
     */
    private float readLowDetectorThreshold() {
        BigDecimal value = settingReader.getDecimalOrNull(GROUP, "reid_detector_threshold");
        return value == null ? DEFAULT_DETECTOR_THRESHOLD : value.floatValue();
    }

    /**
     * 读取同人判定阈值。
     *
     * @return 阈值
     */
    private float readThreshold() {
        BigDecimal value = settingReader.getDecimalOrNull(GROUP, "track_threshold");
        return value == null ? DEFAULT_THRESHOLD : value.floatValue();
    }

    /**
     * ReID 阈值：三档分流的第二档。
     *
     * <p>与 {@link #faceThreshold()} 配合使用：检测置信度 ≥ 人脸阈值走人脸识别；
     * 介于 ReID 阈值与人脸阈值之间走重识别；低于 ReID 阈值判「图片不合规」，
     * 明确提示而不落库。取值 {@code face.reid_threshold}，默认 0.3。</p>
     *
     * @return ReID 阈值
     */
    public float reidThreshold() {
        BigDecimal value = settingReader.getDecimalOrNull(GROUP, "reid_threshold");
        return value == null ? DEFAULT_REID_THRESHOLD : value.floatValue();
    }

    /**
     * ReID 1:N 检索阈值（{@code reid_match_threshold}）。
     *
     * <p>与 {@link #reidThreshold()} 不是同一个东西：后者是<b>分流</b>门槛
     * （这张脸的检测质量够不够进 ReID），本值是<b>相似度</b>门槛
     * （ReID 特征命中底库所需的最低相似度）。留空回落到人脸 1:N 的
     * {@code match_threshold}。</p>
     *
     * @return 相似度阈值
     */
    public double reidMatchThreshold() {
        BigDecimal value = settingReader.getDecimalOrNull(GROUP, "reid_match_threshold");
        if (value != null) {
            return value.doubleValue();
        }
        BigDecimal fallback = settingReader.getDecimalOrNull(GROUP, "match_threshold");
        return fallback == null ? DEFAULT_MATCH_THRESHOLD : fallback.doubleValue();
    }

    /**
     * 构建重识别配置摘要（供日志/健康检查）。
     *
     * <p>检测与特征模型取自 {@code face} 分组（重识别管线共用同一批模型），
     * 摘要里把检测模型也带上，这样前端「检测模型 已配/未配」行才能显示对。</p>
     *
     * @return 摘要
     */
    public String configSummary() {
        return "face-reid{detector=" + settingReader.getStr(GROUP, "detector_model")
                + ", feature=" + settingReader.getStr(GROUP, "feature_model")
                + ", reidFeature=" + settingReader.getStr(GROUP, "reid_feature_model")
                + ", threshold=" + readThreshold()
                + ", gap=" + settingReader.getInt(GROUP, "track_gap_seconds", DEFAULT_GAP_SECONDS) + "s"
                + ", maxTracks=" + settingReader.getInt(GROUP, "track_max_tracks", DEFAULT_MAX_TRACKS)
                + ", device=" + settingReader.getStr(GROUP, "device")
                + ", detectThreshold=" + readLowDetectorThreshold()
                + ", faceThreshold=" + faceThreshold()
                + ", reidThreshold=" + reidThreshold()
                + ", reidMatchThreshold=" + reidMatchThreshold()
                + ", available=" + available() + "}";
    }
}
