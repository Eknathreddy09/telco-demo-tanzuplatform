package com.tanzu.demo.planrecommender.model;

public class CustomerUsageRecord {

    private final String customerId;
    private final String name;
    private final String email;
    private final String phone;
    private final String currentPlan;
    private final double avgDataGbPerMonth;
    private final int avgVoiceMinutesPerMonth;
    private final int avgSmsPerMonth;
    private final double currentMonthDataGb;
    private final int currentMonthVoiceMinutes;
    private final int currentMonthSms;
    private final boolean roamingNeeded;
    private final Integer monthlyBudgetInr;

    public CustomerUsageRecord(String customerId, String name, String email, String phone, String currentPlan,
                                double avgDataGbPerMonth, int avgVoiceMinutesPerMonth, int avgSmsPerMonth,
                                double currentMonthDataGb, int currentMonthVoiceMinutes, int currentMonthSms,
                                boolean roamingNeeded, Integer monthlyBudgetInr) {
        this.customerId = customerId;
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.currentPlan = currentPlan;
        this.avgDataGbPerMonth = avgDataGbPerMonth;
        this.avgVoiceMinutesPerMonth = avgVoiceMinutesPerMonth;
        this.avgSmsPerMonth = avgSmsPerMonth;
        this.currentMonthDataGb = currentMonthDataGb;
        this.currentMonthVoiceMinutes = currentMonthVoiceMinutes;
        this.currentMonthSms = currentMonthSms;
        this.roamingNeeded = roamingNeeded;
        this.monthlyBudgetInr = monthlyBudgetInr;
    }

    /** Spike ratio (current / average) for the metric that has moved the most, or 1.0 if none moved up. */
    public double maxSpikeRatio() {
        double dataRatio = ratio(currentMonthDataGb, avgDataGbPerMonth);
        double voiceRatio = ratio(currentMonthVoiceMinutes, avgVoiceMinutesPerMonth);
        double smsRatio = ratio(currentMonthSms, avgSmsPerMonth);
        return Math.max(dataRatio, Math.max(voiceRatio, smsRatio));
    }

    private double ratio(double current, double avg) {
        if (avg <= 0) {
            return current > 0 ? Double.MAX_VALUE : 1.0;
        }
        return current / avg;
    }

    public String customerId() { return customerId; }
    public String name() { return name; }
    public String email() { return email; }
    public String phone() { return phone; }
    public String currentPlan() { return currentPlan; }
    public double avgDataGbPerMonth() { return avgDataGbPerMonth; }
    public int avgVoiceMinutesPerMonth() { return avgVoiceMinutesPerMonth; }
    public int avgSmsPerMonth() { return avgSmsPerMonth; }
    public double currentMonthDataGb() { return currentMonthDataGb; }
    public int currentMonthVoiceMinutes() { return currentMonthVoiceMinutes; }
    public int currentMonthSms() { return currentMonthSms; }
    public boolean roamingNeeded() { return roamingNeeded; }
    public Integer monthlyBudgetInr() { return monthlyBudgetInr; }
}
