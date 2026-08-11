# Telco GenAI Plan Recommender

A Spring Boot demo app built for a telco customer engagement on **Tanzu Platform for Cloud
Foundry**. It shows the marketplace-driven `cf push` → `cf create-service` → `cf bind-service`
flow for two backing services (GenAI, RabbitMQ) — the app never hardcodes a marketplace offering
name or credential shape, so the same jar works regardless of what a given foundation calls its
tiles — wrapped around two realistic telecom GenAI use cases rather than a toy example.

## What this demonstrates

1. A simple `cf push` experience for a Java/Spring Boot app.
2. Discovering and creating GenAI and RabbitMQ service instances from the Cloud Foundry
   marketplace, with no code changes needed to bind them.
3. Two GenAI-powered telecom use cases built on top of that plumbing (below).

## Features

- **Personalized Plan Recommender** (`/`) — takes one customer's usage profile (data/voice/SMS,
  roaming, budget) and asks a GenAI model to recommend the best-fit plan from a sample catalog,
  with reasoning, trade-offs, and an upsell note a retention/sales agent could use.
- **Proactive Bill Shock Alerts** (`/bill-shock`) — bulk-uploads a CSV of *existing* customers,
  flags anyone whose usage has spiked 20%+ above their own historical average, and for each one
  asks the GenAI service to explain the spike, recommend a better-fit plan, and estimate the
  savings. From the results, you can select flagged customers and send them a notification: the
  GenAI service drafts real customer-facing SMS/email copy (not the internal analyst notes), which
  gets published to RabbitMQ with publisher-confirm tracking so the UI shows exactly what the
  broker acknowledged.

The sample plan catalog (`PlanCatalog.java`) and sample customer CSVs are demo data only, not a
real operator's live pricing or customer data.

## Tech stack

Java 17 · Spring Boot 3.3 · Spring AI 1.0 (OpenAI-compatible `ChatClient`) · Thymeleaf · Spring
AMQP/RabbitMQ · Cloud Foundry / Tanzu Platform marketplace services.

## How the app finds its GenAI credentials

`GenAiConfig` (`src/main/java/.../config/GenAiConfig.java`) reads `VCAP_SERVICES` at startup,
looks for a bound service whose label or tags mention "genai", and pulls `api_base` / `api_key` /
`model` (with a few common key-name fallbacks) out of its credentials block. It does **not**
hardcode a specific marketplace offering or plan name, so it should work regardless of what your
foundation calls the tile. If your foundation's GenAI service uses different credential key names,
adjust `extractCredentials()` in that file — the fastest way to check is `cf env plan-recommender`
after binding.

For local runs outside Cloud Foundry, it falls back to `GENAI_API_BASE` / `GENAI_API_KEY` /
`GENAI_MODEL` environment variables (see `application.yml`).

## How the app finds its RabbitMQ credentials

`RabbitMqConfig` (`src/main/java/.../config/RabbitMqConfig.java`) follows the exact same pattern:
it reads `VCAP_SERVICES`, looks for a bound service whose label or tags mention "rabbitmq"/"rmq"/
"amqp", and pulls a connection URI (or host/port/username/password/vhost, with fallbacks) out of
its credentials block — no hardcoded offering name. It declares one topic exchange
(`bill-shock-alerts`) and two durable queues (`bill-shock.sms-notifications`,
`bill-shock.email-notifications`) at startup, so they show up in the RabbitMQ management UI as
soon as the app starts, before any notification is ever sent.

For local runs, it falls back to a `RABBITMQ_URL` environment variable (see `application.yml`).

## Deploying to Cloud Foundry

### 1. Build

```bash
cd plan-recommender
./mvnw clean package -DskipTests
```

This produces `target/plan-recommender.jar`, which `manifest.yml` points at.

### 2. Push the app (without starting it yet)

```bash
cf push --no-start
```

Since no GenAI or RabbitMQ service is bound yet, starting now would fail fast with a clear error
from `GenAiConfig`/`RabbitMqConfig` — pushing with `--no-start` keeps the demo narrative clean:
push app, then wire up each backing service.

### 3. Discover the GenAI and RabbitMQ services in the marketplace

```bash
cf marketplace
```

Look for the GenAI tile's offering (commonly named `genai` on Tanzu Platform for Cloud Foundry)
and a RabbitMQ offering (commonly named `p-rabbitmq` or `rabbitmq`). List each one's plans:

```bash
cf marketplace -e genai
cf marketplace -e p-rabbitmq
```

### 4. Create the service instances

```bash
cf create-service genai <genai-plan-name> plan-recommender-ai
cf create-service p-rabbitmq <rabbitmq-plan-name> plan-recommender-mq
```

