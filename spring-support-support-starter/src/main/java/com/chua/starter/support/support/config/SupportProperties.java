package com.chua.starter.support.support.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 认证对象分发配置（前缀 {@code plugin.support}）。
 *
 * <p>当前身份认证为 appkey 模式：服务端按 {@link Server#getAppKeys()} 的
 * appKey → 共享密钥 allowlist 验签；后续接 oauth 时在服务端一侧换用
 * {@code SupportAuthenticator} 实现，配置形状不变。密钥材料只应来自受保护
 * 的配置载体（环境变量、配置中心），不要写进代码或日志。</p>
 */
@Data
@ConfigurationProperties(prefix = "plugin.support")
public class SupportProperties {

    /** 总开关：关闭后不装配服务端与客户端拉取（默认开，显式 false 零装配）。 */
    private boolean enabled = true;

    /** 服务端耐久配置。 */
    private final Server server = new Server();

    /** 客户端拉取配置。 */
    private final Client client = new Client();

    /**
     * 服务端配置。
     */
    @Data
    public static class Server {

        /** 是否启动分发服务端。 */
        private boolean enabled = true;

        /** 绑定地址。 */
        private String host = "0.0.0.0";

        /** 绑定端口，0 表示系统分配（启动后以真实端口为准）。 */
        private int port = 0;

        /** 清单签发密钥（服务端专用，与客户端 appkey 密钥分离）；空表示不签名。 */
        private String manifestSignSecret = "";

        /**
         * 长期 X25519 私钥十六进制（keylog 传输加密）：非空时服务端以
         * {@code server:<私钥>} 启用 keylog 流式加密；空表示明文传输（仅本机/测试）。
         */
        private String privateKeyHex = "";

        /** appkey allowlist：appKey → 共享密钥。 */
        private Map<String, String> appKeys = new LinkedHashMap<>();

        /** 认证时间窗（毫秒），与 KeyLogCodec 默认五分钟窗口对齐。 */
        private long authWindowMillis = 5 * 60 * 1000L;

        /**
         * 发布载荷：objectId → 源码的 Base64（UTF-8）。
         *
         * <p>多行源码直接写属性值要逐行转义 {@code \n} 且易被绑定层截断，
         * 故种子走单行 Base64；生产宿主注入自己的 PayloadStore 时本字段可空。</p>
         */
        private Map<String, String> sourcesBase64 = new LinkedHashMap<>();

        /** 发布分片大小（字节）。 */
        private int fragmentSize = 8192;

        /** 是否允许明文传输（默认禁止）；源码分发默认必须走 keylog。 */
        private boolean allowPlaintext = false;

        /** 存储类型：memory（默认，重启即丢）/ file（按目录持久化并支持回滚）。 */
        private String storeType = "memory";

        /** file 存储根目录；storeType=file 时必填绝对或相对路径。 */
        private String storeDir = "";
    }

    /**
     * 客户端配置。
     */
    @Data
    public static class Client {

        /** 是否启动客户端拉取。 */
        private boolean enabled = true;

        /** 服务端主机（支持 discovery 语义的宿主在应用层先解析成直连地址再注入）。 */
        private String host = "127.0.0.1";

        /** 服务端端口。 */
        private int port = 0;

        /** 本客户端 appkey 标识。 */
        private String appKey = "";

        /** 本客户端共享密钥。 */
        private String secret = "";

        /** 清单验签密钥，空表示不验签（必须与服务端签发口径一致）。 */
        private String manifestVerifySecret = "";

        /**
         * 长期 X25519 公钥十六进制 + 可选指纹（{@code <公钥>#<指纹>} 或裸公钥）：
         * 非空时客户端以 {@code client:<公钥>[#指纹]} 启用 keylog 流式加密。
         * 指纹推荐钉死，公钥被替换时直接拒绝。
         */
        private String publicKeyBinding = "";

        /** 清单允许最大年龄（毫秒）；<=0 表示不校验，默认五分钟。 */
        private long manifestMaxAgeMillis = 5 * 60 * 1000L;

        /** 单对象源码字节上限。 */
        private int maxSourceBytes = 8 * 1024 * 1024;

        /** 拉取失败最大退避间隔（毫秒）；<=0 表示固定间隔不退避。 */
        private long maxBackoffMillis = 60_000L;

        /** 拉取间隔（毫秒）。 */
        private long intervalMillis = 5000L;

        /** 首次拉取延迟（毫秒）。 */
        private long initialDelayMillis = 500L;

        /** 本地登记的对象：objectId → 登记项字段。 */
        private List<Registration> registrations = new ArrayList<>();
    }

    /**
     * 客户端单对象本地登记：Marker 名与构造参数由客户端自己决定，服务端不感知。
     */
    @Data
    public static class Registration {

        /** 对象标识，与服务端 sources 的键一致。 */
        private String objectId;

        /** ScriptMarker SPI 名（如 dynamic / groovy / java），空表示 dynamic。 */
        private String marker = "dynamic";

        /** 构造参数（按位置传入 Marker.createObject）。 */
        private List<Object> args = new ArrayList<>();
    }
}
