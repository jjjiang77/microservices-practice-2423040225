package com.zjgsu.jby;

import com.zjgsu.jby.service.PurchaseService;
import com.zjgsu.jby.config.AppSettings;
import com.zjgsu.jby.client.ProductClient;
import com.zjgsu.jby.messaging.PurchaseEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PurchaseControllerTest {
    final ProductClient products = mock(ProductClient.class);
    final PurchaseEventPublisher events = mock(PurchaseEventPublisher.class);
    final PurchaseService service = new PurchaseService(products, new AppSettings("test", false), events, null, "test");

    @Test void requiresGateway() {
        assertEquals(2, service.verify("test", 2));
        assertThrows(ResponseStatusException.class, () -> service.verify("fake", 2));
    }

    @Test void disabledPurchaseHasNoSideEffects() {
        assertEquals(503, assertThrows(ResponseStatusException.class, () -> service.purchase(1, 2))
                .getStatusCode().value());
        verifyNoInteractions(products, events);
    }

    @Test void circuitRejectsSixthCallAfterFiveFailures() {
        var enabled = new PurchaseService(products, new AppSettings("test", true), events, null, "test");
        var request = feign.Request.create(feign.Request.HttpMethod.GET, "/api/products/1",
                java.util.Map.of(), (byte[]) null, null, null);
        var response = feign.Response.builder().request(request).status(503).reason("offline").build();
        when(products.get(1)).thenThrow(feign.FeignException.errorStatus("get", response));
        for (int i = 0; i < 6; i++) {
            assertEquals(503, assertThrows(ResponseStatusException.class,
                    () -> enabled.purchase(1, 2)).getStatusCode().value());
        }
        verify(products, times(5)).get(1);
        verifyNoInteractions(events);
    }
}
