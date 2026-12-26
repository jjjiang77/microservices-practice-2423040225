package com.zjgsu.jby.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

// 由 OpenFeign 按服务名调用 user-service；Nacos 提供实例，LoadBalancer 选择实例。
@FeignClient(name = "user-service")
public interface UserClient {
    @GetMapping("/api/users/{id}")
    UserInfo findById(@PathVariable("id") Long id,
                      @RequestHeader("X-Gateway-Secret") String key);

    // 只读取交易所需字段，用户服务仍负责保管完整资料。
    @JsonIgnoreProperties(ignoreUnknown = true)
    record UserInfo(Long id, String nickname, int creditScore) {}
}
