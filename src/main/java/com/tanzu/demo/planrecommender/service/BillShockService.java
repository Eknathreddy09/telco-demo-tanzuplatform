package com.tanzu.demo.planrecommender.service;

import com.tanzu.demo.planrecommender.model.BillShockAlert;
import com.tanzu.demo.planrecommender.model.CustomerUsageRecord;
import jakarta.annotation.PreDestroy;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bulk "bill shock" screening: given a CSV of existing customers' historical vs current-month
 * usage, flags anyone whose usage has spiked and asks the GenAI service to explain the spike,
 * recommend a better-fit plan, and estimate the savings — proactively, before the bill lands.
 */
@Service
public class BillShockService {

    /** A metric running at 20%+ above the customer's own historical average counts as a spike. */
    private static final double SPIKE_THRESHOLD = 1.2;

    /** Caps how many GenAI calls run at once, so a large CSV doesn't serialize into a request timeout. */
    private static final int MAX_CONCURRENT_AI_CALLS = 15;

    private final ChatClient chatClient;
    private final PlanCatalog planCatalog;
    private final ExecutorService aiCallExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_AI_CALLS);

    public BillShockService(ChatClient chatClient, PlanCatalog planCatalog) {
        this.chatClient = chatClient;
        this.planCatalog = planCatalog;
    }

    @PreDestroy
    public void shutdown() {
        aiCallExecutor.shutdown();
    }

    public List<CustomerUsageRecord> parseCsv(MultipartFile file) throws IOException {
        List<CustomerUsageRecord> records = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            boolean first = true;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                if (first) {
                    first = false;
                    if (line.toLowerCase().startsWith("customerid")) {
                        continue; // skip header row
                    }
                }
                CustomerUsageRecord record = parseLine(line);
                if (record != null) {
                    records.add(record);
                }
            }
        }
        return records;
    }

    private CustomerUsageRecord parseLine(String line) {
        String[] f = line.split(",", -1);
        if (f.length < 12) {
            return null;
        }
        try {
            String budgetField = f.length > 12 ? f[12].trim() : "";
            Integer budget = budgetField.isBlank() ? null : Integer.parseInt(budgetField);
            return new CustomerUsageRecord(
                    f[0].trim(), f[1].trim(), f[2].trim(), f[3].trim(), f[4].trim(),
                    Double.parseDouble(f[5].trim()), Integer.parseInt(f[6].trim()), Integer.parseInt(f[7].trim()),
                    Double.parseDouble(f[8].trim()), Integer.parseInt(f[9].trim()), Integer.parseInt(f[10].trim()),
                    Boolean.parseBoolean(f[11].trim()), budget);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Flagged customers' GenAI calls run concurrently (bounded by {@link #aiCallExecutor}) instead
     * of one at a time — with 40%+ of a large CSV typically flagged, sequential calls at ~2s each
     * serialize into a request timeout well before 1000 rows. All futures are submitted up front,
     * then joined in the original customer order, so results stay deterministic while the actual
     * AI calls overlap.
     */
    public List<BillShockAlert> analyze(List<CustomerUsageRecord> customers) {
        List<CompletableFuture<BillShockAlert>> futures = new ArrayList<>(customers.size());
        for (CustomerUsageRecord c : customers) {
            if (c.maxSpikeRatio() < SPIKE_THRESHOLD) {
                futures.add(CompletableFuture.completedFuture(
                        new BillShockAlert(c.customerId(), c.name(), c.email(), c.phone(), c.currentPlan(),
                                false, "Usage in line with average — no action needed.", null, null)));
                continue;
            }
            String spikeSummary = "Data %.1f→%.1f GB, voice %d→%d min, SMS %d→%d vs monthly average".formatted(
                    c.avgDataGbPerMonth(), c.currentMonthDataGb(),
                    c.avgVoiceMinutesPerMonth(), c.currentMonthVoiceMinutes(),
                    c.avgSmsPerMonth(), c.currentMonthSms());
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    String analysis = callAi(c);
                    return new BillShockAlert(c.customerId(), c.name(), c.email(), c.phone(), c.currentPlan(),
                            true, spikeSummary, analysis, null);
                } catch (Exception e) {
                    return new BillShockAlert(c.customerId(), c.name(), c.email(), c.phone(), c.currentPlan(),
                            true, spikeSummary, null, "Could not get AI analysis: " + e.getMessage());
                }
            }, aiCallExecutor));
        }
        return futures.stream().map(CompletableFuture::join).toList();
    }

    private String callAi(CustomerUsageRecord c) {
        String prompt = """
                You are a telecom customer advisor screening for "bill shock" — customers whose usage
                has spiked above their historical average and who risk paying for costly mid-cycle
                data top-ups on their current prepaid plan.

                Available plans:
                %s

                Customer: %s (id %s), current plan: %s
                - Historical monthly average: %.1f GB data, %d voice minutes, %d SMS
                - This month so far: %.1f GB data, %d voice minutes, %d SMS
                - International roaming needed: %s
                - Monthly budget: %s

                Assume an illustrative top-up rate of ₹20 per GB once a plan's data allowance is
                exceeded (a demo assumption, not real operator pricing).

                Respond in this format:
                1. **What changed**: 1 sentence describing the usage spike.
                2. **Recommended plan**: <plan name from the list above>
                3. **Estimated monthly savings**: ₹<amount> — briefly show how you estimated it
                   (top-up cost avoided vs. the price difference between current and recommended plan).
                4. **Proactive note**: 1 short sentence a retention agent could text/email the customer
                   before they hit bill shock.
                """.formatted(
                planCatalog.describeAll(),
                c.name(), c.customerId(), c.currentPlan(),
                c.avgDataGbPerMonth(), c.avgVoiceMinutesPerMonth(), c.avgSmsPerMonth(),
                c.currentMonthDataGb(), c.currentMonthVoiceMinutes(), c.currentMonthSms(),
                c.roamingNeeded() ? "Yes" : "No",
                c.monthlyBudgetInr() != null ? "₹" + c.monthlyBudgetInr() : "Not specified"
        );

        return chatClient.prompt()
                .user(prompt)
                .call()
                .content();
    }
}
