package com.edu.silva.payments.services;

import com.edu.silva.payments.domain.entities.Plan;
import com.edu.silva.payments.repositories.PlanRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Garante o catálogo base de planos no banco (também em testes/H2, onde o Flyway
 * está desligado). Preços e direitos são fixos da spec; o trial padrão global pode
 * ser ajustado por {@code PAYMENTS_TRIAL_DAYS}. Os {@code stripe_price_id} NÃO ficam
 * no banco: vêm de config/env para permitir trocar entre Stripe test/live sem
 * migração.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlanCatalogSeeder implements ApplicationRunner {

    private final PlanRepository planRepository;

    @Value("${payments.trial-days:3}")
    private int trialDays;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seed("FINANCES", "Finanças",
                "Finanças pago: contas e cartões ilimitados, convites, transferências e importação de extrato.",
                2000L, 5700L, 21600L, "FINANCES", 1);
        seed("BUDGETS", "Orçamentos",
                "Orçamentos pago com Finanças pago incluído (combo).",
                3000L, 8550L, 32400L, "FINANCES,BUDGETS", 2);
        seed("FITNESS", "Fitness",
                "Fitness profissional completo: alunos e biblioteca de modelos ilimitados.",
                5000L, 14250L, 54000L, "FITNESS", 3);
        seed("ALL", "Tudo",
                "Finanças pago, Orçamentos pago e Fitness completo (Estudos fora).",
                6000L, 17100L, 64800L, "FINANCES,BUDGETS,FITNESS", 4);
    }

    private void seed(String code, String name, String description,
                      long monthly, long quarterly, long yearly,
                      String entitledApps, int sortOrder) {
        Plan plan = planRepository.findById(code).orElseGet(Plan::new);
        plan.setCode(code);
        plan.setName(name);
        plan.setDescription(description);
        plan.setPriceMonthlyCents(monthly);
        plan.setPriceQuarterlyCents(quarterly);
        plan.setPriceYearlyCents(yearly);
        plan.setTrialDays(Math.max(0, trialDays));
        plan.setEntitledApps(entitledApps);
        plan.setActive(true);
        plan.setSortOrder(sortOrder);
        planRepository.save(plan);
    }
}
