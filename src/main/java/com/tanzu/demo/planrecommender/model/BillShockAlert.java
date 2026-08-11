package com.tanzu.demo.planrecommender.model;

public record BillShockAlert(
        String customerId,
        String name,
        String email,
        String phone,
        String currentPlan,
        boolean spikeDetected,
        String spikeSummary,
        String aiAnalysis,
        String error
) {
}
