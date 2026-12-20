# ADR-002: Simple Tier Retry Policies, Intake Idempotency & Orchestration

- **Status:** Accepted (User-approved 2026-12-19)
- **Context:** Migrating `S-A` (`WF-01`), `S-B` (`WF-02`), and `S-D` (`OrderIntakeMdb`).

## Decisions

1. **WF-01 AddressValidation (`validateAddress`):**
   - **0 retries (`maximumAttempts = 1`)** with 500 ms SOAP HTTP receive timeout, preserving legacy `Wf01AddressValidation` and `AxisClientSupport` behaviour. SOAP faults and timeouts produce `FAILED / VALIDATION_UNAVAILABLE`.

2. **WF-02 OrderNotification (`publishNotification`):**
   - **Bounded retry (`maximumAttempts = 3`, initial backoff `200ms`, backoff coefficient `2.0`)**.
   - **Notification rule (Section 6.4):** Notification *is* the workflow's purpose (`notification_log` written `PENDING`/`FAILED`/`SENT`). After 3 failed attempts, the failure is routed to the Artemis dead-letter address (`DLQ`) and surfaced as `FAILED / NOTIFICATION_NOT_SENT` (logged as an intentional retry improvement over the legacy 1-attempt fail).

3. **S-D WLS Order Intake (`OrderIntakeListener`):**
   - Replaces `OrderIntakeMdb` swallow-and-ack (`W-01`, `W-02`, `W-03`) with:
     1. Parse & validate XML (`<webOrder>` or `<order>`). Unparseable XML throws a JMS listener exception so Artemis redelivers up to 3 times and moves the poison message to `DLQ`.
     2. Persist `orders` (and `order_history`) idempotently before starting workflows (DB-first rule).
     3. Start `WF-01 AddressValidation` followed by `WF-02 OrderNotification` using deterministic `workflowId` (`WF-01-<orderId>` / `WF-02-<orderId>`) with `WorkflowIdReusePolicy.ALLOW_DUPLICATE_FAILED_ONLY` / reject running duplicate. (Swaps cleanly to `WF-07 OrderToActivate` in Complex track.)
