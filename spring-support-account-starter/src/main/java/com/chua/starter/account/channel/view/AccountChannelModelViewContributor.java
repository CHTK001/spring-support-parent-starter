package com.chua.starter.account.channel.view;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import java.util.Map;

/** Optional, read-only additions to the account-owned model view. */
public interface AccountChannelModelViewContributor {

    /** Add runtime fields before capability projection. */
    default void contributeRuntimeFields(SysAccountChannel provider, SysAccountChannelModel model,
                                         Map<String, Object> response) {
    }

    /** Fill missing metrics without changing the model asset. */
    default void enrichMetrics(SysAccountChannel provider, SysAccountChannelModel model,
                               Map<String, Object> metrics) {
    }
}
