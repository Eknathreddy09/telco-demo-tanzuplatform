package com.tanzu.demo.planrecommender.service;

import com.tanzu.demo.planrecommender.config.RabbitMqConfig;
import com.tanzu.demo.planrecommender.model.NotifyBatchRequest;
import com.tanzu.demo.planrecommender.model.NotifyCustomer;
import com.tanzu.demo.planrecommender.model.NotifyResult;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Publishes bill-shock notifications to RabbitMQ and waits for the broker's publisher confirm
 * (ack/nack) before reporting a sent/failed status back to the caller, so the UI reflects what
 * RabbitMQ itself confirmed rather than just "we called convertAndSend". This app only publishes —
 * an actual SMS/email gateway would consume {@link RabbitMqConfig#SMS_QUEUE} /
 * {@link RabbitMqConfig#EMAIL_QUEUE} downstream; none is wired up here.
 *
 * <p>Before publishing, the GenAI service drafts the actual customer-facing text per channel —
 * the internal analyst notes from {@code BillShockService} (numbered sections, plan-advisor tone)
 * are not fit to send to a customer as-is, so a separate short prompt turns them into a plain-text
 * SMS or a friendly email body.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private static final long CONFIRM_TIMEOUT_SECONDS = 5;

    /** Caps how many drafting/publish operations run at once for a batch of selected customers. */
    private static final int MAX_CONCURRENT_NOTIFICATIONS = 15;

    private final RabbitTemplate rabbitTemplate;
    private final ChatClient chatClient;
    private final Map<String, CompletableFuture<Boolean>> pendingConfirms = new ConcurrentHashMap<>();
    private final ExecutorService notifyExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_NOTIFICATIONS);

    public NotificationService(RabbitTemplate rabbitTemplate, ChatClient chatClient) {
        this.rabbitTemplate = rabbitTemplate;
        this.chatClient = chatClient;
        rabbitTemplate.setConfirmCallback((correlationData, ack, cause) -> {
            if (correlationData == null) {
                return;
            }
            CompletableFuture<Boolean> future = pendingConfirms.remove(correlationData.getId());
            if (future != null) {
                if (!ack) {
                    log.warn("RabbitMQ nacked message {}: {}", correlationData.getId(), cause);
                }
                future.complete(ack);
            }
        });
        rabbitTemplate.setReturnsCallback(returned -> {
            String correlationId = returned.getMessage().getMessageProperties().getCorrelationId();
            log.warn("RabbitMQ returned undeliverable message (correlationId={}, replyText={})",
                    correlationId, returned.getReplyText());
            if (correlationId != null) {
                CompletableFuture<Boolean> future = pendingConfirms.remove(correlationId);
                if (future != null) {
                    future.complete(false);
                }
            }
        });
    }

    @PreDestroy
    public void shutdown() {
        notifyExecutor.shutdown();
    }

    public List<NotifyResult> notify(NotifyBatchRequest request) {
        boolean sms = request.channels() != null && request.channels().contains("sms");
        boolean email = request.channels() != null && request.channels().contains("email");

        List<CompletableFuture<NotifyResult>> futures = new ArrayList<>(request.customers().size());
        for (NotifyCustomer c : request.customers()) {
            CompletableFuture<String> smsStatus = sms
                    ? CompletableFuture.supplyAsync(() -> sendAndAwaitConfirm(RabbitMqConfig.SMS_ROUTING_KEY, c, c.phone(), "sms"), notifyExecutor)
                    : CompletableFuture.completedFuture(null);
            CompletableFuture<String> emailStatus = email
                    ? CompletableFuture.supplyAsync(() -> sendAndAwaitConfirm(RabbitMqConfig.EMAIL_ROUTING_KEY, c, c.email(), "email"), notifyExecutor)
                    : CompletableFuture.completedFuture(null);
            futures.add(smsStatus.thenCombine(emailStatus,
                    (sStatus, eStatus) -> new NotifyResult(c.customerId(), sStatus, eStatus)));
        }
        return futures.stream().map(CompletableFuture::join).toList();
    }

    private String sendAndAwaitConfirm(String routingKey, NotifyCustomer c, String contact, String channel) {
        if (contact == null || contact.isBlank()) {
            return "no-contact-info";
        }

        String correlationId = UUID.randomUUID().toString();
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        pendingConfirms.put(correlationId, future);

        try {
            String message = draftCustomerMessage(c, channel);

            Map<String, Object> payload = new HashMap<>(Map.of(
                    "customerId", c.customerId(),
                    "name", c.name(),
                    "channel", channel,
                    "contact", contact,
                    "currentPlan", c.currentPlan(),
                    "spikeSummary", c.spikeSummary(),
                    "message", message
            ));
            if ("email".equals(channel)) {
                payload.put("subject", "A quick note about your " + c.currentPlan() + " plan");
            }

            rabbitTemplate.convertAndSend(RabbitMqConfig.ALERTS_EXCHANGE, routingKey, payload,
                    new CorrelationData(correlationId));
            return future.get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS) ? "sent" : "failed";
        } catch (TimeoutException e) {
            log.warn("Timed out waiting for RabbitMQ confirm on {} (correlationId={})", channel, correlationId);
            return "failed";
        } catch (Exception e) {
            log.warn("Failed to publish {} notification for customer {}: {}", channel, c.customerId(), e.getMessage());
            return "failed";
        } finally {
            pendingConfirms.remove(correlationId);
        }
    }

    /**
     * Turns the internal analyst notes (numbered sections, advisor tone — meant for the admin
     * screening page) into plain-text customer-facing copy suited to the channel: a short SMS or
     * a brief, friendly email body. No markdown — this text goes straight into the message payload.
     */
    private String draftCustomerMessage(NotifyCustomer c, String channel) {
        String notes = c.recommendation() != null ? c.recommendation() : "No additional notes.";
        String prompt = "sms".equals(channel)
                ? """
                  You are a telecom customer care agent writing a short SMS to a customer about their
                  mobile plan.

                  Customer: %s
                  Current plan: %s
                  This month's usage change: %s
                  Internal advisor notes (recommended plan, reasoning, and estimated savings):
                  %s

                  Write a warm, concise SMS (under 320 characters) telling %s their usage is running
                  high this month, naming the recommended plan and the approximate monthly savings in
                  rupees. Plain text only — no markdown, no asterisks, no numbered or bulleted lists,
                  no headers. End with a short sign-off like "- Airtel Care".
                  """.formatted(c.name(), c.currentPlan(), c.spikeSummary(), notes, c.name())
                : """
                  You are a telecom customer care agent writing a short, friendly email to a customer
                  about their mobile plan.

                  Customer: %s
                  Current plan: %s
                  This month's usage change: %s
                  Internal advisor notes (recommended plan, reasoning, and estimated savings):
                  %s

                  Write the email body as natural prose: a greeting, 2-3 short paragraphs explaining
                  the usage change and the recommended plan with its estimated monthly savings, and a
                  warm sign-off. Plain text only — no markdown, no asterisks, no numbered or bulleted
                  lists, no headers. Keep it under 130 words.
                  """.formatted(c.name(), c.currentPlan(), c.spikeSummary(), notes);

        return chatClient.prompt()
                .user(prompt)
                .call()
                .content();
    }
}
