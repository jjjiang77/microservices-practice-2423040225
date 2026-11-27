package com.zjgsu.jby.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

/**
 * 运行期配置：值来自 Nacos Config（共享配置 + 服务专属配置）。
 *
 * <p>{@code @RefreshScope} 让 Bean 在配置变更后按需重建，
 * 无需重新打包或重启进程即可读到新值。</p>
 */
@Component
@RefreshScope
public class AppSettings {

    private final String env;
    private final long jwtTtlSeconds;

    public AppSettings(
            @Value("${shangxiaotao.env:dev}") String env,
            @Value("${shangxiaotao.security.jwt-ttl-seconds:${JWT_TTL_SECONDS:3600}}") long jwtTtlSeconds) {
        this.env = env;
        this.jwtTtlSeconds = jwtTtlSeconds;
    }

    public String getEnv() {
        return env;
    }

    public long getJwtTtlSeconds() {
        return jwtTtlSeconds;
    }
}
