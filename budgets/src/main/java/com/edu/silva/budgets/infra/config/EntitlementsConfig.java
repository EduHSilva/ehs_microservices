package com.edu.silva.budgets.infra.config;

import com.edu.silva.common.entitlements.CachingEntitlementsClient;
import com.edu.silva.common.entitlements.EntitlementsClient;
import com.edu.silva.common.entitlements.EntitlementsClientConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Cliente de entitlements do modulo common. Sem INTERNAL_TOKEN (ou sem URL),
 * responde FREE sem chamadas de rede; falhas do payments usam cache stale ou
 * FREE, sem impedir o boot do servico.
 */
@Configuration
public class EntitlementsConfig {

    @Bean
    @ConditionalOnMissingBean(EntitlementsClient.class)
    public EntitlementsClient entitlementsClient(
            @Value("${budgets.payments-service-url:http://localhost:8282}") String baseUrl,
            @Value("${budgets.internal-token:}") String internalToken,
            @Value("${budgets.entitlements.request-timeout:3s}") Duration requestTimeout,
            @Value("${budgets.entitlements.cache-ttl:60s}") Duration cacheTtl,
            @Value("${budgets.entitlements.stale-ttl:24h}") Duration staleTtl,
            @Value("${budgets.entitlements.max-entries:10000}") int maxEntries
    ) {
        EntitlementsClientConfig config = new EntitlementsClientConfig(
                baseUrl, internalToken, requestTimeout, cacheTtl, staleTtl, maxEntries);
        return new CachingEntitlementsClient(config);
    }
}
