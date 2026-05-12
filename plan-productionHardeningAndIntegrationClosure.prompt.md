## Plan: Production Hardening and Integration Closure

This backlog is feasible, but several items are coupled and should be sequenced to avoid rework. Start with configuration and transport safety (`anthropic.model`, HTTP timeouts, profile split), then security and persistence foundations (PostgreSQL/Flyway, DB-backed order numbers, endpoint protection), then channel-path decisions and scraper validation. Keep one explicit "production mode" path, and treat "wire real credentials + end-to-end webhook round-trip" as an environment milestone requiring secret injection and external service availability.

### Steps
1. Externalize Claude model in `src/main/java/com/openclaw/service/OrderProcessingService.java` and add timeout-configured `RestTemplate` in `src/main/java/com/openclaw/config/AppConfig.java`.
2. Split config into profile files from `src/main/resources/application.properties`, moving real secrets to env-backed non-dev profiles.
3. Remove duplicate `src/test/java/com/openclaw/repository/OrderRepositoryIT.java` and retain `src/test/java/com/openclaw/repository/OrderRepositoryTest.java` as single source.
4. Add `@SpringBootTest` + `MockMvc` controller tests for webhook auth/reminder/dashboard around `src/main/java/com/openclaw/bot/openclaw/OpenClawWebhookController.java`, `src/main/java/com/openclaw/bot/openclaw/OrderReminderController.java`, and `src/main/java/com/openclaw/oms/OmsDashboardController.java`.
5. Introduce non-dev PostgreSQL + Flyway, and replace in-memory `orderCounter` in `src/main/java/com/openclaw/service/OrderProcessingService.java` with DB sequence-backed numbering.
6. Add persistent conversation storage replacing in-memory `src/main/java/com/openclaw/service/ConversationManager.java`, then enforce security on `/api/orders/**`, `/dashboard/**`, `/h2-console/**` via `SecurityFilterChain`.
7. Decide WhatsApp strategy by either wiring outbound Meta client in `src/main/java/com/openclaw/bot/whatsapp/WhatsAppWebhookController.java`/`src/main/java/com/openclaw/bot/whatsapp/WhatsAppReplyService.java` or removing `bot.mode=whatsapp`.
8. Validate and profile-gate scraper selectors in `src/main/java/com/openclaw/service/scheduling/CatalogRefreshService.java` with fixture-based contract tests; then run one real `/webhook/openclaw/message` round-trip.

### Further Considerations
1. Credentials milestone: Option A inject real secrets via env in `application-prod`; Option B `.env` + local profile; Option C CI secret store + deployment vars.
2. Telegram formatting: Option A keep no parse mode (safest now); Option B migrate to MarkdownV2 with escaping and add regression tests for `*` `/` `_`.
3. Persistence choice: Option A JPA-backed `ConversationSession`; Option B Redis for scale/TTL; Option C hybrid (Redis hot, DB audit).

