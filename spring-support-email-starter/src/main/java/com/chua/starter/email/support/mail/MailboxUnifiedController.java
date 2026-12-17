package com.chua.starter.email.support.mail;

import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统一收件箱入口（全部可见邮箱账号汇总一页）。
 *
 * <p>与单账号端点（{@code /api/accounts/{accountId}/mailbox/**}）分开两个控制器：
 * 单账号控制器带 {@code {accountId}} 路径变量，统一端点没有账号变量，
 * 强行共用一个类会让 {@code /messages} 在两个映射下出现歧义。
 * 编排仍走 {@link MailboxService#unifiedMessages} 一处，不在本类复制规则。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@ApiReturnFormatIgnore
@RestController("mailboxUnifiedController")
@RequestMapping("/api/mailbox-unified")
@RequiredArgsConstructor
public class MailboxUnifiedController {

    /**
     * 收 / 发信箱编排服务
     */
    private final MailboxService mailboxService;

    /**
     * 统一收件箱聚合（全部可见邮箱账号汇总一页）。
     *
     * @param folder         服务端文件夹名（默认收件箱）
     * @param limit          取多少封（默认 20）
     * @param offset         跳过多少封（全局位移）
     * @param unreadOnly     只看未读
     * @param readOnly       只看已读
     * @param flaggedOnly    只看已标星
     * @param attachmentOnly 只看带附件
     * @param oldestFirst    最旧在前（默认最新在前）
     * @param keyword        主题 / 发件人模糊词
     * @return 聚合页（消息带 accountId / hasMore / accountCount / failures）
     */
    @GetMapping("/messages")
    public MailboxResult<MailboxUnifiedPage> unifiedMessages(
            @RequestParam(value = "folder", required = false) String folder,
            @RequestParam(value = "limit", required = false) Integer limit,
            @RequestParam(value = "offset", required = false) Integer offset,
            @RequestParam(value = "unreadOnly", required = false) Boolean unreadOnly,
            @RequestParam(value = "readOnly", required = false) Boolean readOnly,
            @RequestParam(value = "flaggedOnly", required = false) Boolean flaggedOnly,
            @RequestParam(value = "attachmentOnly", required = false) Boolean attachmentOnly,
            @RequestParam(value = "oldestFirst", required = false) Boolean oldestFirst,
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
        query.setKeyword(keyword);
        return MailboxResult.ok(mailboxService.unifiedMessages(query));
    }
}
