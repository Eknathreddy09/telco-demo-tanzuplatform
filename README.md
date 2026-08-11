# Telco GenAI Plan Recommender

A small Spring Boot app built to demo Tanzu Platform for Cloud Foundry with a telco customer. It
pushes a Java app, binds it to a GenAI service and a RabbitMQ service straight from the
marketplace, and uses both to power two telecom use cases instead of a "hello world".

## What's in it

**Plan Recommender** (`/`) — enter a customer's usage profile (data, voice, SMS, roaming, budget)
and get a GenAI-recommended plan from a sample catalog, with reasoning and an upsell note an agent
could use.

**Bill Shock Alerts** (`/bill-shock`) — upload a CSV of existing customers and it flags anyone
whose usage has spiked 20%+ over their own average. For each flagged customer, GenAI drafts an
explanation, a better-fit plan, and an estimated saving. From there you can select customers and
send a notification — GenAI writes the actual SMS/email copy, and it's published to RabbitMQ with
a publisher confirm so you can watch it land in the queue and get acknowledged.

Sample plans and customer data are made up for the demo, not real pricing or real customers.

## How it finds its services

Neither `GenAiConfig` nor `RabbitMqConfig` hardcodes a marketplace offering name. Both just read
`VCAP_SERVICES` at startup, look for a bound service whose label or tags mention "genai" or
"rabbitmq"/"amqp", and pull credentials out with a few common key-name fallbacks. If your
foundation uses different credential keys, `cf env plan-recommender` after binding will show you
what's actually there, and you can adjust `extractCredentials()` / `extractUri()` accordingly.

## Deploy it

```bash
./mvnw clean package -DskipTests
cf push --no-start
```

Nothing's bound yet, so starting now would fail — that's expected. `--no-start` just keeps things
clean until the services are wired up.

```bash
cf marketplace
cf create-service genai <plan> plan-recommender-ai
cf create-service p-rabbitmq <plan> plan-recommender-mq
cf bind-service plan-recommender plan-recommender-ai
cf bind-service plan-recommender plan-recommender-mq
cf start plan-recommender
```

Swap `<plan>` for whatever your foundation's marketplace actually offers (`cf marketplace -e genai`
/ `cf marketplace -e p-rabbitmq` to see the options).

## Try it

Open the app's route (`cf app plan-recommender` to find it). A few things worth trying on the
recommender form:

- Light user, tight budget → should land on Smart Saver or Value Combo
- Heavy streamer who travels → should surface Streamer Pro or Frequent Flyer Roam
- Family sharing data across phones → should surface Family Unlimited

On `/bill-shock`, drag in one of the sample CSVs linked on the page (15 or 50 customers), let it
screen them, then pick a few flagged customers and send a notification. Check the RabbitMQ
management UI to see the message land in the queue and get confirmed.

This demo only publishes to the queues — there's no real SMS/email gateway consuming them, since
that would need actual Twilio/SendGrid-style credentials this repo doesn't have.
