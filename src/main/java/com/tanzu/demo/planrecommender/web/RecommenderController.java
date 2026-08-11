package com.tanzu.demo.planrecommender.web;

import com.tanzu.demo.planrecommender.model.UsageProfile;
import com.tanzu.demo.planrecommender.service.PlanCatalog;
import com.tanzu.demo.planrecommender.service.RecommendationService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class RecommenderController {

    private final RecommendationService recommendationService;
    private final PlanCatalog planCatalog;

    public RecommenderController(RecommendationService recommendationService, PlanCatalog planCatalog) {
        this.recommendationService = recommendationService;
        this.planCatalog = planCatalog;
    }

    @GetMapping("/")
    public String index(Model model) {
        model.addAttribute("usage", new UsageProfile());
        model.addAttribute("plans", planCatalog.all());
        return "index";
    }

    @PostMapping("/recommend")
    public String recommend(@ModelAttribute("usage") UsageProfile usage, Model model) {
        model.addAttribute("plans", planCatalog.all());
        try {
            String recommendation = recommendationService.recommend(usage);
            model.addAttribute("recommendation", recommendation);
        } catch (Exception e) {
            model.addAttribute("error", "Could not get a recommendation: " + e.getMessage());
        }
        return "index";
    }
}
