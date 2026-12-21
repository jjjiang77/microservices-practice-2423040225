package com.zjgsu.jby.service;

import com.zjgsu.jby.client.ProductClient;
import com.zjgsu.jby.config.AppSettings;
import com.zjgsu.jby.messaging.PurchaseEventPublisher;
import feign.FeignException;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * 购买业务：通过 OpenFeign 调用商品服务完成跨服务购买，并把远程错误映射为清晰的 HTTP 状态。
 * 购买成功后发布 purchase.completed 事件，通知下游异步处理。
 */
@Service
public class PurchaseService {

    private static final Logger log = LoggerFactory.getLogger(PurchaseService.class);

    private final ProductClient products;
    private final AppSettings settings;
    private final PurchaseEventPublisher events;

    public PurchaseService(ProductClient products, AppSettings settings, PurchaseEventPublisher events) {
        this.products = products;
        this.settings = settings;
        this.events = events;
    }

    public ResponseEntity<Map<String, Object>> purchase(Long productId, Long buyerId) {
        // 业务开关来自 Nacos 配置，修改后无需重启即可生效。
        if (!settings.isPurchaseEnabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "购买功能已通过配置中心关闭");
        }
        // 先等商品服务确认成交，再通知买家。远程失败时不会发出通知。
        var response = buyProduct(productId, buyerId);
        var product = response.getBody();
        if (response.getStatusCode().is2xxSuccessful() && product != null) {
            notifyBuyer(productId, buyerId, product);
        }
        return ResponseEntity.status(response.getStatusCode()).body(product);
    }

    private ResponseEntity<Map<String, Object>> buyProduct(Long productId, Long buyerId) {
        try {
            return products.purchase(productId, new ProductClient.Buyer(buyerId));
        } catch (FeignException.NotFound ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "商品或买家不存在", ex);
        } catch (FeignException ex) {
            if (ex.status() >= 400 && ex.status() < 500) {
                throw new ResponseStatusException(HttpStatusCode.valueOf(ex.status()), "购买请求被拒绝", ex);
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "商品服务调用失败，请先查询购买结果", ex);
        }
    }

    private void notifyBuyer(Long productId, Long buyerId, Map<String, Object> product) {
        try {
            events.publishPurchaseCompleted(productId, buyerId, product);
        } catch (RuntimeException ex) {
            // 商品库已提交。通知失败只记日志，不能让买家误以为需要重新购买。
            log.error("购买通知发送失败 productId={}, buyerId={}", productId, buyerId, ex);
        }
    }
}
