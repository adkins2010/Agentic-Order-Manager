# Agentic Order Manager

AI-powered furniture order intake bot for Lite Company, a Ukrainian furniture manufacturer.

This application accepts customer conversations from Telegram and WhatsApp, processes them with Anthropic Claude, stores confirmed orders in Spring Data JPA/H2 for development, exposes OMS APIs and a Thymeleaf dashboard, and integrates with OpenClaw as the messaging gateway and cron scheduler.

---

## Checklist

- [x] Maven build path added and validated
- [x] Spring Boot 3.2 / Java 17 runtime aligned
- [x] OpenClaw webhook mode implemented
- [x] Catalog refresh scheduler implemented
- [x] Session cleanup scheduler implemented
- [x] OpenClaw order reminder endpoint implemented
- [x] OMS REST API and dashboard aligned with current domain model
- [x] OpenClaw deployment files added under `src/main/resources/openclaw/`
- [x] Tests passing locally
- [x] Application startup verified locally

---

## Verified Status

The following was verified during implementation:

- `mvn test -DskipTests=false` passes
- Executed tests: `4`
- `mvn spring-boot:run` successfully started the application
- Verified live HTTP response from `GET /dashboard`
- Runtime verification result during startup probe:
  - Port: `18081`
  - Started: `True`
  - HTTP status: `200`

These values were captured from the local verification artifacts in `target/`:

- `target/surefire-reports/`
- `target/spring-boot-run.summary.txt`
- `target/spring-boot-run.out.log`

---

## Technology Stack

### Runtime
- Java 17
- Spring Boot 3.2.12
- Spring MVC
- Spring Data JPA
- Thymeleaf
- H2 (development)

### Integrations
- Anthropic Claude via direct HTTP `RestTemplate`
- OpenClaw gateway/webhook integration
- Telegram long polling starter
- WhatsApp webhook controller
- Jsoup for catalog scraping

### Build Tools
Both build systems now exist in the repo:

- Maven: `pom.xml`
- Gradle: `build.gradle`

### Recommended Build Path
Use **Maven** as the canonical path for local verification because it was the path used for the final successful build/test/startup validation.

---

## Project Structure

```text
com.openclaw
├─ AgenticOrderManagerApplication
├─ bot
│  ├─ openclaw
│  │  ├─ OpenClawWebhookController
│  │  ├─ OpenClawReplyClient
│  │  └─ OrderReminderController
│  ├─ telegram
│  │  └─ TelegramOrderBot
│  └─ whatsapp
│     └─ WhatsAppWebhookController
├─ config
│  └─ AppConfig
├─ model
│  ├─ ConversationSession
│  ├─ MenuCatalog
│  ├─ Order
│  └─ OrderItem
├─ oms
│  ├─ OmsApiController
│  └─ OmsDashboardController
├─ repository
│  └─ OrderRepository
└─ service
   ├─ ConversationManager
   ├─ OrderProcessingService
   └─ scheduling
      ├─ CatalogRefreshService
      └─ SessionCleanupService
```

---

## How the Application Works

### 1. Inbound Channel Flow
In `openclaw` mode, OpenClaw is the channel layer.

- OpenClaw receives channel events
- `litebot-transform.js` normalizes them
- OpenClaw forwards them to `POST /webhook/openclaw/message`
- `OpenClawWebhookController` validates the bearer token
- `OrderProcessingService` appends the user message to `ConversationSession`
- The full rolling history is sent to Claude
- If Claude emits an `ORDER_CONFIRMED` block, the order is parsed and persisted
- The clean conversational response is delivered back via `OpenClawReplyClient`

### 2. Conversation Model
There is **no state machine**.

Each user has:
- a rolling message history
- max 40 messages
- a `lastActivity` timestamp

Claude is responsible for managing the conversation flow.

### 3. Order Confirmation Protocol
Claude must end a confirmed conversation with:

```text
===ORDER_CONFIRMED===
{...json...}
===END_ORDER===
```

`OrderProcessingService`:
- strips the JSON block from the conversational response
- parses the JSON
- constructs `Order` + `OrderItem` entities
- stores them in JPA
- returns only the clean customer-facing reply

### 4. Scheduling Ownership
Internal scheduling remains in Spring:
- `CatalogRefreshService`
- `SessionCleanupService`

Customer-facing reminder scheduling belongs to OpenClaw:
- OpenClaw cron calls `POST /webhook/openclaw/reminder`
- `OrderReminderController` has **no** `@Scheduled`

---

