package com.tanzu.demo.planrecommender.model;

public class UsageProfile {

    private double dataGbPerMonth;
    private int voiceMinutesPerMonth;
    private int smsPerMonth;
    private boolean roamingNeeded;
    private int monthlyBudgetInr;
    private String currentPlan;
    private String preferences;

    public double getDataGbPerMonth() {
        return dataGbPerMonth;
    }

    public void setDataGbPerMonth(double dataGbPerMonth) {
        this.dataGbPerMonth = dataGbPerMonth;
    }

    public int getVoiceMinutesPerMonth() {
        return voiceMinutesPerMonth;
    }

    public void setVoiceMinutesPerMonth(int voiceMinutesPerMonth) {
        this.voiceMinutesPerMonth = voiceMinutesPerMonth;
    }

    public int getSmsPerMonth() {
        return smsPerMonth;
    }

    public void setSmsPerMonth(int smsPerMonth) {
        this.smsPerMonth = smsPerMonth;
    }

    public boolean isRoamingNeeded() {
        return roamingNeeded;
    }

    public void setRoamingNeeded(boolean roamingNeeded) {
        this.roamingNeeded = roamingNeeded;
    }

    public int getMonthlyBudgetInr() {
        return monthlyBudgetInr;
    }

    public void setMonthlyBudgetInr(int monthlyBudgetInr) {
        this.monthlyBudgetInr = monthlyBudgetInr;
    }

    public String getCurrentPlan() {
        return currentPlan;
    }

    public void setCurrentPlan(String currentPlan) {
        this.currentPlan = currentPlan;
    }

    public String getPreferences() {
        return preferences;
    }

    public void setPreferences(String preferences) {
        this.preferences = preferences;
    }
}
