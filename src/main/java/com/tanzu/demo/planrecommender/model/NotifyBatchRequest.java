package com.tanzu.demo.planrecommender.model;

import java.util.List;

public record NotifyBatchRequest(
        List<String> channels,
        List<NotifyCustomer> customers
) {
}
