package com.zjgsu.jby.notification.store;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;

/**
 * 通知存储。演示用内存实现，重启后清空；生产环境应落库。
 */
@Component
public class NotificationStore {

    private static final int MAX_PER_USER = 100;

    private final Map<Long, CopyOnWriteArrayList<Map<String, Object>>> byUser = new ConcurrentHashMap<>();

    public void add(Long userId, Map<String, Object> notification) {
        CopyOnWriteArrayList<Map<String, Object>> list =
                byUser.computeIfAbsent(userId, key -> new CopyOnWriteArrayList<>());
        list.add(0, notification);
        while (list.size() > MAX_PER_USER) {
            list.remove(list.size() - 1);
        }
    }

    public List<Map<String, Object>> forUser(Long userId) {
        return List.copyOf(byUser.getOrDefault(userId, new CopyOnWriteArrayList<>()));
    }

    public List<Map<String, Object>> all() {
        List<Map<String, Object>> result = new ArrayList<>();
        byUser.values().forEach(result::addAll);
        return result;
    }
}
