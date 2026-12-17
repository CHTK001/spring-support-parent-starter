package com.chua.starter.email.support.mail;


import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 收 / 发信箱接口。
 *
 * <p>挂在统一账号下面：账号页右键「打开邮箱 / 打开短信」进入的就是这里的收信箱，
 * 不跳外链、不依赖第三方 Web 控制台。</p>
 *
 * <ul>
 *   <li>{@code GET /api/accounts/{accountId}/mailbox}：能否收 / 发信与可用文件夹；</li>
 *   <li>{@code GET /api/accounts/{accountId}/mailbox/messages}：某个文件夹的信件列表（不含正文）；</li>
 *   <li>{@code GET /api/accounts/{accountId}/mailbox/messages/{messageId}}：单封详情（含正文）；</li>
 *   <li>{@code POST /api/accounts/{accountId}/mailbox/messages/{messageId}/seen}：标记已读 / 未读；</li>
 *   <li>{@code POST /api/accounts/{accountId}/mailbox/messages/{messageId}/delete}：删除单封；</li>
 *   <li>{@code POST /api/accounts/{accountId}/mailbox/send}：发信（邮件 / 短信统一入口）。</li>
 * </ul>
 *
 * <p>凭据只在服务端解密后交给收信 SPI，本接口不返回、不接受明文密码。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@ApiReturnFormatIgnore
@RestController("accountMailboxController")
@RequestMapping("/api/accounts/{accountId}/mailbox")
@RequiredArgsConstructor
public class MailboxController {

    /**
     * 收 / 发信箱编排服务
     */
    private final MailboxService mailboxService;

    /**
     * 信箱概览。
     *
     * @param accountId 账号标识
     * @return 概览（含可用文件夹与不可用原因）
     */
    @GetMapping
    public MailboxResult<MailboxOverview> overview(@PathVariable("accountId") String accountId) {
        return MailboxResult.ok(mailboxService.overview(accountId));
    }

    /**
     * 取信列表。
     *
     * @param accountId 账号标识
     * @param folder    服务端文件夹名（默认收件箱）
     * @param limit     取多少封（默认 20）
     * @param offset    跳过多少封
     * @param unreadOnly 只看未读
     * @param flaggedOnly 只看已标星
     * @param attachmentOnly 只看带附件
     * @param oldestFirst 最旧在前（默认最新在前）
     * @param preferUnread 未读优先（首屏把未读排在前面）
     * @param keyword   主题 / 发件人模糊词
     * @return 消息列表（不含正文，只带摘要）
     */
    @GetMapping("/messages")
    public MailboxResult<List<MailboxMessage>> messages(
            @PathVariable("accountId") String accountId,
            @RequestParam(value = "folder", required = false) String folder,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset,
            @RequestParam(value = "unreadOnly", required = false) Boolean unreadOnly,
            @RequestParam(value = "readOnly", required = false) Boolean readOnly,
            @RequestParam(value = "flaggedOnly", required = false) Boolean flaggedOnly,
            @RequestParam(value = "attachmentOnly", required = false) Boolean attachmentOnly,
            @RequestParam(value = "oldestFirst", required = false) Boolean oldestFirst,
            @RequestParam(value = "preferUnread", required = false) Boolean preferUnread,
            @RequestParam(value = "keyword", required = false) String keyword) {
        MailboxQuery query = new MailboxQuery();
        if (folder != null) {
            query.setFolder(folder);
        }
        query.setLimit(limit);
        query.setOffset(offset);
        query.setUnreadOnly(unreadOnly);
        query.setReadOnly(readOnly);
        query.setFlaggedOnly(flaggedOnly);
        query.setAttachmentOnly(attachmentOnly);
        query.setOldestFirst(oldestFirst);
        query.setPreferUnread(preferUnread);
        query.setKeyword(keyword);
        return MailboxResult.ok(mailboxService.messages(accountId, query));
    }

    /**
     * 单封邮件详情。
     *
     * @param accountId 账号标识
     * @param messageId 消息标识
     * @param folder    服务端文件夹名（默认收件箱）
     * @return 消息详情（含正文与附件名）
     */
    @GetMapping("/messages/{messageId}")
    public MailboxResult<MailboxMessage> message(
            @PathVariable("accountId") String accountId,
            @PathVariable("messageId") String messageId,
            @RequestParam(value = "folder", required = false) String folder) {
        return MailboxResult.ok(mailboxService.message(accountId, folder, messageId));
    }

    /**
     * 设置已读 / 未读标记。
     *
     * @param accountId 账号标识
     * @param messageId 消息标识
     * @param folder    服务端文件夹名（默认收件箱）
     * @param seen      {@code true} 标记为已读（默认）
     * @return 是否写入成功
     */
    @PostMapping("/messages/{messageId}/seen")
    public MailboxResult<Boolean> markSeen(
            @PathVariable("accountId") String accountId,
            @PathVariable("messageId") String messageId,
            @RequestParam(value = "folder", required = false) String folder,
            @RequestParam(value = "seen", required = false, defaultValue = "true") Boolean seen) {
        return MailboxResult.ok(mailboxService.markSeen(accountId, folder, messageId, Boolean.TRUE.equals(seen)));
    }

