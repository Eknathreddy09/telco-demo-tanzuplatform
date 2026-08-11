package com.tanzu.demo.planrecommender.web;

import com.tanzu.demo.planrecommender.model.CustomerUsageRecord;
import com.tanzu.demo.planrecommender.model.NotifyBatchRequest;
import com.tanzu.demo.planrecommender.model.NotifyResult;
import com.tanzu.demo.planrecommender.service.BillShockService;
import com.tanzu.demo.planrecommender.service.NotificationService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Controller
public class BillShockController {

    private final BillShockService billShockService;
    private final NotificationService notificationService;

    public BillShockController(BillShockService billShockService, NotificationService notificationService) {
        this.billShockService = billShockService;
        this.notificationService = notificationService;
    }

    @GetMapping("/bill-shock")
    public String index() {
        return "bill-shock";
    }

    @PostMapping("/bill-shock/analyze")
    public String analyze(@RequestParam MultipartFile file, Model model) {
        if (file.isEmpty()) {
            model.addAttribute("error", "Please choose a CSV file to upload.");
            return "bill-shock";
        }
        try {
            List<CustomerUsageRecord> customers = billShockService.parseCsv(file);
            if (customers.isEmpty()) {
                model.addAttribute("error", "No valid customer rows found in that file. Check it matches the sample CSV format.");
                return "bill-shock";
            }
            model.addAttribute("alerts", billShockService.analyze(customers));
        } catch (Exception e) {
            model.addAttribute("error", "Could not process file: " + e.getMessage());
        }
        return "bill-shock";
    }

    @PostMapping("/bill-shock/notify")
    @ResponseBody
    public List<NotifyResult> notify(@RequestBody NotifyBatchRequest request) {
        return notificationService.notify(request);
    }
}
