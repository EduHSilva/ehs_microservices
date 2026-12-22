package com.edu.silva.assistant.service;

import com.edu.silva.assistant.config.AssistantProperties;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

/**
 * Quota diária em memória (piloto). Zera no deploy; a versão persistente e a
 * guarda global de tokens estão nas pendências antes de abrir para outros usuários.
 */
@Component
public class QuotaService {

    private final int perUserDaily;
    private final int globalDaily;
    private final Map<String, Integer> perUser = new HashMap<>();
    private LocalDate day = LocalDate.now(ZoneOffset.UTC);
    private int globalUsed;

    public QuotaService(AssistantProperties properties) {
        AssistantProperties.Quota quota = properties.quota();
        this.perUserDaily = quota == null || quota.perUserDaily() <= 0 ? 60 : quota.perUserDaily();
        this.globalDaily = quota == null || quota.globalDaily() <= 0 ? 300 : quota.globalDaily();
    }

    public synchronized boolean tryAcquire(String userId) {
        rollDay();
        if (globalUsed >= globalDaily) return false;
        int used = perUser.getOrDefault(userId, 0);
        if (used >= perUserDaily) return false;
        perUser.put(userId, used + 1);
        globalUsed++;
        return true;
    }

    public synchronized void release(String userId) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (!today.equals(day)) return;
        int used = perUser.getOrDefault(userId, 0);
        if (used <= 0) return;
        if (used == 1) perUser.remove(userId);
        else perUser.put(userId, used - 1);
        if (globalUsed > 0) globalUsed--;
    }

    public synchronized int remaining(String userId) {
        rollDay();
        return Math.max(0, perUserDaily - perUser.getOrDefault(userId, 0));
    }

    private void rollDay() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (!today.equals(day)) {
            day = today;
            perUser.clear();
            globalUsed = 0;
        }
    }
}
