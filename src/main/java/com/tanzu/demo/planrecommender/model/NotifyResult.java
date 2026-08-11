package com.tanzu.demo.planrecommender.model;

/**
 * Per-customer outcome of a notify request. Each status field is one of:
 * null (channel not requested), "sent" (RabbitMQ broker confirmed the publish),
 * "failed" (broker nacked/returned the message or confirm timed out), or
 * "no-contact-info" (skipped — customer record has no email/phone for that channel).
 */
public record NotifyResult(
        String customerId,
        String smsStatus,
        String emailStatus
) {
}
