# Source SAP (Settlement Access Provider)

**Source Settlement Access Provider** (2021 blueprint: Source Liquidity Provider). **Indirect participant (an IPS member).** Holds the FXP's EUR account in the source IPS and receives the credit (step 3). Screens for sanctions. Acts as the FXP's correspondent.

> Holds the FXP's account inside the source IPS, so the FXP can receive source-currency funds from Source PSPs without being a member of that IPS.

Part of the **NexusPay** proof of concept: a multilateral instant cross-border payment scheme that implements the BIS Innovation Hub **Project Nexus** specification on **Hyperledger Fabric**. Each participant in a Nexus payment is a separate repository.

**Status:** specification, ready for implementation · **Owner:** NexusPay Technical Operator · **Contact:** teamnexuspay@gmail.com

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

**How it connects:** to the **Source IPS** as a domestic participant (`source-ips-operator`), which asks it to review every Nexus payment in real time and tells it the final status; and to the FXP (`fxp`) for balances, statements and sweeps. It never exchanges payment messages with NexusPay directly (on NexusPay it is still a Fabric organisation, see §9), never talks to the Destination SAP, and does not notify the FXP of completed payments: NexusPay does that.

## 3. Responsibilities

1. Onboard the FXP: open its account, KYC/AML, agree limits.
2. **Confirm or reject every payment in real time** when the Source IPS asks (synchronous review, 5-second budget), and on accept credit the FXP account identified in `pacs.008` as Intermediary Agent / Intermediary Agent Account with exactly `IntrBkSttlmAmt`: **no deductions** (SAP fees are billed to the FXP separately).
3. **Screen for sanctions** within the time budget before accepting the credit (step 3).
4. Act as the FXP's **correspondent** in the source country: the FXP is not an IPS member, so the SAP holds and moves its EUR on its behalf.
5. Provide balances and statements to the FXP; execute sweeps/withdrawals on FXP instruction.
6. Reverse any FXP credit when the final `pacs.002` is RJCT. In a 4-step IPS (what `source-ips-operator` does: it settles before forwarding to Nexus) the SAP credits on accept, so an RJCT always means a reversal. In a 5-step IPS the SAP may credit at once or only on Nexus's positive answer, and reverses whatever it already credited.

## 4. Interfaces

The full contract, with XSD-valid samples, is [`service/src/main/resources/static/openapi.yaml`](service/src/main/resources/static/openapi.yaml), shown first on the service's Swagger page (`/swagger-ui.html`).

| Direction | Interface | Purpose |
|---|---|---|
| From Source IPS | `POST /iso20022/pacs008` (synchronous, 5 s) | Review the payment for the FXP (account, screening, limits). Answer 200 with a `pacs.002`: ACCC accepts and credits the FXP (pending); RJCT with a reason rejects. No answer in time or a non-2xx counts as a reject with `AB06`. |
| From Source IPS | `POST /iso20022/pacs002` (202) | NexusPay's final status: ACCC books the credit, RJCT reverses it (same UETR). |
| To FXP | `GET /v1/fxp-accounts`, `/v1/fxp-accounts/{id}`, `/v1/fxp-accounts/{id}/statement?date=` | Balances, low-balance threshold, daily statement keyed by UETR |
| From FXP | `POST /v1/fxp-accounts/{id}/sweeps` (with `Idempotency-Key`) | Move funds out of the FXP account |
| Anyone | `GET /v1/connectivity/heartbeat` | Liveness for the operator |

These match what `source-ips-operator` already calls (its `SapConnector`): the review is the Nexus inbound `pacs.008`, the operator reads `<TxSts>RJCT</TxSts>` and `StsRsnInf/Rsn/Cd` from the answer, and the final status is the Nexus outbound `pacs.002` it received.

**Modes** (to implement, the same as `source-ips-operator` and `source-psp`; every profile `local`, `mock`, `demo` uses an in-memory database):

| Mode | Marked by | Here |
|---|---|---|
| Mock | `X-Test-Mode: true` | The caller stubs this service, so the request never arrives; if it does, 400 `TE004 MOCK_NOT_ALLOWED`. |
| Demo | `X-Demo-Mode: true` | Real processing in a separate in-memory demo book. |
| Live | no header | Real processing in the live book. |

## 5. Data contract

Source of truth: **Nexus Message Specifications** (`2026-10-29-Nexus-Message-Specifications-final.xlsx`, Nexus Message Guidelines, all messages in draft), extracted to [`contracts/`](contracts/): `CONTRACTS.md` (required fields and reject rules per message) and one CSV per message and direction. The guidelines govern **IPSO ↔ Nexus** messages; for this PoC every IPSO also applies them to its own PSPs and SAPs, so all repos share one data model. Status legend (CPMI): **M** mandatory · **RC** recommended · **C** conditional · **O** optional · **N** must not be present (rejected).

| Message / field | Meaning for the Source SAP |
|---|---|
| `pacs.008` `InstdAgt` | **Source SAP** is the Instructed Agent on the source leg (`InstgAgt` = Source PSP) |
| `pacs.008` `IntrmyAgt1` / `IntrmyAgt1Acct` | Identifies the Source SAP and the **FXP's EUR account** it holds; credited at step 3 with `IntrBkSttlmAmt` (€98.50 in the example) |
| `pacs.008` `PrvsInstgAgt1` (destination leg) | Set to the Source SAP so the destination side can see who funded the source leg |
| `pacs.002` | On `RJCT` the Source IPS reverses step 3; the SAP reverses the credit (same UETR) |

