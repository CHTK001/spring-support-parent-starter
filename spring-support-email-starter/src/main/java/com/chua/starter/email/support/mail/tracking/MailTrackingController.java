package com.chua.starter.email.support.mail.tracking;

import com.chua.starter.common.support.api.annotation.TokenForIgnore;
import com.chua.starter.email.support.mail.MailboxResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 邮件阅读回执端点。
 *
 * <p>像素端点挂在 {@code /mail-open/<id>.gif}（刻意不带 {@code /api} 前缀）：
 * 它是给收件人邮件客户端匿名拉取的图片，既不能要求登录态，也不应落进
 * {@code /api/**} 的嗅探挑战与鉴权链，否则客户端只会拿到 JSON 错误页而不是图片。</p>
 *
 * <p>查询端点在邮件控制器前缀下（{@code /api/accounts/{accountId}/mailbox/tracking}），
 * 供写信界面展示「已发出但未打开 / 已打开 N 次」。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@RestController
public class MailTrackingController {

    private final MailTrackingService trackingService;

    /**
     * 构造控制器。
     *
     * @param trackingService 追踪服务
     */
    public MailTrackingController(MailTrackingService trackingService) {
        this.trackingService = trackingService;
    }

    /**
     * 阅读回执像素（收件人客户端匿名拉取）。
     *
     * <p>无论标识是否命中都返回同一张 1×1 透明 GIF：命不中不暴露「这个 id 不存在」，
     * 也不让邮件里出现破图。响应禁止缓存，否则第二次打开不会回源、计数永远停在 1。</p>
     *
     * @param id      追踪标识
     * @param request 当前请求（取 IP / UA）
     * @return GIF
     */
    @TokenForIgnore
    @GetMapping(MailTrackingService.PIXEL_PREFIX + "{id}" + MailTrackingService.PIXEL_SUFFIX)
    public ResponseEntity<byte[]> pixel(@PathVariable("id") String id, HttpServletRequest request) {
        if (trackingService.enabled()) {
            trackingService.recordOpen(id, MailTrackingService.clientIp(request),
                    request.getHeader("User-Agent"));
        }
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_GIF)
                .cacheControl(CacheControl.noStore().mustRevalidate())
                .header("Pragma", "no-cache")
                .body(MailTrackingService.pixel());
    }

    /**
     * 某个账号最近的阅读回执记录。
     *
     * @param accountId 账号标识
     * @param limit     条数上限（默认 20）
     * @return 记录清单（按发送时间倒序）
     */
    @GetMapping("/api/accounts/{accountId}/mailbox/tracking")
    public MailboxResult<List<MailTrackingRecord>> list(
            @PathVariable("accountId") String accountId,
            @RequestParam(value = "limit", required = false) Integer limit) {
        return MailboxResult.ok(trackingService.list(accountId, limit));
    }
}
