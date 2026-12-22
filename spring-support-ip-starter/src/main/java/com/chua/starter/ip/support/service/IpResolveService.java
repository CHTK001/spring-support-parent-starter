package com.chua.starter.ip.support.service;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.network.ip.GeoCity;
import com.chua.starter.ip.support.vo.IpLookupVO;

import java.util.concurrent.CompletableFuture;

/**
 * IP 转物理地址（归属地）统一服务门户。
 *
 * <p>本接口是 IP 归属地能力的<b>唯一入口</b>：日志、登录审计、用户资料、AI 用量与
 * {@code /v2/ip/lookup} 端点共用同一份解析器、同一份结果缓存与同一条异步链路，
 * 不再各自 {@code new} 解析器或各自维护缓存。</p>
 *
 * <h3>两种出参形状</h3>
 * <ul>
 *   <li>{@link #transferAddress(String)}：审计与落库用的实体（{@link GeoCity}），
 *       成功时携带 {@code 国家/省/市/ISP}；解析器不可用或超时返回可读失败。</li>
 *   <li>{@link #lookup(String)}：前端契约（{@link IpLookupVO}），字段与
 *       {@code ReIpText} 一一对应；查不到时返回 {@code null}，由端点给出失败码。</li>
 * </ul>
 *
 * <h3>懒加载与异步</h3>
 * <p>解析器（{@code IpPosition} SPI，本地离线库）首次使用时才构造，启动阶段不读库；
 * 解析一律在模块自带的守护线程池上执行，同一个 IP 的并发请求合并为一次解析，
 * 调用方按 {@code plugin.ip.resolve-timeout-millis} 有界等待。需要真正非阻塞时用
 * {@link #transferAddressAsync(String)} / {@link #lookupAsync(String)}。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public interface IpResolveService {

    /**
     * IP 地址转地理位置信息（同步，有界等待）。
     *
     * @param address IP 地址，支持 {@code 1.2.3.4} 与 {@code 1.2.3.4:8080}（端口被忽略）
     * @return 成功时 {@code ReturnResult.ok(GeoCity)}；地址为空/非法为
     *         {@code illegal}；未启用、无可用数据源或等待超时为 {@code error}
     */
    ReturnResult<GeoCity> transferAddress(String address);

    /**
     * 查询 IP 归属地（同步，有界等待，前端契约）。
     *
     * @param ip IP 地址，支持 {@code 1.2.3.4:8080} 形式
     * @return 归属地；IP 非法、未收录、无可用数据源或等待超时返回 {@code null}
     */
    IpLookupVO lookup(String ip);

    /**
     * 异步解析 IP 归属地实体。
     *
     * <p>调用即返回，不占用调用方线程；结果与 {@link #transferAddress(String)} 同口径，
     * 异常与超时都以失败结果（而非异常）结束。</p>
     *
     * @param address IP 地址
     * @return 异步结果
     */
    CompletableFuture<ReturnResult<GeoCity>> transferAddressAsync(String address);

    /**
     * 异步查询 IP 归属地（前端契约）。
     *
     * @param ip IP 地址
     * @return 异步结果，查不到时为 {@code null}
     */
    CompletableFuture<IpLookupVO> lookupAsync(String ip);
}
