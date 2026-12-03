package com.zjgsu.jby.notification.controller;

import com.zjgsu.jby.notification.store.NotificationStore;
import java.util.List;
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

    public NotificationController(NotificationStore store) {
        this.store = store;
    }

    @GetMapping("/{userId}")
    public List<Map<String, Object>> byUser(@PathVariable Long userId) {
        return store.forUser(userId);
    }

    @GetMapping
    public List<Map<String, Object>> all() {
        return store.all();
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        List<Map<String, Object>> all = store.all();
        return Map.of("total", all.size(), "eventTypes", List.of("PURCHASE_COMPLETED"));
    }
}
