package com.silva.edu.finances.infra.config;

import com.edu.silva.common.entitlements.CachingEntitlementsClient;
import com.edu.silva.common.entitlements.EntitlementsClient;
import com.edu.silva.common.entitlements.EntitlementsClientConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Configura o cliente de entitlements do modulo common. Sem {@code INTERNAL_TOKEN}
 * (ou sem URL), o cliente responde FREE sem fazer chamadas de rede; falhas do
 * payments usam cache stale ou FREE, sem impedir o boot do servico.
 */
@Configuration
public class EntitlementsConfig {

    @Bean
    @ConditionalOnMissingBean(EntitlementsClient.class)
    public EntitlementsClient entitlementsClient(
            @Value("${finances.payments-service-url:http://localhost:8282}") String baseUrl,
            @Value("${finances.internal-token:}") String internalToken,
            @Value("${finances.entitlements.request-timeout:3s}") Duration requestTimeout,
            @Value("${finances.entitlements.cache-ttl:60s}") Duration cacheTtl,
            @Value("${finances.entitlements.stale-ttl:24h}") Duration staleTtl,
            @Value("${finances.entitlements.max-entries:10000}") int maxEntries
    ) {
        EntitlementsClientConfig config = new EntitlementsClientConfig(
                baseUrl, internalToken, requestTimeout, cacheTtl, staleTtl, maxEntries);
        return new CachingEntitlementsClient(config);
    }
}
