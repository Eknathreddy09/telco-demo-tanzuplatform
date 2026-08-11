package com.tanzu.demo.planrecommender.service;

import com.tanzu.demo.planrecommender.model.UsageProfile;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
public class RecommendationService {

    private final ChatClient chatClient;
    private final PlanCatalog planCatalog;

    public RecommendationService(ChatClient chatClient, PlanCatalog planCatalog) {
        this.chatClient = chatClient;
        this.planCatalog = planCatalog;
    }

    public String recommend(UsageProfile usage) {
        String prompt = """
                You are a telecom customer advisor helping recommend the best mobile recharge plan.

                Available plans:
                %s

                Customer profile:
                - Average data usage: %.1f GB/month
                - Voice usage: %d minutes/month
                - SMS usage: %d/month
                - International roaming needed: %s
                - Monthly budget: ₹%d
                - Current plan: %s
                - Additional preferences: %s

                Recommend the single best-fit plan from the list above. Respond in this format:
                1. **Recommended Plan**: <plan name>
                2. **Why it fits**: 2-3 sentences explaining the fit based on usage and budget.
                3. **Trade-offs**: 1 sentence on what the customer gives up or should watch out for.
                4. **Upsell note**: 1 short sentence a retention/sales agent could use to pitch this plan.
                """.formatted(
                planCatalog.describeAll(),
                usage.getDataGbPerMonth(),
                usage.getVoiceMinutesPerMonth(),
                usage.getSmsPerMonth(),
                usage.isRoamingNeeded() ? "Yes" : "No",
                usage.getMonthlyBudgetInr(),
                usage.getCurrentPlan() == null || usage.getCurrentPlan().isBlank() ? "Not specified" : usage.getCurrentPlan(),
                usage.getPreferences() == null || usage.getPreferences().isBlank() ? "None" : usage.getPreferences()
        );

        return chatClient.prompt()
                .user(prompt)
                .call()
                .content();
    }
}
