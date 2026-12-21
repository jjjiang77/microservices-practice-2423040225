package com.zjgsu.jby;

import com.zjgsu.jby.controller.PurchaseController;
import com.zjgsu.jby.service.PurchaseService;
import com.zjgsu.jby.config.AppSettings;
import com.zjgsu.jby.messaging.PurchaseEventPublisher;
import feign.FeignException;
import feign.Request;
import feign.Response;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class PurchaseControllerTest {
    private final PurchaseController.Request request = new PurchaseController.Request(1L, 2L);
    /** 测试固定开启购买开关，与 Nacos 默认配置一致 */
    private final AppSettings settings = new AppSettings("test", true);
    private final PurchaseEventPublisher events = mock(PurchaseEventPublisher.class);

    @Test
    void returnsProductResponse() {
        var controller = new PurchaseController(
                new PurchaseService((id, buyer) -> ResponseEntity.ok(Map.of("status", "SOLD")), settings, events));
        assertEquals("SOLD", controller.purchase(request).getBody().get("status"));
        verify(events).publishPurchaseCompleted(1L, 2L, Map.of("status", "SOLD"));
    }

    @Test
    void notificationFailureDoesNotUndoPurchase() {
        doThrow(new IllegalStateException("broker offline")).when(events)
                .publishPurchaseCompleted(anyLong(), anyLong(), anyMap());
        var service = new PurchaseService((id, buyer) ->
                ResponseEntity.ok(Map.of("status", "SOLD")), settings, events);
        assertEquals("SOLD", service.purchase(1L, 2L).getBody().get("status"));
    }

    @Test
    void mapsDownstreamFailureTo503() {
        var downstream = Request.create(Request.HttpMethod.POST,
                "http://product-service/api/products/1/purchase", Map.of(), null, null, null);
        var failure = FeignException.errorStatus("purchase", Response.builder()
                .status(503).reason("Unavailable").request(downstream).build());
        var controller = new PurchaseController(
                new PurchaseService((id, buyer) -> { throw failure; }, settings, events));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                assertThrows(ResponseStatusException.class, () -> controller.purchase(request)).getStatusCode());
        verifyNoInteractions(events);
    }
}
