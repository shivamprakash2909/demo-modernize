# eFlow legacy package (training)

A fictional, generic order-management estate in two tiers, written the way the real WebLogic 10.3 / WLI estate was written. Everything here is a stand-in built for training: no real client code, names, hosts or credentials. WebLogic, WLI, TIBCO Rendezvous and Kafka 0.8 are SIMULATED (see the table below).

## Start here
1. Read this file, then ../ASSIGNMENT_EFlow_Migration_Project_WLS_WLI (the assignment).
2. Run both tiers once and read the output (commands below).
3. Read WORKFLOW-CATALOGUE.md (WLI tier) and the two legacy-debt registers. They are your inventory.
4. Copy CLAUDE.md.template into your target repositories and start the lifecycle in the assignment, section 11.

## What is inside
| Folder / file | What it is |
|---------------|------------|
| eflow-legacy-wli | The process tier. A small JPD engine (WLI stand-in) plus 9 workflows WF-01..WF-09 (Java 6 syntax), Spring 3.2, Axis 1.4 SOAP clients, Castor XML, DES credential util, embedded ActiveMQ classic as WebLogic JMS, H2, simulators for the downstream systems, a driver that runs 39 scenarios and compares them with golden JSON. |
| eflow-legacy-wls | The application-server tier. An order-intake message-driven bean and a stateless session bean (container simulated), a JNDI stand-in, a TIBCO RV simulator (subject pub/sub, fire-and-forget), a Kafka 0.8-style consumer with auto-commit, a scheduler stand-in, EJB / WebLogic descriptors, and 6 behaviour goldens. |
| compose/ | docker-compose.legacy.yml (broker for the legacy stack) - NOT run by the authors, see Verification. |
| CLAUDE.md.template | Working agreement to copy into your repos. |
| eflow-legacy-wls/LEGACY-DEBT-WLS.md, eflow-legacy-wli/LEGACY-DEBT.md | Known defects and smells, by id. |

## What is real and what is simulated
| Piece | Reality in this package |
|-------|-------------------------|
| WebLogic Server / EJB container | Simulated: plain Java gateway attaches the MDB; descriptors are documentation |
| WLI JPD engine | Simulated (jpd-lite): same concepts (nodes, correlation, timers, worklist, undo), not BEA software |
| WebLogic JMS | Embedded ActiveMQ 5.15 classic |
| TIBCO Rendezvous | Simulated in-process bus, same semantics that matter (subject wildcards, fire-and-forget) |
| Kafka | In-process log with an old-style auto-commit consumer. Not a real broker |
| Quartz | Stand-in (explicit tick) |
| Downstream systems (credit, inventory, network, billing, CRM) | Simulators with scenario policies |

## Running (needs JDK 8+ and Maven once)
```
cd eflow-legacy-wli && ./fetch-libs.sh          # one time, downloads third-party jars
ant compile run-driver                          # or see "Without Ant"
cd ../eflow-legacy-wls && ant run-demo
```
Without Ant (what the authors used): `./run-demo.sh` in eflow-legacy-wls, and for WLI compile `src` with javac against `lib/*` then run `com.lumenpoc.driver.Main`.

## Verification (honest status)
Run on a JDK 21 laptop on the authoring date:
- WLI: compiled with javac `--release 8`; driver ran 39 scenarios, 39 passed; two runs produced identical golden content (timing metadata excluded); the 34 goldens of the earlier eight workflows are identical to the original sample's.
- WLS: compiled; 6 scenarios, 6 passed; two runs identical; the order XML forwarded by the MDB was decoded successfully by the WLI tier's Castor codec.
- NOT run by the authors: the Ant build files (Ant was not installed), and the Docker Compose files (Docker was not installed). Treat them as unverified, and fix them if they fail - that is a legitimate first task.
- The two tiers are not wired through one live broker in this package; the WLS tier forwards to its own embedded broker's jms.OrderQueue. Joining them is part of the assignment.
