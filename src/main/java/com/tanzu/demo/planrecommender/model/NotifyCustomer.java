package com.tanzu.demo.planrecommender.model;

public record NotifyCustomer(
        String customerId,
        String name,
        String email,
        String phone,
        String currentPlan,
        String spikeSummary,
        String recommendation
) {
}
