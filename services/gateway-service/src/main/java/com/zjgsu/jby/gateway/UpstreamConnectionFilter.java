package com.zjgsu.jby.gateway;

import java.net.ConnectException;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class UpstreamConnectionFilter implements GlobalFilter {
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        // 仅转换建立连接时的异常，保留上游已返回的 HTTP 状态，不重放写请求。
        return chain.filter(exchange).onErrorMap(ConnectException.class,
                cause -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "下游服务暂时无法连接", cause));
    }
}
