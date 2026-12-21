package com.zjgsu.jby.controller;

import com.zjgsu.jby.entity.ProductStatus;
import com.zjgsu.jby.repository.ProductRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

// 只在本机演示配置开启时注册，和正常的交易流程隔离。
@RestController
@ConditionalOnProperty(name = "demo.reset.enabled", havingValue = "true")
public class DemoResetController {
    private final ProductRepository products;
    private final String gatewaySecret;
    private final long buyer;
    private final List<Long> sellers;
    private final List<Long> ids;

    public DemoResetController(ProductRepository products,
            @Value("${app.security.gateway-secret}") String gatewaySecret,
            @Value("${demo.reset.buyer}") long buyer, @Value("${demo.reset.seller}") List<Long> sellers,
            @Value("${demo.reset.ids}") List<Long> ids) {
        this.products = products;
        this.gatewaySecret = gatewaySecret;
        this.buyer = buyer;
        this.sellers = sellers;
        this.ids = ids;
    }

    @PostMapping("/api/products/demo/reset")
    @Transactional
    public ResponseEntity<?> resetDemo(@RequestHeader("X-Gateway-Secret") String secret,
                                      @RequestHeader("X-User-Id") long userId,
                                      @RequestBody Round round) {
        // 用户身份由网关注入。请求里的卖家编号只用于核对当前轮次。
        if (gatewaySecret.isBlank() || !gatewaySecret.equals(secret) || userId != buyer
                || buyer <= 0 || round.sellerId() <= 0 || !sellers.contains(round.sellerId())) {
            return ResponseEntity.status(403).body(Map.of("message", "只允许指定演示账号重置固定轮次"));
        }
        int changed = products.resetSold(ids, round.sellerId(), ProductStatus.SOLD, ProductStatus.ON_SALE,
                                        LocalDateTime.now());
        return ResponseEntity.ok(Map.of("restored", changed, "sellerId", round.sellerId()));
    }

    public record Round(long sellerId) {}
}
