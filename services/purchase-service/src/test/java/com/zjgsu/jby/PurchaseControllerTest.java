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
}
