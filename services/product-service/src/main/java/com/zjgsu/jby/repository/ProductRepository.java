package com.zjgsu.jby.repository;

import com.zjgsu.jby.entity.Product;
import com.zjgsu.jby.entity.ProductStatus;
import java.util.Collection;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 商品数据访问层。支持按状态、分类、卖家分页查询，以及重复标题校验。
 */
public interface ProductRepository extends JpaRepository<Product, Long>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<Product> {

    // 两个副本锁定同一行，事务结束后另一个请求才能检查最新状态。
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    java.util.Optional<Product> lockProduct(@Param("id") Long id);

    /** 判断某卖家是否已存在处于指定状态的同标题商品，用于重复发布校验 */
    boolean existsBySellerIdAndTitleAndStatusIn(Long sellerId, String title, Collection<ProductStatus> statuses);
}
