package com.chua.starter.server.support.pojo;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 服务器下拉选项视图对象，用于布局复制等场景的目标服务器选择。
 * 字段顺序与原有 Map 组装顺序一致，序列化后的 JSON 键名保持不变。
 *
 * @param serverId   服务器标识，对应原 Map 键 serverId
 * @param serverName 服务器名称，对应原 Map 键 serverName
 * @since 2026-11-16
 * @author CH
 */
@ApiModel(description = "服务器下拉选项")
@Schema(description = "服务器下拉选项")
public record ServerOptionVO(
        @ApiModelProperty("服务器标识") @Schema(description = "服务器标识") Integer serverId,
        @ApiModelProperty("服务器名称") @Schema(description = "服务器名称") String serverName) {
}
