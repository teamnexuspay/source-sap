# Source SAP (Settlement Access Provider)

**Source Settlement Access Provider** (2021 blueprint: Source Liquidity Provider). **Indirect participant (an IPS member).** Holds the FXP's EUR account in the source IPS and receives the credit (step 3). Screens for sanctions. Acts as the FXP's correspondent.

> Holds the FXP's account inside the source IPS, so the FXP can receive source-currency funds from Source PSPs without being a member of that IPS.

Part of the **NexusPay** proof of concept: a multilateral instant cross-border payment scheme that implements the BIS Innovation Hub **Project Nexus** specification on **Hyperledger Fabric**. Each participant in a Nexus payment is a separate repository.

**Status:** prototype implementation · **Owner:** NexusPay Technical Operator · **Contact:** teamnexuspay@gmail.com

---

## 1. Where this repo fits

| Repo | Participant |
|---|---|
| [`nexuspay-gateway`](https://github.com/teamnexuspay/nexuspay-gateway) | NexusPay hub: Drunix ledger platform (a Hyperledger Fabric fork), the `nexuspay` chaincode, the Source and Destination Gateways and the network configuration ([`nexuspay-network/`](https://github.com/teamnexuspay/nexuspay-gateway/tree/main/nexuspay-network)) |
| [`source-psp`](https://github.com/teamnexuspay/source-psp) | Source PSP |
| [`source-ips-operator`](https://github.com/teamnexuspay/source-ips-operator) | Source IPS Operator |
| [`fxp`](https://github.com/teamnexuspay/fxp) | FX Provider (FXP) |
| [`source-sap`](https://github.com/teamnexuspay/source-sap) | Source SAP **← this repo** |
| [`destination-ips-operator`](https://github.com/teamnexuspay/destination-ips-operator) | Destination IPS Operator |
| [`destination-sap`](https://github.com/teamnexuspay/destination-sap) | Destination SAP |
| [`destination-psp`](https://github.com/teamnexuspay/destination-psp) | Destination PSP |

**The 13-step payment** (2024 worked example in the spec: EUR → SGD, €100 debited, rate 1.3774, S$135 credited). NexusPay holds no funds: it coordinates two domestic instant payments (steps 3 and 11), and the chaincode confirms within 60 seconds or reverses.

```mermaid
sequenceDiagram
    participant SP as Source PSP
    participant SI as Source IPS
    participant SS as Source SAP (FXP's EUR a/c)
    participant N as NexusPay gateways (Fabric)
    participant FX as FXP
    participant DI as Destination IPS
    participant DS as Destination SAP (FXP's SGD a/c)
    participant DP as Destination PSP
    Note over SP,DP: Before step 1: reference data, quotes, acmt.023/acmt.024 proxy resolution, Sender confirms
    SP->>SP: 1. Debit Sender €100 (keeps €1.50 fee)
    SP->>SI: 2. pacs.008
    SI->>SS: 3. Settle €98.50: Source PSP → FXP's EUR account
    SI->>N: 4. Forward pacs.008 to the Source Gateway
    N->>N: 5. Look up quote, apply 1.3774 → S$135.67, transform agents
    N->>DI: 6. Forward pacs.008 to the Destination IPS
    DI->>DS: 7. Send to the Destination SAP for review
    DS-->>DI: 8. FXP has the funds: approve payout
    DI->>DP: 9. pacs.008 for acceptance
    DP-->>DI: 10. Accept
    DI->>DP: 11. Settle S$135.67: FXP's SGD account → Destination PSP
    DP->>DP: 12. Deduct S$0.67 fee, credit Recipient S$135
    DP-->>SP: 13. pacs.002 back via Destination IPS → NexusPay → Source IPS, Sender told
    N-->>FX: Payment notification (callback)
```

## 2. Role

A Settlement Access Provider is a member of the IPS that provides accounts to FXPs (or foreign PSPs) that are not themselves members. In the **source** country, the SAP's FXP account is **credited** when the Source IPS settles a Nexus payment (**step 3**, €98.50 in the example): Source PSP pays, FXP receives, via the SAP. The 2021 blueprint called this role the Source Liquidity Provider.

**How it connects:** the domestic IPS calls this service to review payments and notify it of final statuses; the FXP uses its balance, statement, and instruction APIs. It does not connect to NexusPay directly.

## 3. Responsibilities

1. Onboard the FXP: open its account, KYC/AML, agree limits.
2. Accept credits to the FXP account from the Source IPS for each Nexus payment (identified in `pacs.008` as Intermediary Agent / Intermediary Agent Account).
3. **Screen for sanctions** within the time budget before accepting the credit (step 3).
4. Act as the FXP's **correspondent** in the source country: the FXP is not an IPS member, so the SAP holds and moves its EUR on its behalf.
5. Provide balances and statements to the FXP; execute sweeps/withdrawals on FXP instruction.
6. Reverse credits when the IPS reverses the source leg (RJCT).

## 4. Interfaces

| Direction | Interface | Purpose |
|---|---|---|
| From Source IPS | Settlement notifications / `pacs.008` copy | Credit FXP account for each payment |
| From Source IPS | Reversal notifications | Undo credit on reject |
| To FXP | Balance and statement API | Liquidity management, reconciliation |
| From FXP | Sweep / withdrawal instruction | Move funds out of the FXP account |

## 5. Data contract

Source of truth: **Nexus Message Specifications** (`2026-10-29-Nexus-Message-Specifications-final.xlsx`, Nexus Message Guidelines, all messages in draft), extracted to [`contracts/`](contracts/): `CONTRACTS.md` (required fields and reject rules per message) and one CSV per message and direction. The guidelines govern **IPSO ↔ Nexus** messages; for this PoC every IPSO also applies them to its own PSPs and SAPs, so all repos share one data model. Status legend (CPMI): **M** mandatory · **RC** recommended · **C** conditional · **O** optional · **N** must not be present (rejected).

| Message / field | Meaning for the Source SAP |
|---|---|
| `pacs.008` `InstdAgt` | **Source SAP** is the Instructed Agent on the source leg (`InstgAgt` = Source PSP) |
| `pacs.008` `IntrmyAgt1` / `IntrmyAgt1Acct` | Identifies the Source SAP and the **FXP's EUR account** it holds; credited at step 3 with `IntrBkSttlmAmt` (€98.50 in the example) |
| `pacs.008` `PrvsInstgAgt1` (destination leg) | Set to the Source SAP so the destination side can see who funded the source leg |
| `pacs.002` | On `RJCT` the Source IPS reverses step 3; the SAP reverses the credit (same UETR) |

The PSP/SAP-to-IPS format is up to the IPSO; in this PoC the Source IPS passes the Nexus `pacs.008` fields above to the SAP so it can **screen** the payment (debtor name, town, country; creditor details) before accepting the credit.

**Schemas to read:** the source-leg [`pacs.008` inbound XSD](contracts/xsd/pacs.008.001.13_Nexus_inbound.xsd) ([sample](contracts/samples/pacs.008.001.13_inbound.xml): `InstdAgt` and `IntrmyAgt1` = Source SAP, `IntrmyAgt1Acct` = FXP's EUR account) and the daily [`camt.054`](contracts/xsd/camt.054.001.13_Nexus_outbound.xsd) via the Source IPS.

**Rules from the XSDs that matter here:**

- The `IntrmyAgt1Acct` value (the FXP's EUR account) is what the Source IPS credits at step 3; if a PSP omits it, Nexus takes it from the quote, so the account registered with the FXP's quotes must match the SAP's books.
- On the destination leg Nexus copies the Source SAP and the FXP's EUR account into `PrvsInstgAgt1` / `PrvsInstgAgt1Acct`, so the destination side can trace who funded the payment.

## 6. Flows to implement

1. **Credit leg:** IPS settles Source PSP → FXP account at SAP; SAP books and confirms.
2. **Reversal:** on RJCT the IPS reverses; SAP reverses the booking.
3. **FXP servicing:** statements, balance alerts, sweeps.

## 7. Data it owns

- FXP accounts and ledger entries keyed by UETR.
- Limits and onboarding records for each FXP.

## 8. Errors, exceptions and timeouts

- Credit received for an unknown FXP account → reject to the IPS within the window.
- Reversal without a matching credit → flag for investigation.

## 9. On NexusPay (Hyperledger Fabric)

- The Source SAP is **not** a Fabric organisation in the PoC; its role is visible on the ledger through the `pacs.008` intermediary agent fields.
- Fees and revenue for SAPs are agreed bilaterally with FXPs, outside the scheme fee.

## Shared rules (apply to every repo)

| Rule | Requirement |
|---|---|
| Message standard | ISO 20022 2025 release: `pacs.008.001.13`, `pacs.002.001.15`, `acmt.023.001.04`, `acmt.024.001.04`, `pacs.028.001.06`, `camt.054.001.13`, `camt.056.001.11`, `camt.029.001.13`, `admi.002.001.01`, `admi.004.001.02` (`pacs.004.001.14` defined for future use only). Validate against the Nexus inbound/outbound XSDs. |
| Message ID | 35 characters: `YYYYMMDD` + `N` + `X` + type (`PS08`, `PS02`, `PS28`, `AC23`, `AC24`, `CA54`, `CA56`, `CA29`) + purpose digit (`1` default / proxy, `2` account verification) + 8-char sender sequence + 11-char sender ID (BIC-11 or Nexus-assigned) + `X`; date today or yesterday (UTC); unique per sender. |
| Payment ID | Every payment carries a **UETR** (UUID v4, RFC 4122), unchanged end to end and repeated in every `pacs.002` and any return. |
| Time | **UTC** in all messages, logs and APIs, millisecond precision `YYYY-MM-DDThh:mm:ss.sssZ`; numeric offsets are rejected. |
| Codes | ISO 20022 External Code Set only, in `<Cd>` (status, reason, proxy type, purpose). `<Prtry>` is rejected. |
| One payment per message | `NbOfTxs` = 1; `ChrgBr` = `DEBT`; two `ChrgsInf` lines (Source PSP fee, Destination PSP fee). |
| Character set | Restricted Latin set (CPMI). Identifiers must not start/end with `/` or contain `//`. |
| Timing | The NexusPay chaincode enforces a **60-second** end-to-end window for a payment. Every hop must respond well inside it. |
| Fees | Fully transparent: debit amount, effective FX rate, Destination PSP deducted fee (computed in advance) and credit amount are known before the Sender confirms. |
| Security (direct connections) | mTLS with OAuth2 client credentials bound to the certificate, per-API scopes, RFC 9421 message signatures (`rsa-pss-sha512`), `Content-Digest: sha-512`. On NexusPay the client certificate maps to a Fabric MSP identity. |
| Async semantics | `202 Accepted` means "received for processing", never "payment succeeded". The business answer arrives later as its own message. An XSD failure is refused with **HTTP 400**. |
| Personal data | Keep it out of logs and reports; operations APIs never return personal data. |

## 10. Technology stack and repository layout

Java 25 service; an indirect participant reached through the Source IPS. The stack is the same in every NexusPay participant repo, so code and people can move between them.

| Area | Choice |
|---|---|
| Language | **Java 25** (LTS); records, sealed types and virtual threads are fine to use. |
| Build | **Gradle 9.4** through the wrapper (`./gradlew`), Kotlin DSL, versions in `gradle/libs.versions.toml`. No Maven. |
| Framework | **Spring Boot 4.2** (Spring Framework 7): MVC, validation, and actuator. |
| ISO 20022 | Java classes generated from the Nexus XSDs in `contracts/xsd` with JAXB 4, plus XSD validation. |
| Database | PostgreSQL with Flyway in `prod`; in-memory H2 in `local`, `mock`, and `demo`. |
| Tests | JUnit 5 and contract tests replaying `contracts/samples`; no Docker required. |
| Local run | `buildAndRun.sh` or Gradle; PostgreSQL Compose is optional for prod-like runs only. |

**Layout**

```text
source-sap/
├── settings.gradle.kts        # include("service")
├── build.gradle.kts           # plugin versions and group; no code
├── gradle/libs.versions.toml  # one place for versions
├── gradlew, gradlew.bat, gradle/wrapper/
├── compose.yaml               # optional PostgreSQL for prod-like runs
├── Dockerfile, .dockerignore  # container image of the service for the cloud
├── .gitignore, .gitattributes
├── contracts/                 # contract files only (no code)
│   ├── xsd/                   # the 17 Nexus XSDs
│   ├── samples/               # one valid sample message per XSD
│   ├── CONTRACTS.md, csv/, nexus_message_spec.json   # rules from the Nexus Message Specifications
│   └── tools/                 # Python: validate.py, gen_samples.py (no JDK needed)
├── service/                   # Spring Boot 4 application
│   ├── build.gradle.kts
│   ├── src/main/java/com/nexuspay/sourcesap/
│   │   ├── SourceSapApplication.java
│   │   ├── iso20022/      # Nexus ISO 20022 code (same in every repo): XsdValidator, IsoXml, MessageIds, ExchangeRates, ...
│   │   ├── config/        # XsdValidator bean
│   │   ├── nexus/         # GET /api/nexus/messages: wiring check
│   │   ├── accounts/      # FXP accounts, ledger
│   │   ├── ipsconnector/  # inbound domestic-payment integration
│   │   └── fxpapi/        # balances, statements, sweeps
│   ├── src/main/resources/
│   │   ├── application.yaml
│   │   └── db/migration/V1__message_log.sql   # audit log of every ISO 20022 message
│   └── src/test/java/...       # profile startup and contracts/samples tests
└── docs/
```

### Modes

| Profile | Database | Next-service calls | Request headers |
|---|---|---|---|
| `local` | In-memory H2 | None; the domestic IPS calls the SAP endpoint inside this service. | No header uses local mock mode. |
| `mock` | In-memory H2 | None; this is the test mode. | `X-Test-Mode: true` selects test mode for one request. |
| `demo` | In-memory H2 | No outgoing call: the domestic IPS calls this service for payment review. | No header uses live mode; `X-Demo-Mode: true` marks one request as demo. |

Both headers are echoed on responses when supplied. `X-Processing-Mode` and the response body's `mode` report the effective mode. The service validates inbound ISO 20022 XML and returns HTTP 400 for an invalid message. Accepted messages are stored with their mode.

The payment-review endpoint is `POST /iso20022/pacs008`. This participant is called by the domestic IPS; it has no outbound next-service client to switch between HTTP and a stub.

```bash
./buildAndRun.sh --profile local
./buildAndRun.sh --profile mock
./buildAndRun.sh --profile demo

# Equivalent direct Gradle runs:
SPRING_PROFILES_ACTIVE=local ./gradlew --no-daemon --no-configuration-cache :service:bootRun
SPRING_PROFILES_ACTIVE=mock ./gradlew --no-daemon --no-configuration-cache :service:bootRun
SPRING_PROFILES_ACTIVE=demo ./gradlew --no-daemon --no-configuration-cache :service:bootRun

# Build/test and contract validation without starting the service:
./buildAndRun.sh --build-only

# Swagger, API docs, and readiness:
http://localhost:8084/swagger-ui/index.html
http://localhost:8084/v3/api-docs
http://localhost:8084/actuator/health/readiness
```

### Build and deploy

GitHub Actions runs Gradle build/tests, local-profile smoke checks, contract validation, CodeQL, dependency review, and OWASP ZAP. AWS CodeBuild builds and pushes the backend-only image to ECR as `135002446852.dkr.ecr.ap-southeast-2.amazonaws.com/nexuspay/source-sap-backend:<commit>`, and emits `imagedefinitions.json`.

The Kubernetes manifests are in [`k8s/source-sap/`](k8s/source-sap/). They deploy one backend replica in the `source-sap` namespace, expose only the backend, use the readiness/liveness actuator probes, and reference a database ExternalSecret. The prototype deployment uses the `demo` profile and H2; PostgreSQL credentials are only used by the `prod` profile.

```bash
./gradlew --no-daemon --no-configuration-cache :service:build
docker build -t source-sap .
kubectl apply -f k8s/source-sap/
```

`Dockerfile` uses JDK 25 to build and a non-root JRE 25 runtime. Its default profile is `demo`.

| Environment variable | Used by | Purpose |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | all | `local`, `mock`, `demo`, or `prod`; Kubernetes prototype defaults to `demo`. |
| `PORT` | all | HTTP port; defaults to `8084`. |
| `DB_URL` | `prod` only | PostgreSQL JDBC URL. |
| `DB_USERNAME` | `prod` only | PostgreSQL username. |
| `DB_PASSWORD` | `prod` only | PostgreSQL password, supplied from a secret. |

`compose.yaml` contains only optional PostgreSQL for prod-like runs. `local`, `mock`, and `demo` need neither Docker nor PostgreSQL.

**Contract files and code.** `contracts/` holds only the contract files. The code that uses them is the `iso20022` package inside the service; the build generates Java classes from `contracts/xsd` and copies the XSDs into the jar. The package gives you:

- generated classes per XSD, e.g. `iso20022.pacs008.inbound.Document`, read and written with `IsoXml.read` / `IsoXml.write` (both validate against the XSD);
- `XsdValidator`: picks the XSD from the message namespace and direction (an invalid inbound message means HTTP 400);
- `MessageIds`, `VerificationIds`, `Uetrs`, `NexusTime`: the 35-character IDs, UUID v4 and UTC millisecond timestamps;
- `ExchangeRates`: exactly 8 decimals for `PreAgrdXchgRate`, and destination amount rounded half-up (EUR 98.50 × 1.37740000 = SGD 135.67);
- `PaymentStatus`: the pacs.002 statuses and how Nexus forwards them (ACWP becomes ACCC; PDNG is not forwarded).

The `contracts/` folder and the `iso20022` package are the same in every participant repo (only the package prefix differs). When the shared rules change, update all of them together.

## 11. Milestones

1. FXP account ledger.
2. Settlement connector to the Source IPS.
3. FXP statement/balance API.
4. Reversals and reconciliation.

## 12. Acceptance criteria (definition of done)

- Every settled payment credits the right FXP account once, keyed by UETR.
- Rejected payments leave no residual balance.
- FXP statements reconcile with the IPS journal.

## 13. References

- NexusPay: Overview and Technical Specification (project document): https://claude.ai/artifact/K7BPGGMjGQBtAJqWFsUkBd
- Spec sections 11.5 (Settlement access provision), 11.4 (Payment processing)
- Nexus Payments Docs: https://docs.nexusglobalpayments.org
- Message guidelines and XSDs: https://docs.nexusglobalpayments.org/messaging-and-translation/message-guidelines-excel
- Data contract extract: [`contracts/CONTRACTS.md`](contracts/CONTRACTS.md), from `2026-10-29-Nexus-Message-Specifications-final.xlsx`
