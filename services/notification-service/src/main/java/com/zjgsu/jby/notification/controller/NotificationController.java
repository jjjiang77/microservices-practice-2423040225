package com.zjgsu.jby.notification.controller;

import com.zjgsu.jby.notification.store.NotificationStore;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通知查询接口，用于验证异步消费结果。
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationStore store;

    private final String gatewaySecret;

    public NotificationController(NotificationStore store,
                                  @Value("${GATEWAY_INTERNAL_SECRET}") String gatewaySecret) {
        this.gatewaySecret = gatewaySecret;
        this.store = store;
    }

    @ModelAttribute
    public void requireGateway(@RequestHeader(value = "X-Gateway-Secret", defaultValue = "") String secret) {
        if (gatewaySecret.isBlank() || !gatewaySecret.equals(secret)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private void requireAdmin(String role) {
        if (!"ADMIN".equals(role)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    @GetMapping("/{userId}")
    public List<Map<String, Object>> byUser(@PathVariable Long userId,
            @RequestHeader(value = "X-User-Id", defaultValue = "") String currentUser) {
        if (!userId.toString().equals(currentUser)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return store.forUser(userId);
    }

    @GetMapping
    public List<Map<String, Object>> all(@RequestHeader(value = "X-User-Role", defaultValue = "") String role) {
        requireAdmin(role);
        return store.all();
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestHeader(value = "X-User-Role", defaultValue = "") String role) {
        requireAdmin(role);
        List<Map<String, Object>> all = store.all();
        return Map.of("total", all.size(), "eventTypes", all.stream().map(row -> row.get("type")).distinct().toList());
    }
}
