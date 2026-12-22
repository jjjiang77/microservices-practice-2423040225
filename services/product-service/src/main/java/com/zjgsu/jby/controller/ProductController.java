package com.zjgsu.jby.controller;

import com.zjgsu.jby.dto.CreateProductRequest;
import com.zjgsu.jby.dto.PageResponse;
import com.zjgsu.jby.dto.ProductResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import com.zjgsu.jby.entity.ProductCategory;
import com.zjgsu.jby.entity.ProductStatus;
import com.zjgsu.jby.service.ProductService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商品接口。仅做 HTTP 输入输出，业务规则全部在 ProductService 中。
 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;

    @Value("${app.security.gateway-secret}")
    private String secret;

    private void authorize(String key) {
        if (secret.isBlank() || !secret.equals(key))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    // Spring 通过构造器注入业务对象。接口层负责参数与 HTTP 响应。
    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    /** 卖家发布商品，新商品状态为 PENDING */
    // JSON 先转换为请求对象并校验字段，创建成功后用 Location 返回详情地址。
    @PostMapping
    public ResponseEntity<ProductResponse> publish(@Valid @RequestBody CreateProductRequest request,
            @RequestHeader("X-Gateway-Secret") String key, @RequestHeader("X-User-Id") long user) {
        authorize(key);
        if (user != request.sellerId()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        ProductResponse created = productService.publish(request);
        return ResponseEntity.created(URI.create("/api/products/" + created.id())).body(created);
    }

    /** 分页浏览商品，支持 status / category / sellerId 过滤 */
    @GetMapping
    public PageResponse<ProductResponse> list(
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(required = false) ProductCategory category,
            @RequestParam(required = false) Long sellerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        return productService.search(status, category, sellerId, page, size);
    }

    /** 商品详情 */
    @GetMapping("/{id}")
    public ProductResponse getById(@PathVariable Long id, jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader("X-Product-Instance", System.getenv().getOrDefault("HOSTNAME", "local"));
        return productService.getById(id);
    }

    @PostMapping("/{id}/{action:approve|off-shelf}")
    public ProductResponse approve(@PathVariable Long id, @PathVariable String action,
            @RequestHeader("X-Gateway-Secret") String key, @RequestHeader("X-User-Id") long user) {
        authorize(key);
        return productService.changeListing(id,user,action.equals("approve"));
    }

    public record Change(long orderId, long buyerId, ProductStatus target) {}

    // 内部调用使用专用请求头，不能用浏览器传来的身份代替。
    @PostMapping("/{id}/purchase")
    public ProductResponse purchase(@PathVariable Long id, @RequestBody Change change,
            @RequestHeader("X-Order-Key") String key) {
        if (!secret.equals(key) || secret.isBlank()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return productService.purchase(id,change.orderId(),change.buyerId(),change.target());
    }
}
