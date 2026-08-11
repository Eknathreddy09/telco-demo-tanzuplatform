package com.tanzu.demo.planrecommender.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves RabbitMQ connection details from whatever service gets bound via `cf bind-service`
 * (VCAP_SERVICES), same generic-parsing pattern as {@link GenAiConfig} — the app never hardcodes
 * a specific marketplace offering name. Falls back to a local RABBITMQ_URL for running outside CF.
 */
@Configuration
public class RabbitMqConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitMqConfig.class);

    public static final String ALERTS_EXCHANGE = "bill-shock-alerts";
    public static final String SMS_QUEUE = "bill-shock.sms-notifications";
    public static final String EMAIL_QUEUE = "bill-shock.email-notifications";
    public static final String SMS_ROUTING_KEY = "notify.sms";
    public static final String EMAIL_ROUTING_KEY = "notify.email";

    @Value("${rmq.uri:}")
    private String localUri;

    @Bean
    public ConnectionFactory rabbitConnectionFactory() {
        String uri = resolveFromVcapServices().orElseGet(this::resolveFromLocalProperty);
        log.info("RabbitMQ service resolved, connecting to broker");

        CachingConnectionFactory connectionFactory = new CachingConnectionFactory();
        connectionFactory.setUri(uri);
        connectionFactory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        connectionFactory.setPublisherReturns(true);
        return connectionFactory;
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(new Jackson2JsonMessageConverter());
        template.setMandatory(true);
        return template;
    }

    @Bean
    public Declarables billShockQueues() {
        TopicExchange exchange = new TopicExchange(ALERTS_EXCHANGE, true, false);
        Queue smsQueue = new Queue(SMS_QUEUE, true);
        Queue emailQueue = new Queue(EMAIL_QUEUE, true);
        Binding smsBinding = BindingBuilder.bind(smsQueue).to(exchange).with(SMS_ROUTING_KEY);
        Binding emailBinding = BindingBuilder.bind(emailQueue).to(exchange).with(EMAIL_ROUTING_KEY);
        return new Declarables(exchange, smsQueue, emailQueue, smsBinding, emailBinding);
    }

    private Optional<String> resolveFromVcapServices() {
        String vcapServices = System.getenv("VCAP_SERVICES");
        if (vcapServices == null || vcapServices.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode root = new ObjectMapper().readTree(vcapServices);
            Iterator<Map.Entry<String, JsonNode>> fields = root.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                String label = entry.getKey();
                JsonNode instances = entry.getValue();
                boolean looksLikeRabbitMq = label.toLowerCase().contains("rabbitmq")
                        || label.toLowerCase().contains("rmq")
                        || tagsContainRabbitMq(instances);
                if (!looksLikeRabbitMq || !instances.isArray() || instances.isEmpty()) {
                    continue;
                }
                JsonNode credentials = instances.get(0).path("credentials");
                if (credentials.isMissingNode()) {
                    continue;
                }
                log.info("Found RabbitMQ service binding under label '{}'", label);
                return Optional.of(extractUri(credentials));
            }
        } catch (Exception e) {
            log.warn("Failed to parse VCAP_SERVICES for a RabbitMQ binding, falling back to local config", e);
        }
        return Optional.empty();
    }

    private boolean tagsContainRabbitMq(JsonNode instances) {
        for (JsonNode instance : instances) {
            for (JsonNode tag : instance.path("tags")) {
                String tag_ = tag.asText("").toLowerCase();
                if (tag_.contains("rabbitmq") || tag_.contains("amqp")) {
                    return true;
                }
            }
        }
        return false;
    }

    private String extractUri(JsonNode credentials) {
        String uri = firstNonBlank(
                credentials.path("uri").asText(null),
                credentials.path("protocols").path("amqp").path("uri").asText(null),
                firstArrayValue(credentials.path("uris")),
                firstArrayValue(credentials.path("protocols").path("amqp").path("uris"))
        );
        if (uri != null) {
            return uri;
        }
        String host = firstNonBlank(
                credentials.path("hostname").asText(null),
                credentials.path("host").asText(null),
                firstArrayValue(credentials.path("hostnames"))
        );
        String username = credentials.path("username").asText(null);
        String password = credentials.path("password").asText(null);
        String vhost = credentials.path("vhost").asText("/");
        int port = credentials.path("port").asInt(5672);
        if (host == null || username == null || password == null) {
            throw new IllegalStateException(
                    "RabbitMQ service binding found but credentials are missing uri/host/username/password. " +
                    "Run 'cf env <app>' to inspect the actual credential keys and adjust RabbitMqConfig.extractUri accordingly.");
        }
        return "amqp://%s:%s@%s:%d/%s".formatted(username, password, host, port, vhost.replaceFirst("^/", ""));
    }

    private String firstArrayValue(JsonNode arrayNode) {
        if (arrayNode.isArray() && !arrayNode.isEmpty()) {
            return arrayNode.get(0).asText(null);
        }
        return null;
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private String resolveFromLocalProperty() {
        if (localUri.isBlank()) {
            throw new IllegalStateException(
                    "No RabbitMQ service bound (VCAP_SERVICES not found) and no local rmq.uri set. " +
                    "For local dev, export RABBITMQ_URL=amqp://guest:guest@localhost:5672/%2F; " +
                    "on Cloud Foundry, run 'cf bind-service' and restage.");
        }
        return localUri;
    }
}
