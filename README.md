# Source SAP (Settlement Access Provider)

**Source Settlement Access Provider** (2021 blueprint: Source Liquidity Provider). **Indirect participant (an IPS member).** Holds the FXP's EUR account in the source IPS and receives the credit (step 3). Screens for sanctions. Acts as the FXP's correspondent.

> Holds the FXP's account inside the source IPS, so the FXP can receive source-currency funds from Source PSPs without being a member of that IPS.

Part of the **NexusPay** proof of concept: a multilateral instant cross-border payment scheme that implements the BIS Innovation Hub **Project Nexus** specification on **Hyperledger Fabric**. Each participant in a Nexus payment is a separate repository.

**Status:** specification, ready for implementation · **Owner:** NexusPay Technical Operator · **Contact:** teamnexuspay@gmail.com

---

## 1. Where this repo fits

| Repo | Participant |
|---|---|
| `nexuspay-network` (repo 1, link to be added) | NexusPay gateway, Fabric network and chaincode |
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

**How it connects:** to the **Source IPS** as a domestic participant (`source-ips-operator`) and to the FXP (`fxp`) for statements and instructions. It does not connect to NexusPay directly.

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

**Schemas to read:** the source-leg [`pacs.008` inbound XSD](contracts/src/main/resources/nexus/xsd/pacs.008.001.13_Nexus_inbound.xsd) ([sample](contracts/src/test/resources/samples/pacs.008.001.13_inbound.xml): `InstdAgt` and `IntrmyAgt1` = Source SAP, `IntrmyAgt1Acct` = FXP's EUR account) and the daily [`camt.054`](contracts/src/main/resources/nexus/xsd/camt.054.001.13_Nexus_outbound.xsd) via the Source IPS.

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
| Framework | **Spring Boot 4.1** (Spring Framework 7): web, validation, actuator, security. |
| ISO 20022 | **`nexuspay-contracts`**, the `contracts/` module (see below): Java classes generated from the 17 Nexus XSDs with JAXB 4, plus XSD validation and the Nexus rules. |
| Link to its IPS | Spring `RestClient` over mTLS to the Source IPS operator (no Fabric: this participant is indirect). |
| Data | PostgreSQL 18 with Flyway migrations. |
| Tests | JUnit 5, Testcontainers (PostgreSQL), and contract tests that replay the samples in `contracts/src/test/resources/samples`. |
| Local run | Docker Compose (`compose.yaml`). |

**Layout**

```text
source-sap/
├── settings.gradle.kts        # include("contracts", "service")
├── build.gradle.kts           # Java 25 toolchain for every subproject
├── gradle/libs.versions.toml  # one place for versions
├── gradlew, gradlew.bat, gradle/wrapper/
├── compose.yaml               # PostgreSQL 18 (started by bootRun)
├── .gitignore, .gitattributes
├── contracts/                 # Gradle module: nexuspay-contracts library
│   ├── build.gradle.kts
│   ├── src/main/java/com/nexuspay/contracts/   # IsoXml, XsdValidator, MessageIds, ExchangeRates, ...
│   ├── src/main/resources/nexus/xsd/          # the 17 Nexus XSDs
│   ├── src/test/java/...
│   └── src/test/resources/samples/            # one valid sample per XSD
├── service/                   # Spring Boot 4 application
│   ├── build.gradle.kts
│   ├── src/main/java/com/nexuspay/sourcesap/
│   │   ├── SourceSapApplication.java
│   │   ├── config/        # XsdValidator bean (shared contract)
│   │   ├── nexus/         # GET /api/nexus/messages: wiring check
│   │   ├── accounts/      # FXP accounts, ledger
│   │   ├── ipsconnector/  # link to source-ips-operator
│   │   └── fxpapi/        # balances, statements, sweeps
│   ├── src/main/resources/
│   │   ├── application.yaml
│   │   └── db/migration/V1__message_log.sql   # audit log of every ISO 20022 message
│   └── src/test/java/...       # contract test over the samples + full start with Testcontainers
├── docs/
│   └── contracts/             # CONTRACTS.md, per-message CSVs, spec extract (JSON)
└── tools/                     # Python: validate.py, gen_samples.py (no JDK needed)
```

**Build and run**

```bash
./gradlew build              # both modules: JAXB classes, compile, all tests (Docker needed)
./gradlew :service:bootRun   # starts PostgreSQL (compose.yaml) and the service on http://localhost:8084
curl localhost:8084/api/nexus/messages   # the 17 Nexus profiles, proves the wiring
```

**The contracts module.** `contracts/` is an ordinary Gradle module of this build, next to `service/`, and builds a jar named `nexuspay-contracts`. The service depends on it with `implementation(project(":contracts"))`. The XSDs are its resources and the samples its test resources, so the jar carries the XSDs and needs no file paths. It gives you:

- generated classes per XSD, e.g. `com.nexuspay.contracts.iso.pacs008.inbound.Document`, read and written with `IsoXml.read` / `IsoXml.write` (both validate against the XSD);
- `XsdValidator`: picks the XSD from the message namespace and direction (an invalid inbound message means HTTP 400);
- `MessageIds`, `VerificationIds`, `Uetrs`, `NexusTime`: the 35-character IDs, UUID v4 and UTC millisecond timestamps;
- `ExchangeRates`: exactly 8 decimals for `PreAgrdXchgRate`, and destination amount rounded half-up (EUR 98.50 × 1.37740000 = SGD 135.67);
- `PaymentStatus`: the pacs.002 statuses and how Nexus forwards them (ACWP becomes ACCC; PDNG is not forwarded).

The same module is in every participant repo. When the shared rules change, update all of them together, or later publish it once (for example to GitHub Packages) and depend on the published version.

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
- Data contract extract: [`docs/contracts/CONTRACTS.md`](docs/contracts/CONTRACTS.md), from `2026-10-29-Nexus-Message-Specifications-final.xlsx`
