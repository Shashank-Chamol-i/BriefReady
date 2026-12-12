# BriefReady — Pre-Work Scoping Studio & Client Quick-Fill Portal

**BriefReady** turns messy, ambiguous client messages (from WhatsApp, Slack, email, or screenshots) into a grounded, verifiable engineering scope and a shareable, zero-friction client clarification form—without hallucinating unstated requirements.

> **Live Demo:** `https://briefready-kz4m.onrender.com/` *(Hosted on Render Free Tier — please allow ~45 seconds for cold-start wake-up on the first visit)*  
> **Zero Login Required:** Open the link and click any sample preset to run an end-to-end scope audit immediately.

---

## Why BriefReady?

Freelancers, agencies, and independent builders regularly receive vague kickoff messages like *"Can you rebuild our dashboard and connect Stripe by next week?"*. Standard AI summarizers silently invent page counts, tech stacks, and deadlines to fill gaps—creating hidden scope creep before coding even starts.

BriefReady enforces **strict anti-hallucination guardrails**:
1. **Separates Fact from Ambiguity:** Every `CONFIRMED` requirement is anchored to an exact verbatim substring inside the client's original text.
2. **Locks Unknowns as `To be confirmed`:** Unstated details (page counts, hosting, design assets, API specs, timelines) are explicitly flagged as `To be confirmed` (`TBC`) rather than guessed.
3. **Closes the Loop with the Client:** Generates a tokenized, non-blocking `/reply.html?token=...` link so clients can clarify open questions in 30 seconds without creating an account.

---

## Key Features

* **3-Pane Scoping Studio (`index.html`):**
  * **Pane 1 — Client Input & Verbatim Grounding:** Paste raw text or upload chat/email screenshots (client-side OCR via **Tesseract.js v5**), then view inline green (`CONFIRMED`) and amber (`UNCLEAR`) highlights pinned to exact character offsets.
  * **Pane 2 — Scope & Risk Audit:** Classifies engagement type (`GREENFIELD_BUILD`, `EXISTING_FRONTEND`, `EXISTING_BACKEND`, `EXISTING_FULLSTACK`), groups items across 6 engineering layers (`FRONTEND`, `BACKEND`, `ASSETS_ACCESS`, `DEPLOYMENT`, `TIMELINE`, `DEFINITION_OF_DONE`), and provides 1-click fallback suggestion chips.
  * **Pane 3 — Editable Brief & Checklist:** Live Brief Readiness Score (`0–100%`), inline-editable draft brief (`contenteditable`), interactive deliverables checklist persisted in `localStorage`, and 1-click Markdown (`.md`) / clipboard export.
* **Client Quick-Fill Form (`reply.html?token=...`):**
  * Mobile-friendly, zero-login client portal featuring 1-tap quick-pick answer chips and a *"Not sure yet — need your advice"* toggle on every question.
* **Two-Way Live Sync (`↻ Sync Client Reply`):**
  * Pulls submitted client responses directly back into the builder's brief, resolves `To be confirmed` items, and recalculates the Brief Readiness Score.

---

## Tech Stack & Architecture

| Layer | Technology |
| :--- | :--- |
| **Backend** | Java 21, Spring Boot (Spring Web MVC, Spring Data JPA, Spring `RestClient`) |
| **AI Extraction** | GroqCloud Chat Completions API (`openai/gpt-oss-20b`, `temperature: 0.1`, `json_object` mode) + deterministic Java fallback |
| **Anti-Hallucination Engine** | Custom `QuoteVerifierService` (exact substring verification & `startIndex`/`endIndex` offset mapping) |
| **Frontend & OCR** | Self-contained HTML5, CSS3 Grid, ES6+ JavaScript, `Tesseract.js v5` |
| **Database** | Embedded H2 Database (`jdbc:h2:mem:briefreadydb`) for tokenized `/reply/{token}` sessions |
| **Deployment** | Multi-stage Docker (`maven:3.9-eclipse-temurin-21-alpine` → `eclipse-temurin:21-jre-alpine`) on Render |

### How Anti-Hallucination Works (`QuoteVerifierService`)
1. The LLM extracts candidate requirements along with an `exactQuote` string from the client's message.
2. `QuoteVerifierService` strips any reasoning/markdown wrappers and searches the raw client string for `exactQuote`.
3. Verified quotes receive exact `[startIndex, endIndex]` character coordinates for UI highlighting.
4. Any claim whose quote cannot be verbatim-matched in the source text is automatically downgraded from `CONFIRMED` to `UNCLEAR`, ensuring the builder never mistakes AI assumptions for client commitments.

---

## Project Structure

```text
BriefReady/
├── Dockerfile                  # Multi-stage Java 21 Maven build & lightweight JRE runtime
├── .dockerignore
├── pom.xml                     # Spring Boot dependencies
└── src/
    └── main/
        ├── java/com/example/briefReady/
        │   ├── BriefReadyApplication.java
        │   ├── contorller/
        │   │   └── BriefAuditController.java   # REST endpoints (/api/v1/briefs/analyze, /api/v1/reply/{token})
        │   ├── dto/
        │   │   └── BriefDtos.java
        │   ├── model/                          # JPA entities for tokenized scoping sessions
        │   ├── repository/                     # Spring Data JPA repositories
        │   └── service/
        │       ├── GrokExtractionService.java  # GroqCloud RestClient integration & fallback engine
        │       └── QuoteVerifierService.java   # Deterministic verbatim substring verifier
        └── resources/
            ├── application.properties          # Externalized environment variables with safe defaults
            └── static/
                ├── index.html                  # 3-Pane Builder Scoping Studio
                └── reply.html                  # Tokenized Client Quick-Fill Form
