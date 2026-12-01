package com.portfolio.cepfx.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

@Configuration
public class IntegrationConfig {

    @Bean
    public RestClient cepRestClient(IntegrationProperties props) {
        return buildRestClient(props.cep().baseUrl(), props.http());
    }

    @Bean
    public RestClient fxRestClient(IntegrationProperties props) {
        return buildRestClient(props.fx().baseUrl(), props.http());
    }

    @Bean
    public CacheManager cacheManager(IntegrationProperties props) {
        CaffeineCache cepCache = new CaffeineCache(
                "cep",
                Caffeine.newBuilder()
                        .expireAfterWrite(Duration.ofSeconds(props.cache().cepTtlSeconds()))
                        .maximumSize(props.cache().maxSize())
                        .build()
        );
        CaffeineCache fxCache = new CaffeineCache(
                "fx",
                Caffeine.newBuilder()
                        .expireAfterWrite(Duration.ofSeconds(props.cache().fxTtlSeconds()))
                        .maximumSize(props.cache().maxSize())
                        .build()
        );
        SimpleCacheManager manager = new SimpleCacheManager();
        manager.setCaches(List.of(cepCache, fxCache));
        return manager;
    }

    private RestClient buildRestClient(String baseUrl, IntegrationProperties.HttpSettings http) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(http.connectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(http.readTimeoutMs()));
        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}
