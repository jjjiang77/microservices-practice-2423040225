package com.zjgsu.jby.service;

import com.zjgsu.jby.client.UserClient;
import feign.FeignException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.zjgsu.jby.config.AppSettings;
import com.zjgsu.jby.dto.CreateProductRequest;
import com.zjgsu.jby.dto.PageResponse;
import com.zjgsu.jby.dto.ProductResponse;
import com.zjgsu.jby.entity.Product;
import com.zjgsu.jby.entity.ProductCategory;
import com.zjgsu.jby.entity.ProductStatus;
import com.zjgsu.jby.exception.BusinessRuleException;
import com.zjgsu.jby.exception.DuplicateResourceException;
import com.zjgsu.jby.exception.ResourceNotFoundException;
import com.zjgsu.jby.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 商品业务逻辑：发布 → 审核上架 → 浏览 → 下单/下架。
 * 微服务拆分后，通过 UserClient 以 HTTP 方式跨服务获取卖家/买家信息，
 * 不再直接依赖 UserRepository（服务边界解耦）。
 */
@Service
public class ProductService {

    public static final BigDecimal MIN_PRICE = new BigDecimal("0.01");
    private static final List<ProductStatus> UNFINISHED_STATUSES =
            List.of(ProductStatus.PENDING, ProductStatus.ON_SALE, ProductStatus.RESERVED);

    private final ProductRepository productRepository;
    /** 微服务拆分：不再直接依赖 UserRepository，改用 HTTP 客户端 */
    private final UserClient userClient;
    private final String gatewaySecret;
    /** 价格上限、信用分门槛与分页参数来自 Nacos 配置，可在运行期刷新 */
    private final AppSettings settings;

    public ProductService(ProductRepository productRepository, UserClient userClient, AppSettings settings,
                          @Value("${app.security.gateway-secret}") String gatewaySecret) {
        this.productRepository = productRepository;
        this.userClient = userClient;
        this.gatewaySecret = gatewaySecret;
        this.settings = settings;
    }

    // 事务管理本次商品库写入，远程用户查询拥有独立的服务边界。
    @Transactional
    public ProductResponse publish(CreateProductRequest request) {
        // 跨服务调 user-service 查卖家
        UserClient.UserInfo seller = requireUser(request.sellerId(), "卖家");
        int creditScore = seller.creditScore();
        int minCreditScore = settings.getMinCreditScore();
        if (creditScore < minCreditScore) {
            throw new BusinessRuleException(
                    "SELLER_CREDIT_TOO_LOW",
                    "卖家信用分 " + creditScore + " 低于门槛 " + minCreditScore + "，暂不允许发布商品");
        }

        BigDecimal price = request.price();
        BigDecimal maxPrice = settings.getMaxPrice();
        if (price.compareTo(MIN_PRICE) < 0 || price.compareTo(maxPrice) > 0) {
            throw new BusinessRuleException(
                    "PRICE_OUT_OF_RANGE", "商品价格须在 " + MIN_PRICE + " ~ " + maxPrice + " 元之间，当前为 " + price);
        }

        String title = request.title().trim();
        if (productRepository.existsBySellerIdAndTitleAndStatusIn(request.sellerId(), title, UNFINISHED_STATUSES)) {
            throw new DuplicateResourceException("该卖家已存在同标题的未售出商品: " + title);
        }

        // 业务检查通过后再创建商品，保存卖家编号和发布时的昵称。
        Product product = new Product(
                title, request.description(), price, request.category(), request.conditionLevel(),
                request.sellerId(), seller.nickname());
        // JPA 将实体写入 t_product，再转换成接口返回对象。
        return ProductResponse.from(productRepository.save(product));
    }

    @Transactional(readOnly = true)
    public ProductResponse getById(Long id) {
        return ProductResponse.from(requireProduct(id));
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> search(
            ProductStatus status, ProductCategory category, Long sellerId, int page, Integer size) {
        // 未显式传入 size 时使用 Nacos 配置的默认分页大小，并限制在上限内。
        int pageSize = (size == null || size < 1) ? settings.getDefaultPageSize() : size;
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(pageSize, settings.getMaxPageSize()),
                Sort.by(Sort.Direction.DESC, "createdAt"));

        // 所有可选条件共同生效，避免 sellerId 覆盖状态与分类过滤。
        org.springframework.data.jpa.domain.Specification<Product> filters = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (sellerId != null) predicates.add(cb.equal(root.get("sellerId"), sellerId));
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (category != null) predicates.add(cb.equal(root.get("category"), category));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        Page<Product> result = productRepository.findAll(filters, pageable);
        return PageResponse.from(result.map(ProductResponse::from));
    }

    @Transactional
    public ProductResponse changeListing(Long id, long seller, boolean approve) {
        Product p = locked(id);
        if (p.getSellerId() != seller) throw new BusinessRuleException("NOT_OWNER", "只能操作自己的商品");
        requireStatus(p, approve ? ProductStatus.PENDING : ProductStatus.ON_SALE, "上架或下架");
        p.setStatus(approve ? ProductStatus.ON_SALE : ProductStatus.OFF_SHELF);
        return ProductResponse.from(p);
    }

    // 仅购买服务调用。重试同一笔订单时，已经完成的操作直接返回。
    @Transactional
    public ProductResponse purchase(Long id, long orderId, long buyerId, ProductStatus target) {
        Product p = locked(id);
        boolean same = p.getOrderId() != null && p.getOrderId() == orderId;
        if (same && p.getStatus() == target) return ProductResponse.from(p);
        if (target == ProductStatus.RESERVED) {
            requireStatus(p, ProductStatus.ON_SALE, "下单");
            if (p.getOrderId() != null && orderId <= p.getOrderId())
                throw new BusinessRuleException("STALE_ORDER", "订单已失效");
            if (p.getSellerId() == buyerId)
                throw new BusinessRuleException("SELF_PURCHASE_NOT_ALLOWED", "不能购买自己的商品");
            if (requireUser(buyerId, "买家").creditScore() < settings.getMinCreditScore())
                throw new BusinessRuleException("BUYER_CREDIT_TOO_LOW", "买家信用分不足");
            p.setOrderId(orderId);
        } else {
            requireStatus(p, ProductStatus.RESERVED, "完成或取消");
            if (!same || (target != ProductStatus.SOLD && target != ProductStatus.ON_SALE))
                throw new BusinessRuleException("INVALID_ORDER", "订单与商品不匹配");
        }
        p.setStatus(target);
        return ProductResponse.from(p);
    }

    private Product locked(Long id) {
        return productRepository.lockProduct(id)
                .orElseThrow(() -> new ResourceNotFoundException("商品不存在"));
    }

    private Product requireProduct(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("商品不存在: id=" + id));
    }

    /** 微服务拆分：通过 HTTP 调 user-service 获取用户 */
    private UserClient.UserInfo requireUser(Long id, String roleName) {
        UserClient.UserInfo user;
        try {
            user = userClient.findById(id, gatewaySecret);
        } catch (FeignException ex) {
            if (ex.status() == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "依赖资源不存在", ex);
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "user-service 调用失败", ex);
        }
        if (user == null) {
            throw new ResourceNotFoundException(roleName + "不存在: id=" + id);
        }
        return user;
    }

    private void requireStatus(Product product, ProductStatus expected, String action) {
        if (product.getStatus() != expected) {
            throw new BusinessRuleException(
                    "INVALID_STATUS_TRANSITION",
                    "商品当前状态为 " + product.getStatus() + "，无法执行" + action + "，要求状态为 " + expected);
        }
    }
}
