package com.tanzu.demo.planrecommender.model;

public record Plan(
        String name,
        int priceInr,
        int validityDays,
        double dataGbPerDay,
        boolean unlimitedVoice,
        int smsPerDay,
        boolean roamingIncluded,
        String ottPerks
) {
    public String describe() {
        return "%s: ₹%d for %d days, %.1fGB/day data, %s voice, %d SMS/day, roaming %s, perks: %s".formatted(
                name, priceInr, validityDays, dataGbPerDay,
                unlimitedVoice ? "unlimited" : "limited",
                smsPerDay,
                roamingIncluded ? "included" : "not included",
                ottPerks);
    }
}
