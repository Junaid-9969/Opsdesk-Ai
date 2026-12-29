# AI architecture

OpsDesk AI is designed so that **the application never depends on AI**: everything works with no provider, and AI only ever
*suggests* — a person always decides.

## What exists in this release

| Capability | State |
|---|---|
| AI status endpoint (`GET /api/v1/ai/status`) and the **clear "unavailable" state** in the UI | **Working.** With no provider the status says so and why |
| Knowledge-base suggestions while raising a ticket or reading one (`POST /ai/kb-recommendations`) | **Working, but not generative**: PostgreSQL full-text ranking over published articles. The response says `aiAssisted: false` so the UI never presents it as AI |
| Recurring-problem insights for team leads (`GET /ai/insights/recurring`) | **Working, but statistical**: real counts from the database for a period — tickets, top categories, top keywords, and *knowledge-base gaps* (recurring topics without an article). No model is involved and the page says so |
| Admin switches and limits (`ai.*` settings, `AI_CONFIGURE`) | **Working** (stored; they take effect once a provider exists) |
| Triage suggestion, ticket summary, suggested reply, natural-language search, **generative** insight interpretation | **Not implemented yet.** The endpoints exist and answer `503 AI_UNAVAILABLE` with an explanation. No fake output is ever produced |
| Provider adapter (the code that calls a language-model API) | **Not implemented yet** — the next milestone |

**Setting a provider or a key in this release does not switch anything on**: the status stays `UNAVAILABLE` until the adapter ships. (An administrator can still switch AI *off*, which shows `DISABLED`.)

This is a deliberate rule from the project brief: *no fake AI*. A screen that would need a model shows that it is unavailable; it never
shows invented text.

## Design for the provider (next milestone)

```mermaid
flowchart LR
    UI["Angular<br/>AI panels"] -->|"/api/v1/ai/*"| C["AiController<br/>(permission + quota)"]
    C --> S["Feature services<br/>triage, summary, reply, search, insights"]
    S -->|"redacted, bounded context"| P["AiProvider (interface)"]
    P --> A1["OpenAI-compatible HTTP adapter"]
    P --> A2["Mock provider<br/>tests / explicit demo mode only"]
    S --> U[("ai_usage<br/>quota + audit")]
```

Rules every feature must follow:

1. **Keys stay in the backend.** The key comes from `OPSDESK_AI_API_KEY`; no endpoint returns it; the frontend never calls a model.
2. **Unavailable is a first-class state.** No key, a disabled feature, an exhausted quota, a timeout or a provider error each map to a
   specific `503`/`429` with a human explanation; the rest of the page keeps working.
3. **AI suggests, people decide.** Output is never applied automatically: a suggested priority, reply or summary is shown with its
   provenance and an explicit *Use* / *Dismiss*; accepted use is audited.
4. **Least data.** Only the fields a feature needs are sent; e-mail addresses, phone numbers and similar tokens are redacted;
   internal notes are sent only to features for staff and only when the user may see them; text is length-limited.
5. **Untrusted content stays untrusted.** Ticket text is passed as *data*, clearly delimited from the instructions; model output
   is validated against a schema (for example, a suggested category must be one of the existing categories) and rendered as plain
   text/escaped Markdown, never as HTML.
6. **Bounded and observable.** Per-user limits per minute and per day (`ai.limit.*`), request timeout (`OPSDESK_AI_TIMEOUT`), and one
   `ai_usage` row per call (feature, user, outcome, token counts, latency; **no prompt text**).
7. **Mock only where it is labelled.** A mock provider may exist for automated tests and an explicit demo mode that is visibly marked in
   the UI; it is never the silent default.

## Configuration (already read by the backend)

| Variable | Meaning |
|---|---|
| `OPSDESK_AI_PROVIDER` | `none` (default). The adapter names reserved for the next milestone are `openai`, `anthropic` and `mock` |
| `OPSDESK_AI_BASE_URL`, `OPSDESK_AI_MODEL` | Endpoint and model of the provider |
| `OPSDESK_AI_API_KEY` | Secret; only from the environment |
| `OPSDESK_AI_TIMEOUT` | Per-request timeout (default `30s`) |
