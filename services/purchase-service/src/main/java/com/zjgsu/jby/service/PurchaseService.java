package com.zjgsu.jby.service;

import com.zjgsu.jby.client.ProductClient;
import com.zjgsu.jby.config.AppSettings;
import com.zjgsu.jby.messaging.PurchaseEventPublisher;
import feign.FeignException;
import io.github.resilience4j.circuitbreaker.*;
import java.time.Duration;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public record PurchaseService(ProductClient products, AppSettings settings, PurchaseEventPublisher events,
                              JdbcTemplate db, @Value("${GATEWAY_INTERNAL_SECRET:}") String secret) {
    private static final CircuitBreaker PRODUCT = CircuitBreaker.of("product", CircuitBreakerConfig.custom()
            .slidingWindowSize(10).minimumNumberOfCalls(5).failureRateThreshold(60)
            .waitDurationInOpenState(Duration.ofSeconds(15)).permittedNumberOfCallsInHalfOpenState(2)
            .ignoreException(e -> e instanceof FeignException f && f.status() >= 400 && f.status() < 500)
            .build());

    public record Order(long id, long productId, long buyerId, long sellerId, String title,
                        BigDecimal price, String status, LocalDateTime createdAt, LocalDateTime updatedAt) {}
    private static final RowMapper<Order> ROW = new DataClassRowMapper<>(Order.class);
    private static final String SELECT = "SELECT * FROM t_order WHERE status <> 'FAILED' AND ";

    public long verify(String key, long user) {
        if (secret.isBlank() || !secret.equals(key) || user <= 0) throw new ResponseStatusException(FORBIDDEN);
        return user;
    }

    public List<Order> list(long user, boolean selling) {
        String owner = selling ? "seller_id" : "buyer_id";
        return db.query(SELECT + owner + "=? ORDER BY id DESC", ROW, user);
    }

    public Order detail(long id, long user) {
        return db.query(SELECT + "id=? AND (buyer_id=? OR seller_id=?)", ROW, id, user, user)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    public Order purchase(long product, long buyer) {
        if (!settings.isPurchaseEnabled()) throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        long id;
        try {
            var p = PRODUCT.executeSupplier(() -> products.get(product));
            if (p.sellerId() == buyer) throw new ResponseStatusException(CONFLICT);
            // 先提交快照。数据库唯一约束保证一个商品只有一笔进行中的订单。
            var fields = Map.of("product_id", product, "buyer_id", buyer, "seller_id", p.sellerId(),
                    "title", p.title(), "price", p.price(), "status", "CREATING");
            id = new SimpleJdbcInsert(db).withTableName("t_order").usingGeneratedKeyColumns("id")
                    .usingColumns(fields.keySet().toArray(String[]::new)).executeAndReturnKey(fields).longValue();
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(CONFLICT, "商品已有订单");
        } catch (CallNotPermittedException ex) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "商品服务暂时熔断，请稍后重试");
        } catch (FeignException ex) {
            throw new ResponseStatusException(ex.status() == 404 ? NOT_FOUND : SERVICE_UNAVAILABLE);
        }
        return change(id, buyer, "retry");
    }

    public Order change(long id, long buyer, String action) {
        Order order = detail(id, buyer);
        if (order.buyerId() != buyer) throw new ResponseStatusException(FORBIDDEN);
        // 确认和取消只能抢到其中一个。远程超时后只能重试原方向。
        String stage = order.status();
        if (!action.equals("retry")) {
            stage = action.equals("confirm") ? "CONFIRMING" : "CANCELLING";
            if (!move(id, "PENDING_HANDOVER", stage)) throw new ResponseStatusException(CONFLICT);
        }
        String target, result;
        switch (stage) {
            case "CREATING" -> { target = "RESERVED"; result = "PENDING_HANDOVER"; }
            case "CONFIRMING" -> { target = "SOLD"; result = "COMPLETED"; }
            case "CANCELLING" -> { target = "ON_SALE"; result = "CANCELLED"; }
            default -> throw new ResponseStatusException(CONFLICT);
        }
        try {
            PRODUCT.executeRunnable(() -> products.purchase(order.productId(), new ProductClient.Change(id, buyer, target), secret));
        } catch (CallNotPermittedException ex) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "商品服务暂时熔断，请稍后重试");
        } catch (FeignException ex) {
            if (stage.equals("CREATING") && Set.of(400,404,409,422).contains(ex.status())) {
                move(id, stage, "FAILED");
                throw new ResponseStatusException(CONFLICT);
            }
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "请在订单详情重试");
        }
        events.complete(order, stage, result);
        return detail(id, buyer);
    }

    private boolean move(long id, String from, String to) {
        return db.update("UPDATE t_order SET status=? WHERE id=? AND status=?", to, id, from) == 1;
    }
}
