package com.zjgsu.jby.service;

import com.zjgsu.jby.client.UserClient;
import com.zjgsu.jby.config.AppSettings;
import com.zjgsu.jby.dto.CreateProductRequest;
import com.zjgsu.jby.entity.Product;
import com.zjgsu.jby.entity.ProductCategory;
import com.zjgsu.jby.entity.ProductCondition;
import com.zjgsu.jby.repository.ProductRepository;
import feign.Client;
import feign.Feign;
import feign.Request;
import feign.Response;
import feign.Retryer;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserClientTest {
    private final ProductRepository repository = mock(ProductRepository.class);
    private final AppSettings settings = new AppSettings("test", 10, 50, new BigDecimal("2000"), 60);
    private final CreateProductRequest product = new CreateProductRequest(
        "键盘", "", BigDecimal.TEN, ProductCategory.TEXTBOOK, ProductCondition.GOOD, 1L);

    private ProductService service(Client http) {
        UserClient user = Feign.builder()
            .contract(new SpringMvcContract())
            .retryer(Retryer.NEVER_RETRY)
            .client(http)
            .decoder((response, type) -> new UserClient.UserInfo(1L, "卖家", 80))
            .target(UserClient.class, "http://user-service");
        return new ProductService(repository, user, settings, "test-gateway-secret");
    }

    private Response response(Request request, int status) {
        return Response.builder().request(request).status(status).reason("test").headers(java.util.Map.of()).build();
    }

    @Test
    void publishUsesFeignGetWithInternalHeader() {
        AtomicReference<Request> sent = new AtomicReference<>();
        when(repository.save(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        var result = service((request, options) -> {
            sent.set(request);
            return response(request, 200);
        }).publish(product);
        assertThat(sent.get().httpMethod()).isEqualTo(Request.HttpMethod.GET);
        assertThat(sent.get().url()).isEqualTo("http://user-service/api/users/1");
        assertThat(sent.get().headers()).containsKey("X-Gateway-Secret");
        assertThat(sent.get().headers().get("X-Gateway-Secret")).containsExactly("test-gateway-secret");
        assertThat(result.sellerNickname()).isEqualTo("卖家");
        assertThat(result.status()).isEqualTo("PENDING");
    }

    @Test
    void missingUserReturns404WithoutSaving() {
        assertThatThrownBy(() -> service((request, options) -> response(request, 404)).publish(product))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(repository, never()).save(any());
    }

    @Test
    void noInstanceReturns503WithoutSaving() {
        assertThatThrownBy(() -> service((request, options) -> response(request, 503)).publish(product))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(repository, never()).save(any());
    }

    @Test
    void connectionFailureReturns503WithoutSaving() {
        assertThatThrownBy(() -> service((request, options) -> {
            throw new IOException("connection failed");
        }).publish(product)).isInstanceOfSatisfying(ResponseStatusException.class,
            ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(repository, never()).save(any());
    }
}
