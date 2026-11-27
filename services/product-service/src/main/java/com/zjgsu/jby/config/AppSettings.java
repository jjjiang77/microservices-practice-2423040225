package com.zjgsu.jby.config;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

/**
 * 商品服务的运行期配置，来源为 Nacos Config。
 *
 * <p>价格上限、信用分门槛、分页参数原本是代码常量，现改为配置项；
 * {@code @RefreshScope} 支持运行期刷新，无需重新打包。</p>
 */
@Component
@RefreshScope
public class AppSettings {

    private final String env;
    private final int defaultPageSize;
    private final int maxPageSize;
    private final BigDecimal maxPrice;
    private final int minCreditScore;

    public AppSettings(
            @Value("${shangxiaotao.env:dev}") String env,
            @Value("${shangxiaotao.product.page-size:10}") int defaultPageSize,
            @Value("${shangxiaotao.product.max-page-size:50}") int maxPageSize,
            @Value("${shangxiaotao.product.max-price:2000.00}") BigDecimal maxPrice,
            @Value("${shangxiaotao.product.min-credit-score:60}") int minCreditScore) {
        this.env = env;
        this.defaultPageSize = defaultPageSize;
        this.maxPageSize = maxPageSize;
        this.maxPrice = maxPrice;
        this.minCreditScore = minCreditScore;
    }

    public String getEnv() {
        return env;
    }

    public int getDefaultPageSize() {
        return defaultPageSize;
    }

    public int getMaxPageSize() {
        return maxPageSize;
    }

    public BigDecimal getMaxPrice() {
        return maxPrice;
    }

    public int getMinCreditScore() {
        return minCreditScore;
    }
}
