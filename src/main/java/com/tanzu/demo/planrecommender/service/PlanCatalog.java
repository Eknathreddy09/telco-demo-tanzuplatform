package com.tanzu.demo.planrecommender.service;

import com.tanzu.demo.planrecommender.model.Plan;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sample telco plan catalog for demo purposes only — not a real operator's live pricing.
 */
@Component
public class PlanCatalog {

    private final List<Plan> plans = List.of(
            new Plan("Smart Saver", 199, 28, 1, true, 100, false, "None"),
            new Plan("Value Combo", 299, 28, 1, true, 100, false, "Basic OTT (news + music)"),
            new Plan("Everyday Data", 399, 28, 2, true, 100, false, "1 OTT app subscription"),
            new Plan("Streamer Pro", 599, 28, 3, true, 100, true, "2 OTT app subscriptions (video + music)"),
            new Plan("Family Unlimited", 899, 56, 2.5, true, 100, true, "3 OTT app subscriptions + cloud storage"),
            new Plan("Frequent Flyer Roam", 999, 28, 2, true, 100, true, "International roaming pack + 1 OTT app"),
            new Plan("Annual Value", 2399, 365, 1.5, true, 100, false, "1 OTT app subscription"),
            new Plan("Data Max", 799, 28, 4, true, 100, false, "2 OTT app subscriptions")
    );

    public List<Plan> all() {
        return plans;
    }

    public String describeAll() {
        StringBuilder sb = new StringBuilder();
        for (Plan p : plans) {
            sb.append("- ").append(p.describe()).append('\n');
        }
        return sb.toString();
    }
}
