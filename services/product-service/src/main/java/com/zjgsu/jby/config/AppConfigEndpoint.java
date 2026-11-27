package com.zjgsu.jby.config;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

/**
 * 只读配置端点：GET /actuator/appconfig，用于证明服务确实读到了 Nacos 配置。
 * 只暴露非敏感配置，不包含密码与密钥。
 */
@Component
@Endpoint(id = "appconfig")
public class AppConfigEndpoint {

    private final AppSettings settings;
    private final String serviceName;

    public AppConfigEndpoint(AppSettings settings,
                             @Value("${spring.application.name}") String serviceName) {
        this.settings = settings;
        this.serviceName = serviceName;
    }

    @ReadOperation
    public Map<String, Object> config() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("service", serviceName);
        info.put("instance", System.getenv().getOrDefault("HOSTNAME", "local"));
        info.put("env", settings.getEnv());
        info.put("pageSize", settings.getDefaultPageSize());
        info.put("maxPageSize", settings.getMaxPageSize());
        info.put("maxPrice", settings.getMaxPrice());
        info.put("minCreditScore", settings.getMinCreditScore());
        return info;
    }
}