## Local Configuration

Current defaults in `src/main/resources/application.properties`:

```properties
server.port=8080
bot.mode=openclaw
telegram.bot.username=
telegram.bot.token=
whatsapp.phone-number-id=
whatsapp.access-token=
whatsapp.verify-token=litebot-verify
anthropic.api.key=
spring.datasource.url=jdbc:h2:mem:openclawdb;DB_CLOSE_DELAY=-1
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.password=
spring.jpa.hibernate.ddl-auto=create-drop
spring.jpa.open-in-view=false
spring.h2.console.enabled=true
spring.h2.console.path=/h2-console
spring.thymeleaf.cache=false
spring.devtools.livereload.enabled=false
openclaw.gateway.url=http://localhost:18789
openclaw.webhook.token=change-me-webhook-token
openclaw.hooks.token=change-me-hooks-token
catalog.scrape.enabled=false
catalog.scrape.url=https://lite.in.ua/ua/g121135678-krovati-dvuspalnye-dereva
```

---

## Credentials and External Services Needed for Full End-to-End Testing

The application starts successfully with placeholders, but these values must be real for full integration testing:

### Required for live Claude conversations
- `anthropic.api.key`

### Required for OpenClaw webhook mode
- `openclaw.gateway.url`
- `openclaw.webhook.token`
- `openclaw.hooks.token`

### Required for Telegram direct mode
- `telegram.bot.token`

### Required for WhatsApp direct mode
- `whatsapp.phone-number-id`
- `whatsapp.access-token`
- `whatsapp.verify-token`

### Required external runtime
- OpenClaw gateway process
- Claude API access
- Optional Telegram bot registration
- Optional WhatsApp Cloud API setup

---

## Run and Test Commands

### Run tests
```powershell
Set-Location "C:\Users\User\eclipse-workspace\Agentic-Order-Manager"
mvn test -DskipTests=false
```

### Run the application
```powershell
Set-Location "C:\Users\User\eclipse-workspace\Agentic-Order-Manager"
mvn spring-boot:run
```

### Optional: run on a different port
```powershell
Set-Location "C:\Users\User\eclipse-workspace\Agentic-Order-Manager"
mvn spring-boot:run "-Dspring-boot.run.arguments=--server.port=18081"
```

### Optional Gradle path
```powershell
Set-Location "C:\Users\User\eclipse-workspace\Agentic-Order-Manager"
.\gradlew.bat test
.\gradlew.bat bootRun
```

---

## OpenClaw Deployment Files

Files added under `src/main/resources/openclaw/`:

- `openclaw.json`
- `litebot-transform.js`

### `openclaw.json`
Purpose:
- configures OpenClaw server port
- configures `hooks.token`
- configures Telegram and WhatsApp channels
- defines hourly cron reminder trigger to the Spring Boot app

### `litebot-transform.js`
Purpose:
- normalizes inbound OpenClaw channel events
- extracts `userId`, `source`, `message`, `channel`, `to`
- forwards the normalized payload to `POST /webhook/openclaw/message`
- authenticates using bearer token

### Deploy recommendation
Copy both files into your OpenClaw configuration directory, then replace placeholders with real values.

---

## Sample Integration Test Payloads

### OpenClaw inbound webhook request
```json
{
  "userId": "123456789",
  "source": "TELEGRAM",
  "message": "I want a solid wood bed for Kyiv delivery",
  "channel": "telegram",
  "to": "123456789"
}
```

### Reminder trigger
```http
POST /webhook/openclaw/reminder
Authorization: Bearer change-me-webhook-token
Content-Type: application/json
```

### Manual PowerShell webhook test
```powershell
$headers = @{ Authorization = "Bearer change-me-webhook-token" }
$body = @{
  userId  = "123456789"
  source  = "TELEGRAM"
  message = "I want a loft bed in oak"
  channel = "telegram"
  to      = "123456789"
} | ConvertTo-Json

Invoke-RestMethod -Uri "http://localhost:8080/webhook/openclaw/message" -Method Post -Headers $headers -ContentType "application/json" -Body $body
```

---

## Summary of Our Conversation

This implementation session focused on turning a partially aligned Spring Boot bot project into a working, verified OpenClaw-first order intake system.

### What was requested
The work request covered:
- verifying the file tree
- implementing or repairing the catalog scraper
- implementing session cleanup
- implementing the OpenClaw reminder controller
- adding `openclaw.json` and `litebot-transform.js`
- making the application start cleanly in `openclaw` mode
- fixing compilation and startup issues
- documenting what is complete vs. credential-dependent

