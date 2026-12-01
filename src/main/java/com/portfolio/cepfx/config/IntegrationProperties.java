package com.portfolio.cepfx.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "integrations")
public record IntegrationProperties(
        Endpoint cep,
        Endpoint fx,
        HttpSettings http,
        RetrySettings retry,
        CacheSettings cache
) {
    public record Endpoint(String baseUrl) {
    }

    public record HttpSettings(int connectTimeoutMs, int readTimeoutMs) {
    }

    public record RetrySettings(int maxAttempts, long backoffMs) {
    }

    public record CacheSettings(long cepTtlSeconds, long fxTtlSeconds, long maxSize) {
    }
}
