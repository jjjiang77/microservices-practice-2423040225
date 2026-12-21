package com.zjgsu.jby.service;

import com.zjgsu.jby.client.UserClient;
import java.util.List;
import com.zjgsu.jby.client.UserClient.UserInfo;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class UserClientTest {
    private final DiscoveryClient discovery = mock(DiscoveryClient.class);
    private final RestTemplate rest = mock(RestTemplate.class);
    private final UserClient client = new UserClient(rest, discovery, "test-gateway-secret");

    private void stubUser(String url, UserInfo body) {
        when(rest.exchange(eq(url), eq(HttpMethod.GET), any(HttpEntity.class), eq(UserInfo.class)))
            .thenReturn(new ResponseEntity<>(body, HttpStatus.OK));
    }

    @Test
    void emptyInstancesReturn503WithoutHttp() {
        when(discovery.getInstances("user-service")).thenReturn(List.of());
        assertThatThrownBy(() -> client.findById(1L))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verifyNoInteractions(rest);
    }

    @Test
    void resolvesAgainForEveryOperationAndUsesDiscoveredUri() {
        when(discovery.getInstances("user-service")).thenReturn(
            List.of(new DefaultServiceInstance("a", "user-service", "10.0.0.2", 8081, false)),
            List.of(new DefaultServiceInstance("b", "user-service", "10.0.0.3", 8081, false)));
        stubUser("http://10.0.0.2:8081/api/users/1", new UserInfo(1L, "买家", 80));
        stubUser("http://10.0.0.3:8081/api/users/1", new UserInfo(1L, "买家", 80));
        assertThat(client.findById(1L)).extracting(UserInfo::id).isEqualTo(1L);
        assertThat(client.findById(1L)).extracting(UserInfo::id).isEqualTo(1L);
        verify(discovery, times(2)).getInstances("user-service");
        verify(rest).exchange(eq("http://10.0.0.3:8081/api/users/1"), eq(HttpMethod.GET),
            any(HttpEntity.class), eq(UserInfo.class));
    }

    @Test
    void staleAddressFailureReturns503() {
        when(discovery.getInstances("user-service")).thenReturn(
            List.of(new DefaultServiceInstance("a", "user-service", "10.0.0.2", 8081, false)));
        when(rest.exchange(anyString(), eq(HttpMethod.GET), any(HttpEntity.class), eq(UserInfo.class)))
            .thenThrow(new ResourceAccessException("connection failed"));
        assertThatThrownBy(() -> client.findById(1L))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