### What happened during implementation
The original workspace had major contract drift relative to the requested architecture:
- Gradle config did not match the requested Spring Boot generation
- Maven support was missing
- several classes relied on missing Lombok dependencies
- `OrderProcessingService` contained conflicting implementations
- some controllers called methods that no longer matched return types
- the dashboard expected fields not present in the entity model
- OpenClaw resource files were missing
- one repository test existed but was not actually being executed by Maven due to naming

The implementation repaired that drift, validated the build, added missing files, and documented the final verified state.

---

## Summary of All Changes

### Build and dependency changes
- Added `pom.xml`
- Updated `build.gradle` to align with Spring Boot 3.2.12
- Added Telegram client dependency required by `OkHttpTelegramClient`
- Removed unrelated Spring AI dependency set from the Gradle build

### Configuration changes
- Added `bot.mode=openclaw` default
- Added placeholder-safe local properties
- Enabled scheduling in `AppConfig`
- Disabled devtools LiveReload warning in properties

### Domain model changes
#### `Order`
- expanded `OrderStatus` enum to:
  - `PENDING`
  - `CONFIRMED`
  - `PREPARING`
  - `OUT_FOR_DELIVERY`
  - `DELIVERED`
  - `CANCELLED`
- added:
  - `orderNumber`
  - `customerPhone`
  - `deliveryAddress`
  - `notes`
- added `getTotalAmount()` convenience accessor

#### `OrderItem`
- added derived `getSubtotal()`

#### `MenuCatalog`
- converted from immutable-only catalog to mutable in-memory catalog with:
  - `replaceCatalog(...)`
  - `resetToDefault()`

### Service changes
#### `OrderProcessingService`
- removed broken duplicate logic path
- standardized on Claude-driven full-history conversation flow
- added placeholder-safe behavior when no Claude key exists
- implemented clean order confirmation parsing
- persists `Order` and `OrderItem` from Claude JSON block

#### `ConversationManager`
- `cleanupInactive(...)` now returns number of evicted sessions

#### `CatalogRefreshService`
- implemented nightly scrape using Jsoup
- parses product cards, names, prices, URLs
- updates `MenuCatalog`
- preserves existing catalog on scrape failure

#### `SessionCleanupService`
- evicts sessions inactive more than 2 hours
- logs number of removed sessions

### Web/controller changes
#### `OpenClawWebhookController`
- added bot mode gating
- validates bearer token
- accepts normalized OpenClaw payloads
- sends responses through `OpenClawReplyClient`

#### `OpenClawReplyClient`
- added safe no-op behavior for missing config
- sends replies to `/hooks/agent`

#### `OrderReminderController`
- implemented token verification
- queries pending orders older than 24 hours
- sends follow-up messages through OpenClaw
- logs processed reminder count

#### `TelegramOrderBot`
- fixed reply handling
- added mode gating expression
- only activates when token is present and mode matches

#### `WhatsAppWebhookController`
- fixed reply handling
- aligned verify-token property name
- added mode gating

#### `OmsDashboardController`
- aligned controller model with current dashboard template
- added counts by status
- added status update endpoint
- added revenue calculation from `BigDecimal`

### Repository and tests
#### `OrderRepository`
- added ordered dashboard query
- preserved reminder query

#### Tests added or repaired
- fixed `AgenticOrderManagerApplicationTests`
- added `OrderProcessingServiceTest`
- renamed and enabled `OrderRepositoryTest` so Maven actually runs it

### Resource changes
- added `src/main/resources/openclaw/openclaw.json`
- added `src/main/resources/openclaw/litebot-transform.js`
- kept Thymeleaf dashboard compatible with updated model/controller contract

---

## Senior Java Engineer Review Tutorial

This section is intended for a senior Java/Spring engineer reviewing the implementation quickly and systematically.

### Review Objective
Understand:
- what changed
- why it changed
- whether the resulting architecture matches the requested design
- where to look first for correctness, risk, and maintainability

### Step 1: Validate the runtime entrypoint
Start with:
- `pom.xml`
- `build.gradle`
- `src/main/resources/application.properties`
- `src/main/java/com/openclaw/AgenticOrderManagerApplication.java`
- `src/main/java/com/openclaw/config/AppConfig.java`

Questions to ask:
- Is Spring Boot version aligned across build files?
- Is Java 17 enforced?
- Is scheduling enabled exactly once?
- Is `bot.mode` defaulted to `openclaw`?
- Are local defaults safe for startup without secrets?