The PSP/SAP-to-IPS format is up to the IPSO; in this PoC the Source IPS passes the Nexus `pacs.008` fields above to the SAP so it can **screen** the payment (debtor name, town, country; creditor details) before accepting the credit.

**Schemas to read:** the source-leg [`pacs.008` inbound XSD](contracts/xsd/pacs.008.001.13_Nexus_inbound.xsd) ([sample](contracts/samples/pacs.008.001.13_inbound.xml): `InstdAgt` and `IntrmyAgt1` = Source SAP, `IntrmyAgt1Acct` = FXP's EUR account) and the final status [`pacs.002` outbound XSD](contracts/xsd/pacs.002.001.15_Nexus_outbound.xsd). The daily `camt.054` goes to the Source IPS operator (for its reconciliation) and is not forwarded to the SAP; the SAP's own statement is its API above.

**Rules from the XSDs that matter here:**

- The `IntrmyAgt1Acct` value (the FXP's EUR account) is what the Source IPS credits at step 3; if a PSP omits it, Nexus takes it from the quote, so the account registered with the FXP's quotes must match the SAP's books.
- On the destination leg Nexus copies the Source SAP and the FXP's EUR account into `PrvsInstgAgt1` / `PrvsInstgAgt1Acct`, so the destination side can trace who funded the payment.

## 6. Flows to implement

1. **Review and credit:** the Source IPS sends the `pacs.008`; the SAP checks and screens, credits the FXP (pending) and answers ACCC, or answers RJCT with a reason, within 5 seconds.
2. **Final status:** ACCC books the credit; RJCT reverses it.
3. **FXP servicing:** statements, balance alerts, sweeps.

## 7. Data it owns

- FXP accounts and ledger entries keyed by UETR.
- Limits and onboarding records for each FXP.

## 8. Errors, exceptions and timeouts

- Review for an unknown or closed FXP account → RJCT `AC03` / `AC06`; screening hit → RJCT `RR04`; over the FXP's limit → `AM02`; all within the 5-second window (after it the operator rejects with `AB06` on its own).
- Final status for an unknown UETR → accept (202) and log for investigation.
- Reversal without a matching credit → flag for investigation.

## 9. On NexusPay (Hyperledger Fabric)

- The Source SAP is a **Fabric organisation** (`SourceSAPMSP`, seeded by `nexuspay-gateway`): it endorses its leg, and the FXP's account at the SAP is a ledger record the network operator verifies, so chaincode can route payments to it. Balances stay in the SAP's own books (this service).
- Payment messages still reach it through the Source IPS, not from NexusPay directly.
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
| Framework | **Spring Boot 4** (Spring Framework 7): web, validation, actuator. No OAuth or message signatures in the prototype. |
| ISO 20022 | The `iso20022` package in the service (see below): Java classes generated from the 17 Nexus XSDs in `contracts/xsd` with JAXB 4, plus XSD validation and the Nexus rules. |
| Link to its IPS | Plain HTTP for the prototype: the operator calls this service (see §4); this service makes no calls to it. |
| Data | Flyway migrations. In-memory H2 in the `local`, `mock` and `demo` profiles (to add); PostgreSQL 18 (`compose.yaml`) only for a later live deployment. |
| Tests | JUnit 5, contract tests that replay `contracts/samples`, a full start (Testcontainers PostgreSQL until the in-memory profiles land), and `OpenApiContractTest` (every XML sample in `openapi.yaml` passes its Nexus XSD). |
| Local run | Docker Compose (`compose.yaml`). |

**Layout**

```text
source-sap/
├── settings.gradle.kts        # include("service")
├── build.gradle.kts           # plugin versions and group; no code
├── gradle/libs.versions.toml  # one place for versions
├── gradlew, gradlew.bat, gradle/wrapper/
├── compose.yaml               # local PostgreSQL 18 (started by bootRun)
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
│   │   ├── ipsconnector/  # link to source-ips-operator
│   │   └── fxpapi/        # balances, statements, sweeps
│   ├── src/main/resources/
│   │   ├── application.yaml
│   │   └── db/migration/V1__message_log.sql   # audit log of every ISO 20022 message
│   └── src/test/java/...       # iso20022 tests over contracts/samples + full start with Testcontainers
└── docs/
```

**Build and run**

```bash
./gradlew build              # generates the classes from contracts/xsd, compiles, runs all tests (Docker needed)
./gradlew :service:bootRun   # starts PostgreSQL (compose.yaml) and the service on http://localhost:8084
curl localhost:8084/api/nexus/messages   # the 17 Nexus profiles, proves the wiring
```

**Run in the cloud.** `compose.yaml` is for local work only. For the cloud, the `Dockerfile` builds the service (JDK 25 + Gradle) into a small JRE 25 image that runs as a non-root user; push it to your registry and deploy it on any container platform (Kubernetes, ECS, Azure Container Apps, Cloud Run, ...) with a managed PostgreSQL.

```bash
docker build -t source-sap .
docker run -p 8084:8084 -e DB_URL=jdbc:postgresql://<host>:5432/source_sap \
  -e DB_USERNAME=<user> -e DB_PASSWORD=<secret> source-sap
```

| Setting | Environment variable | Default (local) |
|---|---|---|
| Database | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` (password from a secret) | `compose.yaml` database on port 5436 |
| HTTP port | `PORT` (set by platforms such as Cloud Run) | `8084` |
| Health probes | liveness `/actuator/health/liveness`, readiness `/actuator/health/readiness` | on |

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
