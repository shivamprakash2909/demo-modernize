# ADR-001: Target Platform, Hosting & Appendix A Conflict Resolutions

- **Status:** Accepted
- **Date:** 2026-12-19
- **Context:** The assignment (Appendix A) flags five documented conflicts across design notes and sync summaries that must be resolved explicitly before building.

## Decisions

1. **WildFly & JDK Line (Appendix A #5):**
   - **Decision:** Use **WildFly 26.1.3.Final on Amazon Corretto 8** with Java 8 language level (`maven.compiler.release=8` / `source=1.8`, `target=1.8`).
   - **Difference from reference:** Reference Compose notes cite WildFly 27.x on JDK 17 (`jakarta.*`), whereas the programme target decided on 17 Dec 2026 is WildFly 26.1 on Corretto 8 (`javax.*` EE 8). All dependencies (Spring 5.3.x, CXF 3.5.x, Artemis JMS 2.31.2 client/RAR, Temporal SDK 1.25.x, Log4j2 2.23.x) are pinned to Java 8 / `javax.*`-compatible versions.

2. **Handler Pattern vs DB-in-Activity (Appendix A #4):**
   - **Decision:** Every workflow step with side effects (DB reads/writes, SOAP calls, Artemis publishes) lives in a **Handler** inside `eflow-web`. Activity implementations in `eflow-temporal-worker` are **thin synchronous REST callers** only.
   - **Trade-off:** Adds one local HTTP hop per activity execution, in exchange for keeping all domain logic, DAOs, and broker connections in one web tier matching production eFlow.

3. **Worker Hosting (Appendix A #2):**
   - **Decision:** Deploy `eflow-temporal-worker` as its **own separate WildFly 26.1 application container** (`eflow-worker`, port `8082`, health endpoint only), separate from `eflow-web` (`8081`).
   - **Rationale:** Decouples workflow/activity polling and scaling from web/JMS/Kafka intake while honoring the two-WAR WildFly deployment model. (To be formally defended with failure-isolation tests in the Complex track.)

4. **TIBCO Rendezvous Replacement (Appendix A #1):**
   - **Decision:** Record the 11 Dec 2026 working decision that **SOAP web services replace TIBCO Rendezvous** (with explicit fan-out to both former subscribers and durable failure logging), rather than keeping RV on-premises or migrating to Kafka. Confirmed for `WF-09` in the Medium track.

5. **Scope / Workflow Count (Appendix A #3):**
   - **Decision:** Scope this training migration to the **9 catalogued JPDs (`WF-01`–`WF-09`) + WLS intake tier** provided in `eflow-legacy-package` (confirming 181 vs 89 production counts with the programme facilitator outside the training sandbox).