Replace `<genai-plan-name>` with a chat-completion-capable plan (e.g. a GPT-4o / Claude style
plan) and `<rabbitmq-plan-name>` with whatever plan your foundation offers (a single-node plan is
plenty for this demo). The instance names are arbitrary — just used for the next `cf bind-service`.

### 5. Bind both to the app

```bash
cf bind-service plan-recommender plan-recommender-ai
cf bind-service plan-recommender plan-recommender-mq
```

### 6. Start the app

```bash
cf start plan-recommender
```

If you need to change plans or credentials later, `cf restage plan-recommender` picks up the new
bindings.

### 7. Demo script — plan recommender

Open the app URL (`cf app plan-recommender` to get the route). On the form, try:

- **Budget-conscious light user**: 1.5 GB/month, 200 min voice, no roaming, ₹250 budget
  → should land on a low-tier plan like Smart Saver/Value Combo.
- **Heavy streamer with roaming**: 60 GB/month, 500 min voice, roaming needed, ₹1000 budget,
  preferences "watches a lot of video, travels abroad monthly"
  → should surface Streamer Pro or Frequent Flyer Roam, with an upsell note.
- **Family plan candidate**: 80 GB/month, unlimited-ish voice, no roaming, ₹900 budget, preferences
  "shares data across 3 phones at home"
  → should surface Family Unlimited.

Each result shows the recommended plan, why it fits, trade-offs, and a one-line upsell pitch —
useful talking points for a retention/sales conversation.

### 8. Demo script — proactive bill shock alerts (bulk discovery)

From the header nav, open **Proactive bill shock alerts** (`/bill-shock`) for a second use case:
bulk-screening *existing* customers instead of asking one person to fill out a form.

Upload a CSV of customers with their historical average usage vs. this month's usage — a 15-row
sample (`src/main/resources/static/sample-customers-15.csv`) and a 50-row sample
(`src/main/resources/static/sample-customers-50.csv`) are both linked on the page (drag-and-drop
onto the dropzone, or click to browse). CSV columns:
`customerId,name,email,phone,currentPlan,avgDataGbPerMonth,avgVoiceMinutesPerMonth,avgSmsPerMonth,currentMonthDataGb,currentMonthVoiceMinutes,currentMonthSms,roamingNeeded,monthlyBudgetInr`
(the page itself no longer spells these out — this is the reference copy).
Anyone running 20%+ above their own average on data, voice, or SMS gets flagged; for each flagged
customer, the GenAI service explains the spike, recommends a better-fit plan from the catalog, and
estimates the monthly savings — the kind of proactive nudge a retention team would send before the
customer hits an unexpected top-up charge, rather than waiting for them to notice.

**Sending the notification.** On the results page, tick the checkbox on any flagged customer (or
click **Select all flagged**), pick SMS and/or Email, and click **Send notifications**. For each
selected customer/channel, `NotificationService` first asks the GenAI service to turn the internal
analyst notes (the numbered "What changed / Recommended plan / ..." text shown on the page) into
plain-text customer-facing copy — a short SMS or a brief, friendly email body, not the analyst
formatting. That drafted text is what gets published as the JSON message to the `bill-shock-alerts`
topic exchange (routing keys `notify.sms` / `notify.email`), which fan out to the
`bill-shock.sms-notifications` and `bill-shock.email-notifications` queues declared by
`RabbitMqConfig`. The UI waits for RabbitMQ's **publisher confirm** (broker-level ack that the
message was accepted) before showing "sent ✓" next to that customer — a genuine confirmation from
the broker, not just "we called send". You can watch the same thing happen in the RabbitMQ
management UI: the queues exist from app startup, and message/ack counters tick up as you send.

This demo only **publishes** to the queues — there's no SMS gateway or SMTP relay wired up to
actually deliver a text or email, since that needs real Twilio/SendGrid-style credentials this repo
doesn't have. In a real deployment, separate consumer services would drain those two queues and do
the actual sending; this demo shows the hand-off point (detect → queue → broker-confirmed) rather
than the last mile.

## Local development (optional, before the demo)

```bash
export GENAI_API_BASE=https://api.openai.com/v1
export GENAI_API_KEY=sk-...
export GENAI_MODEL=gpt-4o-mini
export RABBITMQ_URL=amqp://guest:guest@localhost:5672/%2F
./mvnw spring-boot:run
```

`RABBITMQ_URL` needs a real broker to connect to (e.g. `brew services start rabbitmq` or
`docker run -p 5672:5672 -p 15672:15672 rabbitmq:3-management` for the management UI at
http://localhost:15672).

Then open http://localhost:8080.
