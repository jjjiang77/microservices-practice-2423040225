package com.zjgsu.jby.gateway;

import java.net.ConnectException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import static org.junit.jupiter.api.Assertions.*;

class UpstreamConnectionFilterTest {
    private final UpstreamConnectionFilter filter = new UpstreamConnectionFilter();
    private final MockServerWebExchange exchange = MockServerWebExchange.from(
            MockServerHttpRequest.get("/api/products/1"));

    @Test void connectionFailureBecomesUnavailable() {
        var failure = new ConnectException("offline");
        var ex = assertThrows(ResponseStatusException.class,
                () -> filter.filter(exchange, ignored -> Mono.error(failure)).block());
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
        assertSame(failure, ex.getCause());
    }

    @Test void preservesInternalErrors() {
        var failure = new IllegalStateException();
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> filter.filter(exchange, ignored -> Mono.error(failure)).block()));
    }
}
