# Knowledge base

Articles that answer recurring questions: written by agents, published by team leads and admins, read by everybody.
Everything described here is enforced by the backend (`com.opsdesk.kb`); the screens only mirror it.

## Who can do what

| Action | Employee | Agent | Team lead | Admin | Auditor |
|---|---|---|---|---|---|
| Read published articles for **everybody** (`ALL`) | yes | yes | yes | yes | no |
| Read published **staff** articles (`STAFF`) | no | yes | yes | yes | no |
| See drafts and archived articles | no | own only | all | all | no |
| Write an article (starts as a draft) | no | yes | yes | yes | no |
| Edit | no | own articles | any | any | no |
| Publish / unpublish, change the audience of a published article | no | no | yes | yes | no |
| Archive | no | own articles | any | any | no |
| Delete | no | own drafts | any | any | no |
| Vote "helpful / not helpful" (published and readable only) | yes | yes | yes | yes | no |
| See the revision history | no | own articles | any | any | no |

An article the caller may not read does not exist for them: the API answers `404`, never `403`.
The permission names behind the table are `KB_VIEW`, `KB_VIEW_STAFF`, `KB_EDIT` and `KB_PUBLISH`
(see `docs/permission-matrix.md`); the per-article rules live in `KbVisibility` and `KbLifecycle`.

## Lifecycle

```
DRAFT ──publish──▶ PUBLISHED ──archive──▶ ARCHIVED
  ▲                    │                     │
  └───── unpublish ────┴──── unpublish ──────┘      ARCHIVED ──publish──▶ PUBLISHED
```

* A new article is always a draft. Publishing sets the publication date; unpublishing clears it.
* An archived article cannot be edited (`422`); publish or unpublish it first.
* Every edit that changes something creates a **revision** (version 1 is stored when the article is created). Saving
  without changes creates nothing. Revisions can hold text that was removed on purpose, so only the author and
  publishers see them.
* Editors can send `baseVersion` (the version they started from). If the article has moved on, the update is refused
  with `409` instead of silently overwriting somebody else's change.
* Writes lock the article row (`FOR UPDATE`), so concurrent edits, publishing and votes are handled one after another.
* The audit trail records what happened and which fields changed, never the article text.

## Search

`GET /api/v1/kb/articles?q=...` uses PostgreSQL full-text search (generated `search_vector`, GIN index).
Title matches weigh most, then the summary and tags, then the body. Words are matched as prefixes, all words must
match, and punctuation or stop words alone match nothing. The excerpt returned with each hit is made from
`ts_headline`, then reduced to plain text (no HTML, no Markdown, no highlight markers) by `ExcerptCleaner`, so the UI can
show it safely. Filters: `categoryId`, `tag`, `status`, `audience`, `mine`; sorting: `relevance` (default with a
query), `updatedAt`, `publishedAt`, `title`, `helpful`.

The same ranking backs `KbSearchPort`, which the AI module and the "suggested articles" panel use. That port only
ever returns **published** articles (never a draft, not even the caller's own) and staff-only articles only to staff.

Measured on 6 000 articles of 120 words each (PostgreSQL 16, this sandbox): a selective search uses the GIN index and
takes about a millisecond inside the database; a word that appears in most articles falls back to a sequential scan,
as it should. Right after a bulk import PostgreSQL may prefer a sequential scan until the GIN pending list is merged
(autovacuum, or `VACUUM knowledge_articles`).

## Votes

One vote per person and article, changeable (`PUT .../feedback`) and withdrawable (`DELETE .../feedback`). The counters
on the article are recomputed from the votes under a row lock, so simultaneous votes never lose each other (checked
with 12 simultaneous voters, and with one person voting twice at the same moment).

## API

| Method and path | Needs | Notes |
|---|---|---|
| `GET /kb/articles` | `KB_VIEW` | list and search, paged |
| `GET /kb/articles/{id}` | `KB_VIEW` | detail with related articles, my vote and the allowed actions |
| `POST /kb/articles` | `KB_EDIT` | creates a draft (201 + `Location`) |
| `PUT /kb/articles/{id}` | `KB_EDIT` or `KB_PUBLISH` | optional `baseVersion` |
| `POST /kb/articles/{id}/publish` · `/unpublish` | `KB_PUBLISH` | |
| `POST /kb/articles/{id}/archive` | `KB_EDIT` or `KB_PUBLISH` | |
| `DELETE /kb/articles/{id}` | `KB_EDIT` or `KB_PUBLISH` | 204 |
| `GET /kb/articles/{id}/revisions` | `KB_VIEW` | author and publishers only |
| `PUT` · `DELETE /kb/articles/{id}/feedback` | `KB_VIEW` | `{ "helpful": true }` |

## How this was checked, and what was not

* Pure unit tests: visibility matrix, lifecycle, tag normalisation, excerpt cleaning, input validation (48 tests).
* The real services were run against a real PostgreSQL 16 with the real JDBC driver and the real migrations: 151 checks
  (visibility per role and status, lifecycle, conflicts, revisions, search, excerpts, paging, votes, concurrency, the
  AI port). The query plans on 6 000 articles were read from the server log.
* `KbApiIT` exercises the same rules through the HTTP security chain, but it needs Docker and **has not been run**
  where this project was written; run it with `./mvnw verify`.
