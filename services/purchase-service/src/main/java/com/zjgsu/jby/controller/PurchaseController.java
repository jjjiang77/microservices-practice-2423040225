package com.zjgsu.jby.controller;

import com.zjgsu.jby.service.PurchaseService;
import com.zjgsu.jby.service.PurchaseService.Order;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/purchases")
public record PurchaseController(PurchaseService purchases) {
    public record Request(long productId) {}

    // 每个接口都先核验网关，买家编号不从请求体读取。
    @ModelAttribute("user")
    public long user(@RequestHeader("X-Gateway-Secret") String key,
                     @RequestHeader("X-User-Id") long id) {
        return purchases.verify(key, id);
    }

    @PostMapping
    public Order purchase(@RequestBody Request request, @ModelAttribute("user") long user) {
        return purchases.purchase(request.productId(), user);
    }

    @GetMapping
    public List<Order> list(@ModelAttribute("user") long user, @RequestParam(defaultValue="false") boolean selling) {
        return purchases.list(user, selling);
    }

    @GetMapping("/{id}")
    public Order detail(@PathVariable long id, @ModelAttribute("user") long user) {
        return purchases.detail(id, user);
    }

    @PostMapping("/{id}/{action:confirm|cancel|retry}")
    public Order change(@PathVariable long id, @PathVariable String action, @ModelAttribute("user") long user) {
        return purchases.change(id, user, action);
    }
}