### Step 2: Review the domain contract
Read:
- `model/Order.java`
- `model/OrderItem.java`
- `model/ConversationSession.java`
- `model/MenuCatalog.java`

Focus on:
- whether the entity fields match the dashboard and reminder requirements
- whether bidirectional `Order`/`OrderItem` association is maintained correctly
- whether rolling conversation state is truly state-machine-free
- whether `MenuCatalog` supports safe runtime replacement

### Step 3: Review the Claude conversation boundary
Read:
- `service/OrderProcessingService.java`

This is the most important class.

Verify:
- a single conversation path exists
- session key uses `SOURCE:userId`
- full history is sent to Claude
- order confirmation parsing is isolated and deterministic
- missing `anthropic.api.key` does not break startup
- parsed order fields map correctly into `Order`

Suggested review approach:
1. read `handleIncoming(...)`
2. inspect `callClaude(...)`
3. inspect `handleOrderConfirmation(...)`
4. confirm no hidden legacy path remains

### Step 4: Review OpenClaw integration boundaries
Read:
- `bot/openclaw/OpenClawWebhookController.java`
- `bot/openclaw/OpenClawReplyClient.java`
- `bot/openclaw/OrderReminderController.java`
- `src/main/resources/openclaw/openclaw.json`
- `src/main/resources/openclaw/litebot-transform.js`

Verify the security boundaries:
- inbound webhook auth uses `openclaw.webhook.token`
- outbound reply auth uses `openclaw.hooks.token`
- reminders are externally triggered, not Spring scheduled
- transform script normalizes inbound payloads consistently

Architectural check:
In `openclaw` mode, the Java app should not directly call Telegram or WhatsApp APIs to deliver messages. Replies should flow through `OpenClawReplyClient`.

### Step 5: Review scheduling ownership
Read:
- `service/scheduling/CatalogRefreshService.java`
- `service/scheduling/SessionCleanupService.java`

Check that:
- Spring owns only internal maintenance jobs
- OpenClaw owns customer-facing reminder scheduling
- scrape failure does not wipe the catalog
- session cleanup depends on `lastActivity`

### Step 6: Review channel mode activation
Read:
- `TelegramOrderBot`
- `WhatsAppWebhookController`
- `OpenClawWebhookController`

Confirm the mode logic:
- `openclaw` enables OpenClaw endpoints
- `telegram` enables Telegram bot only
- `all` enables both where intended
- Telegram direct mode also requires a non-empty token

### Step 7: Review OMS alignment
Read:
- `OmsApiController`
- `OmsDashboardController`
- `templates/dashboard.html`

Look for:
- entity/template field compatibility
- revenue aggregation correctness
- status update flow correctness
- whether the dashboard can render empty orders without null issues

### Step 8: Review test coverage and gaps
Read and run:
- `OrderProcessingServiceTest`
- `OrderRepositoryTest`
- `AgenticOrderManagerApplicationTests`

Current coverage verifies:
- app context loads
- Claude confirmation block parsing persists orders
- helpful fallback when Claude key is missing
- pending reminder query returns only overdue pending orders

Current remaining manual/integration concerns:
- live Anthropic response behavior
- live OpenClaw `/hooks/agent` contract
- live Telegram and WhatsApp channel behavior
- production-grade persistence/database migration strategy

### Step 9: Review likely extension points
If continuing the project, likely next improvements are:
- add Flyway or Liquibase migrations
- add DTOs for API responses instead of exposing JPA entities directly
- add integration tests around webhook controllers
- add structured validation around Claude confirmation JSON
- persist conversation history if horizontal scaling is needed
- externalize OpenClaw/Claude integration tests into profile-based test suites

---

## Known Non-Blocking Limitations

- H2 is development-only persistence
- Conversation sessions are in-memory only
- Catalog refresh updates in-memory catalog only
- OpenClaw config contains placeholders by design
- Direct Telegram/WhatsApp flows still need real credentials and platform setup

---

## Recommended Next Steps

1. Replace placeholder credentials
2. Run OpenClaw with the provided config files
3. Test `POST /webhook/openclaw/message` with a real token
4. Verify outbound delivery through `/hooks/agent`
5. Decide whether PostgreSQL + schema migrations should replace H2 for persistent environments
6. Add controller-level integration tests for webhook security and reminder delivery behavior

---

## Documentation Notes

- `README.md` is now the primary project documentation
- `HELP.md` is retained only as a compatibility pointer


