package com.zjgsu.jby.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

/**
 * 购买服务的运行期配置，来源为 Nacos Config。
 * {@code @RefreshScope} 让业务开关在配置变更后立即生效。
 */
@Component
@RefreshScope
public class AppSettings {

    private final String env;
    private final boolean purchaseEnabled;

    public AppSettings(
            @Value("${shangxiaotao.env:dev}") String env,
            @Value("${shangxiaotao.feature.purchase-enabled:true}") boolean purchaseEnabled) {
        this.env = env;
        this.purchaseEnabled = purchaseEnabled;
    }

    public String getEnv() {
        return env;
    }

    public boolean isPurchaseEnabled() {
        return purchaseEnabled;
    }
}