    /**
     * 删除单封邮件。
     *
     * <p>用 POST 而不是 DELETE：消息标识可能含特殊字符，且部分网关会丢掉 DELETE 的查询参数。</p>
     *
     * @param accountId 账号标识
     * @param messageId 消息标识
     * @param folder    服务端文件夹名（默认收件箱）
     * @return 是否删除成功
     */
    @PostMapping("/messages/{messageId}/delete")
    public MailboxResult<Boolean> delete(
            @PathVariable("accountId") String accountId,
            @PathVariable("messageId") String messageId,
            @RequestParam(value = "folder", required = false) String folder) {
        return MailboxResult.ok(mailboxService.delete(accountId, folder, messageId));
    }

    /**
     * 移动邮件到另一个文件夹（含归档）。
     *
     * @param accountId 账号标识
     * @param messageId 消息标识
     * @param folder    源文件夹（默认收件箱）
     * @param target    目标文件夹（服务端名）
     * @return 是否移动成功
     */
    @PostMapping("/messages/{messageId}/move")
    public MailboxResult<Boolean> move(
            @PathVariable("accountId") String accountId,
            @PathVariable("messageId") String messageId,
            @RequestParam(value = "folder", required = false) String folder,
            @RequestParam("target") String target) {
        return MailboxResult.ok(mailboxService.move(accountId, folder, messageId, target));
    }

    /**
     * 设置标星标记。
     *
     * @param accountId 账号标识
     * @param messageId 消息标识
     * @param folder    服务端文件夹名（默认收件箱）
     * @param flagged   {@code true} 标星（默认）
     * @return 是否写入成功
     */
    @PostMapping("/messages/{messageId}/flagged")
    public MailboxResult<Boolean> flagged(
            @PathVariable("accountId") String accountId,
            @PathVariable("messageId") String messageId,
            @RequestParam(value = "folder", required = false) String folder,
            @RequestParam(value = "flagged", required = false, defaultValue = "true") Boolean flagged) {
        return MailboxResult.ok(mailboxService.setFlagged(accountId, folder, messageId, Boolean.TRUE.equals(flagged)));
    }

    /**
     * 保存草稿到服务端草稿箱。
     *
     * @param accountId 账号标识
     * @param request   写信内容
     * @return 是否写入成功
     */
    @PostMapping("/draft")
    public MailboxResult<Boolean> draft(
            @PathVariable("accountId") String accountId,
            @RequestBody MailboxSendRequest request) {
        return MailboxResult.ok(mailboxService.saveDraft(accountId, request));
    }

    /**
     * 导出原始邮件（{@code .eml}）。
     *
     * <p>报障取证与本地归档用：返回未经改写的原始 MIME，不含前端的正文渲染结果。</p>
     *
     * @param accountId 账号标识
     * @param messageId 消息标识
     * @param folder    服务端文件夹名（默认收件箱）
     * @param response  HTTP 响应
     * @throws IOException 写出失败
     */
    @GetMapping("/messages/{messageId}/raw")
    public void raw(
            @PathVariable("accountId") String accountId,
            @PathVariable("messageId") String messageId,
            @RequestParam(value = "folder", required = false) String folder,
            HttpServletResponse response) throws IOException {
        byte[] data = mailboxService.raw(accountId, folder, messageId);
        response.setContentType("message/rfc822");
        response.setContentLength(data.length);
        response.setHeader("Content-Disposition", "attachment");
        response.getOutputStream().write(data);
    }

    /**
     * 下载单个附件。
     *
     * <p>直接写二进制到响应流：走统一返回值包装会把文件变成「成功信封里的
     * base64 字符串」，既撑爆响应体又让浏览器无法按文件保存。附件序号取自
     * 邮件详情的 {@code attachments[].index}，文件夹必须与取详情时一致。</p>
     *
     * @param accountId 账号标识
     * @param messageId 消息标识
     * @param index     附件序号
     * @param folder    服务端文件夹名（默认收件箱）
     * @param response  HTTP 响应
     * @throws IOException 写出失败
     */
    @GetMapping("/messages/{messageId}/attachments/{index}")
    public void attachment(
            @PathVariable("accountId") String accountId,
            @PathVariable("messageId") String messageId,
            @PathVariable("index") int index,
            @RequestParam(value = "folder", required = false) String folder,
            HttpServletResponse response) throws IOException {
        byte[] data = mailboxService.attachment(accountId, folder, messageId, index);
        response.setContentType("application/octet-stream");
        response.setContentLength(data.length);
        response.setHeader("Content-Disposition", "attachment");
        response.getOutputStream().write(data);
    }

    /**
     * 发信。
     *
     * @param accountId 账号标识
     * @param request   发信内容
     * @return 发送结果（success / provider / messageId / message）
     */
    @PostMapping("/send")
    public MailboxResult<Map<String, Object>> send(
            @PathVariable("accountId") String accountId,
            @RequestBody MailboxSendRequest request) {
        return MailboxResult.ok(mailboxService.send(accountId, request));
    }
}
