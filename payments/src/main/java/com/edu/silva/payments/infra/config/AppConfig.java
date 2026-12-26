package com.edu.silva.payments.infra.config;

import com.edu.silva.payments.domain.enums.PlanCode;
import com.edu.silva.payments.domain.enums.SubscriptionCycle;
import com.edu.silva.payments.infra.connect.ConnectSettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;

@Configuration
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public SubscriptionSettings subscriptionSettings(
            @Value("${payments.grace-days:1}") int graceDays,
            @Value("${payments.trial-days:3}") int trialDays,
            @Value("${payments.site-base-url:http://localhost}") String siteBaseUrl,
            @Value("${payments.checkout-success-url:}") String checkoutSuccessUrl,
            @Value("${payments.checkout-cancel-url:}") String checkoutCancelUrl,
            @Value("${payments.portal-return-url:}") String portalReturnUrl,
            @Value("${stripe.price.finances.monthly:}") String financesMonthly,
            @Value("${stripe.price.finances.quarterly:}") String financesQuarterly,
            @Value("${stripe.price.finances.yearly:}") String financesYearly,
            @Value("${stripe.price.budgets.monthly:}") String budgetsMonthly,
            @Value("${stripe.price.budgets.quarterly:}") String budgetsQuarterly,
            @Value("${stripe.price.budgets.yearly:}") String budgetsYearly,
            @Value("${stripe.price.fitness.monthly:}") String fitnessMonthly,
            @Value("${stripe.price.fitness.quarterly:}") String fitnessQuarterly,
            @Value("${stripe.price.fitness.yearly:}") String fitnessYearly,
            @Value("${stripe.price.all.monthly:}") String allMonthly,
            @Value("${stripe.price.all.quarterly:}") String allQuarterly,
            @Value("${stripe.price.all.yearly:}") String allYearly
    ) {
        Map<PlanCode, Map<SubscriptionCycle, String>> prices = new EnumMap<>(PlanCode.class);
        prices.put(PlanCode.FINANCES, cycles(financesMonthly, financesQuarterly, financesYearly));
        prices.put(PlanCode.BUDGETS, cycles(budgetsMonthly, budgetsQuarterly, budgetsYearly));
        prices.put(PlanCode.FITNESS, cycles(fitnessMonthly, fitnessQuarterly, fitnessYearly));
        prices.put(PlanCode.ALL, cycles(allMonthly, allQuarterly, allYearly));
        return new SubscriptionSettings(
                graceDays,
                trialDays,
                siteBaseUrl,
                checkoutSuccessUrl,
                checkoutCancelUrl,
                portalReturnUrl,
                prices
        );
    }

    @Bean
    public ConnectSettings connectSettings(
            @Value("${payments.connect.country:BR}") String country,
            @Value("${payments.site-base-url:http://localhost}") String siteBaseUrl,
            @Value("${payments.connect.refresh-url:}") String refreshUrl,
            @Value("${payments.connect.return-url:}") String returnUrl,
            @Value("${payments.connect.fee-percent:3.99}") BigDecimal feePercent,
            @Value("${payments.connect.fee-fixed-cents:39}") long feeFixedCents
    ) {
        return new ConnectSettings(country, siteBaseUrl, refreshUrl, returnUrl, feePercent, feeFixedCents);
    }

    private Map<SubscriptionCycle, String> cycles(String monthly, String quarterly, String yearly) {
        Map<SubscriptionCycle, String> map = new EnumMap<>(SubscriptionCycle.class);
        map.put(SubscriptionCycle.MONTHLY, monthly);
        map.put(SubscriptionCycle.QUARTERLY, quarterly);
        map.put(SubscriptionCycle.YEARLY, yearly);
        return map;
    }
}
