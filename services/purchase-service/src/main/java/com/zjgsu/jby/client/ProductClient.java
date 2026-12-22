package com.zjgsu.jby.client;

import java.math.BigDecimal;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "product-service")
public interface ProductClient {
    record Product(long sellerId, String title, BigDecimal price) {}
    record Change(long orderId, long buyerId, String target) {}

    @GetMapping("/api/products/{id}")
    Product get(@PathVariable("id") long id);

    @PostMapping("/api/products/{id}/purchase")
    void purchase(@PathVariable("id") long id, @RequestBody Change change,
                  @RequestHeader("X-Order-Key") String key);
}
