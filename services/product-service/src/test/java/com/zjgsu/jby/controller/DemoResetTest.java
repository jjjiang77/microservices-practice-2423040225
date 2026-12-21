package com.zjgsu.jby.controller;

import com.zjgsu.jby.entity.*;
import com.zjgsu.jby.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"demo.reset.enabled=true", "demo.reset.buyer=39",
        "demo.reset.seller=38", "demo.reset.ids=63,64,65,66,67", "app.security.gateway-secret=test"})
@ActiveProfiles("test")
@Transactional
class DemoResetTest {
    @Autowired ProductRepository products;
    @Autowired DemoResetController endpoint;

    private Long item(long seller, ProductStatus status) {
        Product p = new Product("演示商品", "", BigDecimal.TEN, ProductCategory.TEXTBOOK,
                ProductCondition.GOOD, seller, "测试");
        p.setStatus(status);
        return products.saveAndFlush(p).getId();
    }

    @Test void restrictResetToSelectedSoldItems() {
        var round = new DemoResetController.Round(38);
        assertEquals(403, endpoint.resetDemo("wrong",39,round).getStatusCode().value());
        assertEquals(403, endpoint.resetDemo("test",40,round).getStatusCode().value());
        assertEquals(403, endpoint.resetDemo("test",39,new DemoResetController.Round(36)).getStatusCode().value());
        assertEquals(200, endpoint.resetDemo("test",39,round).getStatusCode().value());
        Long sold=item(38,ProductStatus.SOLD), pending=item(38,ProductStatus.PENDING);
        Long other=item(36,ProductStatus.SOLD), outside=item(38,ProductStatus.SOLD);
        var controller=new DemoResetController(products,"test",39,List.of(38L,40L),List.of(sold,pending,other));
        controller.resetDemo("test",39,round);
        assertEquals(ProductStatus.ON_SALE,products.findById(sold).orElseThrow().getStatus());
        assertEquals(ProductStatus.PENDING,products.findById(pending).orElseThrow().getStatus());
        assertEquals(ProductStatus.SOLD,products.findById(other).orElseThrow().getStatus());
        assertEquals(ProductStatus.SOLD,products.findById(outside).orElseThrow().getStatus());
        assertEquals(java.util.Map.of("restored",0,"sellerId",38L),controller.resetDemo("test",39,round).getBody());
    }
}
