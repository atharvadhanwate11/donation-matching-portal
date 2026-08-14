# Resource Allocation & Matching Platform (NGO) — Backend

Spring Boot + PostgreSQL backend for an NGO resource allocation and matching platform.

- Roles: DONOR, ACCEPTOR, ADMIN
- Team: 2 backend developers (Dev1 = me, Dev2 = friend)
- Phase: Phase 2 — JPA entities and PostgreSQL domain schema (current)

---

## PHASE 0 — REQUIREMENTS & ARCHITECTURE

---

### 1. Business Actors

| Actor | Can do | Data they create | Data they can view | Operations allowed |
|---|---|---|---|---|
| **DONOR** | Post inventory/funds; manage own donations | `Donation` | Own donations (all statuses); their own profile | Create/update/cancel own donation **while it is not yet allocated**; view own history |
| **ACCEPTOR** | Submit structured resource requests; manage own requests | `Request` | Own requests (all statuses); their own profile | Create/update/cancel own request **while it is still open**; view own history |
| **ADMIN** (NGO staff) | Review, approve/reject, match, allocate, track fulfillment | `Match`, `Allocation` (and fulfillment transitions); rejections | All donations, all requests, all matches/allocations | View any donation/request; reject donations; create matches; create allocations (partial/split); advance fulfillment lifecycle |

Non-actor: **System** (scheduled job) — marks perishable donations `EXPIRED`; not a user.

---

### 2. Domain Entities

Not every noun is an entity. Classified by role:

| Candidate | Classification | Rationale |
|---|---|---|
| `User` | **Core entity** | Auth identity + profile. Required by every workflow. |
| `Role` | **Supporting** (enum-backed) | Only 3 fixed roles. Start with an enum (`@Enumerated`), single role per account; switch to a join table later if multi-role is required. |
| `Donation` | **Core entity** | Owned by Dev1. Central to donor flow and matching. |
| `Request` | **Core entity** | Owned by Dev1. Central to acceptor flow and matching. |
| `Match` | **Workflow/container** | A single admin decision that creates one or more `Allocation`s. Kept **minimal** (header for audit + grouping). Functional truth lives in `Allocation`. |
| `Allocation` | **Core entity** (Dev2) | The atomic work item: `donationId + requestId + quantity + lifecycle status`. This is where partial/split matching and fulfillment live. |
| `Fulfillment` | **NOT a separate entity** — a state machine on `Allocation` | Rejected as an entity. Its lifecycle (`PLEDGED → MATCHED → IN_TRANSIT → DELIVERED`) is modelled as `Allocation.status`. One work item, one lifecycle, no join baggage. Dev2 still owns it. |
| `ProofOfDelivery` | **Future/optional** (bonus feature) | Not in Phase 0. If added: `Allocation → 1..1 ProofOfDelivery`, owned by Dev2. |
| `Notification` | **Future/optional** | Not in Phase 0. If added: owned by Dev2 (operational). Avoids the notification-vs-mailing-service rabbit hole for a hackathon. |
| `AuditRecord` | **Future/optional** | Not a table in Phase 0. Use Spring Data auditing (`@CreatedDate`, `@LastModifiedDate`, `@CreatedBy`) on every entity instead. |

Value objects / embedded data (no own tables):
- `Location` (embedded in `Donation.pickupLocation` and `Request.deliveryLocation`): `address`, `city`, optional `lat/lng`. Structured enough for future geo features without premature complexity.
- `Money` (embedded in `Donation` for `MONETARY`): `amount` + `currency`. Quantity fields are unused for monetary donations.

Enums (fixed vocabularies, not tables): `Role`, `Category` (`FOOD`, `MEDICAL`, `CLOTHING`, `MONETARY`, `OTHER`), `Urgency` (`LOW`, `MEDIUM`, `CRITICAL`), `Condition` (`NEW`, `USED_GOOD`, `USED_FAIR`, `PERISHABLE`), and the four status enums in §8.

---

### 3. Ownership

| Entity / Concern | Owner | Responsibility | Reason |
|---|---|---|---|
| `User` | Dev1 | Entity, auth, profile | Identity is the backbone; auth/roles feed every role check |
| `Role` | Dev1 | Enum + authorization mapping | Permission model is part of auth |
| `Donation` | Dev1 | Entity, CRUD, lifecycle, validation | Donor workflow |
| `Request` | Dev1 | Entity, CRUD, lifecycle, validation | Acceptor workflow |
| `Match` | Dev2 | Entity, creation, closing | Matching decision is admin workflow |
| `Allocation` | Dev2 | Entity, partial/split math, lifecycle | Core matching + fulfillment |
| Fulfillment (Allocation.status) | Dev2 | Lifecycle transitions | Delivery tracking is operational |
| `ProofOfDelivery` (future) | Dev2 | — | Bonus operational feature |
| `Notification` (future) | Dev2 | — | Operational |
| Audit (Spring auditing) | Shared | Both add auditing annotations to own entities | Cross-cutting, trivial |
| Global error handling / API conventions | Dev1 | Contract coordination | One envelope, one behavior; Dev1 is contract lead |
| Security filter chain + JWT | Dev1 | Config + impl | Security is Dev1's slice |
| `donations.allocated_quantity`, `requests.allocated_quantity` | **Dev2 writes, Dev1 reads** | Mutation ownership | One writer per field — see §14 |

**Challenge to the proposed split (accepted with one change):**
- The proposed split is essentially correct — Dev1 (identity + donation + request) and Dev2 (match/alloc/fulfillment) are balanced.
- **Change:** "Fulfillment" should not be a separate entity owned by Dev2; it is a lifecycle on `Allocation` (still Dev2-owned). This avoids an extra table with almost no extra data.
- **Boundary to manage:** the quantity counters. The single hardest coordination point is *who mutates `allocated_quantity`*. This is resolved explicitly in §9 and §14 — Dev2 is the sole writer, Dev1 exposes derived reads. Keep the split as proposed otherwise.

---

### 4. Dev1 (My) Vertical Slice

**End-to-end ownership** in this Spring Boot app means: for each domain I own (User/Auth, Donation, Request), I own everything from HTTP edge to database — Controller → Service → Repository → Entity — including DTOs, mappers, validation, business rules, and tests. No one else edits files in my domains.

**User / Authentication / Authorization / Roles**
- **User responsibilities:** entity, profile fields, account state (active/deleted), password hashing (BCrypt), unique constraints (email).
- **Authentication:** `register` (creates account with a role), `login` (validates credentials, issues JWT), `me` (current principal). Token contains `userId`, `role(s)`, `exp`. Password never in responses.
- **Authorization:** method/endpoint-level role checks (`@PreAuthorize` or filter rules): `DONOR` → donation endpoints, `ACCEPTOR` → request endpoints, `ADMIN` → match/alloc + review endpoints + can also create donations/requests on behalf of others. Ownership checks (resource belongs to caller) inside services, not filters.
- **Role responsibilities:** role enum; decide single-role now (see §17). Admin is a distinct account type; whether an admin can also donate is an open question (default: admin account has `ADMIN` role only and can create donations/requests through admin surfaces).

**Donation**
- **Entity:** donor FK, category, item name, condition, quantity + allocated counter, expiry date, pickup Location, status, timestamps, `@Version`.
- **CRUD:** create (donor/admin), read own (donor) or all (admin), update while `AVAILABLE`, cancel while `AVAILABLE`.
- **Business rules:** category/quantity/condition required (quantity ≥ 1; expiry required when `PERISHABLE`); monetary uses Money, not quantity; cannot edit once any allocation exists.
- **Validation:** Jakarta Bean Validation on DTOs (notnulls, min, size) + service-level invariant checks (state-aware).
- **Ownership rules:** donor edits only own donations; admin edits any (but donor update is the primary path).
- **Status/lifecycle:** see §8 (`AVAILABLE`, derived allocated states, `CANCELLED`, `REJECTED`, `EXPIRED`).
- **Filtering:** by status, category; **Pagination** on list endpoints.
- **Testing:** unit (rules, transitions) + slice tests (`@DataJpaTest`) + controller tests (`@WebMvcTest`).

**Request**
- **Entity:** acceptor FK, item name, category, urgency, quantity + allocated counter, delivery Location, purpose/context, status, timestamps, `@Version`.
- **CRUD:** create (acceptor/admin), read own (acceptor) or all (admin), update while `OPEN`, cancel while `OPEN`.
- **Business rules:** quantity ≥ 1; urgency required; cannot edit once any allocation exists.
- **Urgency handling:** a field (`LOW/MEDIUM/CRITICAL`), not a status — informs admin review ordering and future prioritization scoring (bonus).
- **Ownership rules:** acceptor edits only own requests; admin views all.
- **Status/lifecycle:** §8 (`OPEN`, derived fulfilled states, `CANCELLED`).
- **Filtering:** by status, urgency, category; **Pagination**.
- **Testing:** same layers as Donation.

---

### 5. Dev2 (Friend's) Vertical Slice

- **Match:** admin picks a request + one or more (donation, quantity) pairs → creates a `Match` header containing `Allocation` rows. Match carries `matchedBy` (admin), `createdAt`, status.
- **Partial matching:** each `Allocation` carries its own `quantity`; request can be split across many donations; donation can be split across many requests. Dev2 enforces the invariants in §9.
- **Allocation:** the entity + the quantity math (validate against available/remaining, write counters atomically).
- **Fulfillment:** `Allocation.status` lifecycle `PLEDGED → MATCHED → IN_TRANSIT → DELIVERED`, admin-triggered, with validation that transitions are legal.
- **Status transitions:** owns every transition touching allocation-derived states (see §8 owner column).
- **Admin operations:** review screens' data comes from Dev1 list APIs; Dev2 exposes match/alloc/fulfillment endpoints.
- **Proof of delivery (if included):** later, bonus.

**What Dev2 needs from Dev1's APIs/entities (the contract):**
1. Read access to `Donation`: `id`, `donatedQuantity`, `allocatedQuantity`, `availableQuantity` (derived), `status`, `category`, `expiryDate`.
2. Read access to `Request`: `id`, `requestedQuantity`, `allocatedQuantity`, `remainingQuantity` (derived), `status`, `urgency`.
3. Stable endpoints: `GET /donations?status=AVAILABLE` and `GET /requests?status=OPEN` to populate the matching screen.
4. Permission to **write** `allocated_quantity` counters (via a Dev1-provided service method or repository) inside Dev2's transaction — single writer, see §14.
5. Enum constants and status strings (to avoid drift): decided in §12 shared conventions.

---

### 6. Business Workflows

**A. Donor registration/login**
Donor → POST /auth/register (role=DONOR) → 201 → POST /auth/login → JWT → subsequent calls send `Authorization: Bearer <jwt>`

**B. Donor creates donation**
Donor → Login → POST /donations → validation → Donation saved with status `AVAILABLE` → appears in admin "open donations" list

**C. Donor updates/cancels donation (where permitted)**
Donor → Login → PATCH /donations/{id} while `AVAILABLE` → updated; or POST /donations/{id}/cancel → `CANCELLED` (blocked if any allocation exists)

**D. Acceptor registration/login**
Acceptor → POST /auth/register (role=ACCEPTOR) → 201 → POST /auth/login → JWT

**E. Acceptor creates request**
Acceptor → Login → POST /requests → validation → Request saved with status `OPEN` → appears in admin "open requests" list

**F. Acceptor updates/cancels request**
Acceptor → Login → PATCH /requests/{id} while `OPEN` → updated; or POST /requests/{id}/cancel → `CANCELLED` (blocked if any allocation exists)

**G. Admin reviews open donations**
Admin → Login → GET /donations?status=AVAILABLE → filters/reads details → optional reject → `REJECTED`

**H. Admin reviews open requests**
Admin → Login → GET /requests?status=OPEN → filters by urgency → reads details

**I. Admin matches donation to request**
Admin → POST /matches `{requestId, items:[{donationId, quantity}]}` → service validates → creates Match + Allocations → increments counters → derived statuses update (`PARTIALLY_ALLOCATED`/`FULLY_ALLOCATED`, `PARTIALLY_FULFILLED`/`FULFILLED`)

**J. Partial matching**
Admin → POST /matches with quantity < remaining → counter updates → request still `PARTIALLY_FULFILLED` → later another Match adds the remainder → when remaining = 0 → request `FULFILLED`

**K. Fulfillment tracking**
Admin → PATCH /allocations/{id}/status → `PLEDGED → MATCHED → IN_TRANSIT → DELIVERED`; each step validated; admin sees the whole pipeline via GET /allocations

**L. Delivery completion**
Admin → advance last allocation to `DELIVERED` → allocation closed → request `FULFILLED` → donation fully consumed → audit trail via timestamps

---

### 7. Entity Relationships (conceptual)

| Relationship | Cardinality | Notes |
|---|---|---|
| User → Donation | 1 : N | `donor_id` on Donation |
| User → Request | 1 : N | `acceptor_id` on Request |
| Match → Request | N : 1 | a request can be matched in several admin actions (split matching) |
| Match → Allocation | 1 : N | one admin action creates several allocations |
| Allocation → Donation | N : 1 | one donation can be allocated across many requests |
| Allocation → Request | N : 1 | one request can receive allocations from many donations |

**Partial matching shape:** `Donation ⇠ N — Allocation — N ⇢ Request`. The `Allocation` join row carries `quantity`, which is what makes the many-to-many a first-class domain object instead of a bare join table.

Example:
- Request R: 100 blankets, OPEN.
- Match M1 → Allocation A1 (Donation D1, 40). Remaining R = 60.
- Match M2 → Allocation A2 (Donation D2, 60). Remaining R = 0 → R FULFILLED.

Both D1 (40/40) and D2 (60/60) end FULLY_ALLOCATED. A donation of 100 split across two requests: D1 has allocations 40 (R1) + 60 (R2).

---

### 8. State Machines

**DonationStatus** (Dev1 owns: `AVAILABLE→CANCELLED`, `AVAILABLE→REJECTED`, `AVAILABLE→EXPIRED`. Dev2 owns the derived allocation transitions.)

| State | Valid next | Trigger | Owner |
|---|---|---|---|
| AVAILABLE | PARTIALLY_ALLOCATED, FULLY_ALLOCATED, CANCELLED, REJECTED, EXPIRED | — | — |
| PARTIALLY_ALLOCATED | FULLY_ALLOCATED, CANCELLED* | Allocation created | Dev2 |
| FULLY_ALLOCATED | (terminal) | Allocation completes it | Dev2 |
| CANCELLED | (terminal) | Donor cancels (only if no allocations) | Dev1 |
| REJECTED | (terminal) | Admin rejects | Dev1 |
| EXPIRED | (terminal) | System job, perishable past expiry | Dev1 |

\* CANCELLED from PARTIALLY_ALLOCATED only if allowed — **open question** (§17). Default: not allowed; once allocated, cancellation requires admin.

**RequestStatus**

| State | Valid next | Trigger | Owner |
|---|---|---|---|
| OPEN | PARTIALLY_FULFILLED, FULFILLED, CANCELLED | — | — |
| PARTIALLY_FULFILLED | FULFILLED | Allocation created | Dev2 |
| FULFILLED | (terminal) | remaining = 0 | Dev2 |
| CANCELLED | (terminal) | Acceptor cancels (only if OPEN) | Dev1 |

**MatchStatus** (Dev2 only)

| State | Valid next | Trigger | Owner |
|---|---|---|---|
| ACTIVE | CLOSED | Match created | Dev2 |
| CLOSED | (terminal) | Its request is fulfilled or match voided | Dev2 |

**AllocationStatus (Fulfillment lifecycle)** (Dev2 only)

| State | Valid next | Trigger | Owner |
|---|---|---|---|
| PLEDGED | MATCHED, CANCELLED | Admin confirms | Dev2 |
| MATCHED | IN_TRANSIT, CANCELLED | Admin releases/picks up | Dev2 |
| IN_TRANSIT | DELIVERED, CANCELLED | Admin marks delivered / delivery failed | Dev2 |
| DELIVERED | (terminal) | Admin | Dev2 |
| CANCELLED | (terminal) | Admin (void allocation, release quantity) | Dev2 |

Rule: **one owner per transition.** The only cross-slice coupling is Dev2's allocation transaction *deriving* Dev1-visible statuses (`PARTIALLY_*/FULLY_*`); the state strings are defined in §12 so both write the identical values.

---

### 9. Quantity / Partial Matching Rules

Fields (conceptual):

| Concept | Where | Definition |
|---|---|---|
| `donatedQuantity` | Donation | Total pledged (donor) |
| `allocatedQuantity` | Donation + Request | Sum of that row's allocations |
| `availableQuantity` | Donation (derived) | `donatedQuantity − allocatedQuantity` |
| `requestedQuantity` | Request | Total needed (acceptor) |
| `remainingQuantity` | Request (derived) | `requestedQuantity − allocatedQuantity` |
| `fulfilledQuantity` | Request (derived) | `allocatedQuantity` (= requested when `FULFILLED`) |

Invariants enforced by **Dev2** inside each matching transaction:
1. `quantity > 0`.
2. `quantity ≤ donation.availableQuantity`.
3. `quantity ≤ request.remainingQuantity`.
4. Counters (`donation.allocatedQuantity`, `request.allocatedQuantity`) are incremented in the **same transaction** that inserts the `Allocation` — atomic, so partial matching can never over-allocate.
5. Concurrency: `@Version` on Donation and Request → `OptimisticLockException` → `409` (retry-safe).

Example: R = 100 blankets.
- Match 1: allocation A (Donation A, 40) → R.remaining = 60, A.allocation = 40.
- Match 2: allocation B (Donation B, 60) → R.remaining = 0 → R `FULFILLED`; fulfilledQuantity = 100.

**Domain ownership:** Dev2 owns all matching arithmetic and counter writes. Dev1 owns the static quantities (`donatedQuantity`, `requestedQuantity`) and exposes the derived values read-only. This is the single most important rule in the project — **one writer per field**.

---

### 10. Lightweight API Contract

Base path: `/api/v1`. JSON camelCase. All endpoints below are proposals for the shared contract (not implemented).

**Auth / Users — Dev1**

| Method | Path | Purpose | Auth | Role | Request body (key fields) | Response (key fields) | Errors |
|---|---|---|---|---|---|---|---|
| POST | /auth/register | Create account | Public | — | `email, password, name, role` | `userId, email, name, role` | 400, 409 (email exists) |
| POST | /auth/login | Issue JWT | Public | — | `email, password` | `token, tokenType, expiresIn, user` | 401 |
| GET | /auth/me | Current user | Bearer | any | — | `userId, email, name, role` | 401 |
| GET | /users/{id} | Get profile | Bearer | self/admin | — | user summary | 401, 403, 404 |
| PATCH | /users/{id} | Update profile | Bearer | self/admin | `name` | updated user | 400, 401, 403, 404 |

**Donations — Dev1**

| Method | Path | Purpose | Auth | Role | Request body (key fields) | Response (key fields) | Errors |
|---|---|---|---|---|---|---|---|
| POST | /donations | Create | Bearer | DONOR, ADMIN | `category, itemName, condition, quantity, expiryDate?, pickupLocation` | donation w/ status AVAILABLE | 400, 401, 403 |
| GET | /donations | List (paginated, filtered) | Bearer | DONOR (own), ADMIN (all) | query: `status, category, page, size, sort` | page envelope of donation summaries (incl. `availableQuantity`) | 401, 403 |
| GET | /donations/{id} | Detail | Bearer | owner/admin | — | full donation | 401, 403, 404 |
| PATCH | /donations/{id} | Update | Bearer | owner/admin | updatable fields | updated donation | 400, 401, 403, 404, 409 |
| POST | /donations/{id}/cancel | Cancel | Bearer | owner/admin | — | 204 | 401, 403, 404, 409 (already allocated) |

**Requests — Dev1**

| Method | Path | Purpose | Auth | Role | Request body (key fields) | Response (key fields) | Errors |
|---|---|---|---|---|---|---|---|
| POST | /requests | Create | Bearer | ACCEPTOR, ADMIN | `itemName, category, urgency, quantity, deliveryLocation, purpose` | request w/ status OPEN | 400, 401, 403 |
| GET | /requests | List (paginated, filtered) | Bearer | ACCEPTOR (own), ADMIN (all) | query: `status, urgency, page, size, sort` | page envelope (incl. `remainingQuantity`) | 401, 403 |
| GET | /requests/{id} | Detail | Bearer | owner/admin | — | full request | 401, 403, 404 |
| PATCH | /requests/{id} | Update | Bearer | owner/admin | updatable fields | updated request | 400, 401, 403, 404, 409 |
| POST | /requests/{id}/cancel | Cancel | Bearer | owner/admin | — | 204 | 401, 403, 404, 409 (matched) |

**Matches / Allocations / Fulfillments — Dev2**

| Method | Path | Purpose | Auth | Role | Request body (key fields) | Response (key fields) | Errors |
|---|---|---|---|---|---|---|---|
| POST | /matches | Match + allocate | Bearer | ADMIN | `requestId, items:[{donationId, quantity}]` | match w/ allocations, updated remaining | 400, 401, 403, 404, 409 |
| GET | /matches | List | Bearer | ADMIN | query: `requestId, page, size` | page of matches | 401, 403 |
| GET | /matches/{id} | Detail w/ allocations | Bearer | ADMIN | — | match + allocations | 401, 403, 404 |
| GET | /allocations | List | Bearer | ADMIN | query: `donationId, requestId, status` | page of allocations | 401, 403 |
| PATCH | /allocations/{id}/status | Advance fulfillment | Bearer | ADMIN | `status` (next valid state) | updated allocation | 400, 401, 403, 404, 409 |

---

### 11. Integration Contract (Dev1 ⇄ Dev2)

Canonical identifiers (Long): `userId`, `donationId`, `requestId`, `matchId`, `allocationId`.

**Dev2 needs to know about Donation:** `id`, `donatedQuantity`, `allocatedQuantity`, `availableQuantity`, `status`, `category`, `expiryDate`, `version` (for optimistic locking).

**Dev2 needs to know about Request:** `id`, `requestedQuantity`, `allocatedQuantity`, `remainingQuantity`, `status`, `urgency`, `version`.

**Dev1 must expose for matching:** read access to the above (list + detail endpoints, §10) and a single write hook for the counters (a service method or repository call used by Dev2 inside its transaction). Dev2 must never edit `donatedQuantity`/`requestedQuantity` or any donor/acceptor field; Dev1 must never edit `allocatedQuantity`.

**Worked example of the contract:**

```
POST /matches { "requestId": 7, "items": [ { "donationId": 3, "quantity": 40 } ] }

before:  Donation 3: donated=100, available=100   |  Request 7: requested=100, remaining=100
action:  Allocation { donationId:3, requestId:7, quantity:40, status:PLEDGED }
         donation.allocated += 40  (→ available 60)
         request.allocated  += 40  (→ remaining 60)
         donation.status: PARTIALLY_ALLOCATED, request.status: PARTIALLY_FULFILLED
after:   response includes allocation + remaining=60
```

Status strings and enum values are shared constants (agreed in §12) so both sides serialize the same values.

---

### 12. Shared API Conventions

- **Versioning:** `/api/v1` prefix in the path.
- **JSON:** camelCase keys. DB columns snake_case; mapping at the ORM layer.
- **Success:** return the resource directly (200/201); no envelope wrapper. Lists use a page envelope.
- **Page envelope:**
  ```json
  { "content": [...], "page": 0, "size": 20, "totalElements": 5, "totalPages": 1 }
  ```
- **Error envelope:**
  ```json
  { "timestamp": "ISO-8601-UTC", "status": 400, "error": "VALIDATION_ERROR", "message": "...", "fieldErrors": [ { "field": "quantity", "message": "must be ≥ 1" } ] }
  ```
  `fieldErrors` present only for validation errors (422).
- **IDs:** `Long` auto-increment (hackathon simplicity). UUID only if a requirement surfaces.
- **Timestamps:** ISO-8601 UTC (`yyyy-MM-dd'T'HH:mm:ss'Z'`), server-generated via auditing.
- **Pagination/sorting/filtering:** `?page=0&size=20&sort=createdAt,desc`; filters as query params.
- **Auth header:** `Authorization: Bearer <jwt>`; 401 when missing/invalid, 403 when role lacks permission.
- **Status codes:** 200 ok, 201 created, 204 no content, 400 bad request, 401 unauthenticated, 403 forbidden, 404 not found, 409 state/quantity conflict, 422 validation failure.
- **Enum values in JSON:** uppercase strings (`FOOD`, `CRITICAL`, `PLEDGED`).

---

### 13. Spring Boot Architecture

```
Controller  (HTTP, DTO in/out, maps to service)
   ↓
Service     (business rules, transactions, lifecycle logic)
   ↓
Repository  (Spring Data JPA interfaces)
   ↓
Entity      (JPA mapping → PostgreSQL)
```

Layers & placement:
- **Entities:** `{domain}/entity/` — per domain package (see below).
- **DTOs:** `{domain}/dto/` — request DTOs (with Jakarta Bean Validation) + response DTOs.
- **Mappers:** `{domain}/mapper/` — Entity ⇄ DTO (hand-rolled or MapStruct; decide in Phase 1).
- **Repositories:** `{domain}/repository/`.
- **Services:** `{domain}/service/` — transactions, rules, state transitions.
- **Controllers:** `{domain}/controller/`.
- **Validation:** DTO annotations (422) + service-level invariant checks (409).
- **Security:** Dev1 — `security/` package: `SecurityConfig` (filter chain), `JwtService`, `JwtAuthFilter`, `UserPrincipal`.
- **Exception handling:** `common/` — global `@RestControllerAdvice` mapping exceptions → §12 error envelope. Owned by Dev1 as contract lead.

Proposed package layout (root package rename recommended in Phase 1, e.g. `com.ngo.platform`):

```
com.ngo.platform
├── config/            (shared config, security config → Dev1)
├── common/            (error envelope, exceptions, base entity, PageResponse → Dev1)
├── security/          (JWT, filter chain → Dev1)
├── user/              (User, Role → Dev1)
├── donation/          (Donation → Dev1)
├── request/           (Request → Dev1)
├── match/             (Match → Dev2)
└── allocation/        (Allocation, fulfillment lifecycle → Dev2)
```

Layer ownership: Dev1 owns the `user`, `donation`, `request` packages top-to-bottom; Dev2 owns `match` and `allocation` top-to-bottom; `common`, `config`, `security` are Dev1's with Dev2 consuming them.

---

### 14. Database Ownership

| Table | Owner | Notes |
|---|---|---|
| `users` | Dev1 | also `user_roles` if multi-role later |
| `donations` | Dev1 | **except** `allocated_quantity` column — Dev2 writes |
| `requests` | Dev1 | **except** `allocated_quantity` column — Dev2 writes |
| `matches` | Dev2 | |
| `allocations` | Dev2 | references `donation_id`, `request_id`, `match_id` |

**Cross-boundary relationships:** `allocations.donation_id → donations.id`, `allocations.request_id → requests.id`, `allocations.match_id → matches.id`, `donations.donor_id → users.id`, `requests.acceptor_id → users.id`.

**Mutation rules (the critical part):**
1. **One writer per business field.** Dev1 writes `donatedQuantity`, `requestedQuantity`, item metadata, donor/acceptor fields, and Dev1-owned statuses. Dev2 writes `allocated_quantity` on both tables plus match/allocation rows and Dev2-owned statuses.
2. Dev2 updates the counters through a Dev1-provided write hook, inside Dev2's transaction, under optimistic locking. No second code path touches those counters.
3. Schema is managed by whoever owns the table (Flyway/DDL decision in Phase 1); cross-table FK definitions go in the owning entity.

This eliminates the classic two-developer bug where both independently update the same column.

---

### 15. Parallel Development Plan

**Dev1 builds independently (no blocking):** auth (register/login/JWT/roles), user profile, full Donation domain, full Request domain — with the donor/acceptor lifecycles and an agreed `allocatedQuantity = 0` placeholder for counters.

**Dev2 builds independently (no blocking):** Match/Allocation entities, partial-matching arithmetic, allocation lifecycle, fulfillment endpoints — against the §10 contract and §11 read shapes, calling the Dev1 write hook whose signature is agreed up front. Dev2 can code and test matching logic with in-memory stubs/fixtures before Dev1's service exists.

**Agreed before coding (interface-first):**
1. Enum names + exact string values (statuses, categories, urgency, condition).
2. JSON shapes for donation summary, request summary, allocation, page + error envelopes.
3. Endpoint paths, methods, status codes.
4. ID type (Long) and timestamp format.
5. The counter write-hook signature (method + transactional contract).
6. Root package rename.

**Requires integration later:** wiring Dev2's match service to Dev1's write hook; derived statuses surfacing through Dev1's list endpoints; concurrency tests (optimistic lock → 409); shared integration tests running the full match flow.

**How the contract prevents blocking/conflicts:** file boundaries are package-scoped (§13) so git conflicts are structurally impossible across slices; both devs test against the contract's JSON fixtures, not against each other's unfinished code; the only shared file is the `common` contract package, which is frozen in Phase 1.

---

### 16. Phase Roadmap (Dev1's slice)

- **Phase 0 — Requirements & architecture** (this document) ✅
- **Phase 1 — Spring Boot project foundation:** root package rename, PostgreSQL dev config (Docker Compose), common error envelope + `@RestControllerAdvice`, base entity auditing, page envelope, freeze the shared contract package.
- **Phase 2 — JPA entities:** `User`, `Role`, `Donation`, `Request` + schema.
- **Phase 3 — Repository layer:** CRUD + query methods (filters, pagination, ownership queries).
- **Phase 4 — DTOs & validation:** request/response DTOs, mappers, Jakarta Bean Validation.
- **Phase 5 — Authentication:** registration, login, JWT issue/parse, filter chain.
- **Phase 6 — Authorization / roles:** endpoint + ownership rules (`DONOR`/`ACCEPTOR`/`ADMIN`), error mapping to 401/403.
- **Phase 7 — Donation workflow:** CRUD + lifecycle (AVAILABLE/CANCELLED/REJECTED/EXPIRED) + derived reads (`availableQuantity`).
- **Phase 8 — Request workflow:** CRUD + lifecycle (OPEN/CANCELLED) + derived reads (`remainingQuantity`).
- **Phase 9 — Integration with matching/allocation:** expose counter write hook, wire Dev2's match flow, derived statuses, optimistic-lock conflict handling.
- **Phase 10 — Testing & hardening:** unit + slice + controller tests across all phases, security tests, API contract tests, polish.

Dependency note: Phase 5 (auth) blocks role-guarded endpoints, so it is pulled early; Donation/Request can be scaffolded in parallel with Phase 5 since endpoints are gated by a thin security stub during development.

---

### 17. Assumptions & Open Questions

Marked `[DB]` if it affects the database schema, `[API]` if it affects the contract.

1. `[API]` **One role per user?** Default: yes (single-role account). Multi-role → join table later.
2. `[API]` **Can an admin also be a donor/acceptor?** Default: admin creates donations/requests via admin surfaces, not a second role on one account.
3. `[API]` **Can donations be split across requests?** Default: yes (a 100-unit donation → 40 + 60 across two requests).
4. `[DB]` **Can requests be edited after matching begins?** Default: no — locked once any allocation exists.
5. `[DB]` **Expired donations:** auto-`EXPIRED` via scheduled job for perishables past expiry; blocked from matching.
6. `[DB]` **Monetary donations:** follow the same allocation model (quantity = amount, single currency per donation). Confirm currency handling.
7. `[API]` **Who can cancel a donation?** Default: donor (before any allocation). Admin always.
8. `[API]` **Who can change fulfillment status?** Default: admin only. Consider acceptor/donor confirmation of delivery later.
9. `[DB]` **Pickup/delivery location:** structured embedded `Location` (address, city, optional lat/lng). Confirm whether lat/lng required.
10. `[DB]` **Location for monetary donations:** default optional.
11. `[DB]` **Monetary donations and expiry/condition:** not applicable — decide what happens to `condition`/`expiryDate` fields for `MONETARY` (nullable).
12. `[API]` **Can acceptors/donors view each other's data?** Default: no (admin-only visibility of others' data).
13. **Duplicate donations/requests:** no dedup in Phase 0 (future algorithmic feature).
14. `[DB]` **ID strategy:** Long auto-increment (assumed). UUID would change the contract.

---

### 18. Final Recommendation

1. **Team ownership (as proposed, with one correction):** Dev1 = identity/auth/roles + Donation + Request. Dev2 = Matching + Allocation + Fulfillment-lifecycle. Correction: no separate `Fulfillment` entity — the lifecycle is `Allocation.status`, still owned by Dev2.
2. **My exact responsibilities:** User/Auth/Authorization/Roles (register, login, JWT, filter chain, permission + ownership checks), Donation domain, Request domain, shared API contract + error conventions, the `common` package, and providing the counter write-hook that Dev2 calls.
3. **Friend's exact responsibilities:** Match + Allocation entities, partial/split matching arithmetic, quantity invariants, counter writes, the fulfillment lifecycle on Allocation, admin operational endpoints.
4. **Core entities per developer:** Dev1 → `User`, `Role`, `Donation`, `Request`. Dev2 → `Match`, `Allocation` (incl. fulfillment states). Future: `ProofOfDelivery`, `Notification` → Dev2.
5. **Integration boundaries:** (a) `allocated_quantity` counters — Dev2 writes, Dev1 reads; (b) derived statuses (`PARTIALLY_*/FULLY_*`) surfaced via Dev1 read APIs; (c) the counter write-hook signature; (d) shared enum/status string values; (e) read shapes for donations/requests consumed by Dev2.
6. **Workload sizing:** Balanced. Dev1's slice is the larger surface area (two domains + all auth + shared contract) but Dev2's slice holds the hardest domain logic (matching invariants, concurrency, lifecycle). Each is appropriately sized for one developer in a hackathon; the risk is concentrated in the counter-write boundary, which is why it is pinned to a single writer.
7. **Finalize before Phase 1:** every open question in §17 (at minimum #1, #3, #4, #7, #8, #9), the root package name, the counter write-hook signature, the exact enum string values, and the shared error/page envelope JSON. Freeze those in the shared `common` package, then both developers start coding in parallel.

---

## PHASE 0 STATUS:
COMPLETE

---

## PHASE 1 — BUILD RECORD

### What was built

The reusable foundation both developers build on: package renamed, PostgreSQL + Flyway wiring, shared API contract package (`common`), global error handling, pagination envelope, audit base entity, a dev-safe security config, and a health endpoint. No business-domain code was added.

### Files created

```
.mvn/wrapper/maven-wrapper.properties          Maven wrapper config (was missing — mvnw was broken)
.gitignore                                     .env, IDE, target/, logs, OS files
.env.example                                   Documented required env vars (DB_URL, DB_USERNAME, DB_PASSWORD)
docker-compose.yml                             Dev PostgreSQL 16 (not executed on this machine — no Docker)
src/main/resources/application.properties      Env-driven datasource, Flyway, JPA, Jackson, Actuator
src/main/resources/db/migration/V1__baseline.sql  Empty baseline (domain schema lands in Phase 2+)
src/test/resources/application-test.properties H2 in-memory config for the test profile
src/main/java/com/ngo/platform/PlatformApplication.java          @SpringBootApplication (package renamed)
src/main/java/com/ngo/platform/common/ApiPaths.java              API_BASE=/api/v1, HEALTH path
src/main/java/com/ngo/platform/common/ErrorCode.java             Shared machine-readable error codes
src/main/java/com/ngo/platform/common/ApiErrorResponse.java      Error envelope (Phase 0 §12)
src/main/java/com/ngo/platform/common/ApiFieldError.java         fieldErrors entry
src/main/java/com/ngo/platform/common/PageResponse.java          Pagination envelope (Phase 0 §12)
src/main/java/com/ngo/platform/common/AuditEntity.java           @MappedSuperclass auditing base
src/main/java/com/ngo/platform/common/GlobalExceptionHandler.java @RestControllerAdvice → envelope
src/main/java/com/ngo/platform/common/exception/ApiException.java
src/main/java/com/ngo/platform/common/exception/ResourceNotFoundException.java
src/main/java/com/ngo/platform/config/AppProperties.java         app.* config binding
src/main/java/com/ngo/platform/config/AuditingConfig.java        @EnableJpaAuditing + placeholder AuditorAware
src/main/java/com/ngo/platform/security/SecurityConfig.java      Dev-safe permitAll (auth deferred)
src/main/java/com/ngo/platform/controller/HealthController.java  GET /api/v1/health
src/main/java/com/ngo/platform/dto/HealthResponse.java
src/test/java/com/ngo/platform/PlatformApplicationTests.java     Context loads (was HackathonApplicationTests)
src/test/java/com/ngo/platform/controller/HealthControllerTest.java
src/test/java/com/ngo/platform/common/GlobalExceptionHandlerTest.java
src/test/java/com/ngo/platform/config/DatasourceConfigTest.java
```

### Files modified

- `pom.xml` — project name/description; added dependencies (below).
- `src/main/resources/application.properties` — replaced scaffold placeholder with full config.
- Deleted scaffold: `donation_matching_portal/hackathon/HackathonApplication.java`,
  `donation_matching_portal/hackathon/HackathonApplicationTests.java` (moved to `com.ngo.platform`).

### Dependencies added

| Dependency | Purpose |
|---|---|
| `spring-boot-starter-security` | Foundation; dev-safe `permitAll` only (JWT in Phase 5) |
| `spring-boot-starter-validation` | Jakarta Bean Validation (422 foundation) |
| `spring-boot-starter-actuator` | Health indicators |
| `spring-boot-starter-flyway` | Migration runner (see deviation note below) |
| `flyway-database-postgresql` | PostgreSQL support for Flyway |
| `org.postgresql:postgresql` (runtime) | PostgreSQL driver |
| `com.h2database:h2` (test) | In-memory DB for tests — no external DB dependency |

### Configuration decisions

- **Datasource is env-overridable with local-dev defaults:** `spring.datasource.url` uses nested
  placeholders (`${DB_JDBC_URL:jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:donation_matching_dev}}`),
  username `${DB_USERNAME:dipanshubhat}`, password `${DB_PASSWORD:}` (empty). Bare
  `./mvnw spring-boot:run` connects to the local dev DB without env vars; every value can be
  overridden via env for other machines. Defaults are dev convenience, not production credentials.
  - *Revision (post-Phase 2):* originally this was fail-fast with **no** defaults
    (`${DB_URL}/${DB_USERNAME}/${DB_PASSWORD}`, missing vars → startup error). Per developer
    preference it was switched to the env-with-defaults style above; `DatasourceConfigTest` was
    updated to assert the new placeholder shape. `.env` is optional and gitignored.
- **Flyway owns the schema:** `spring.jpa.hibernate.ddl-auto=none`; every table will come from
  migrations. `V1__baseline.sql` is intentionally empty.
- **JSON/timestamps:** ISO-8601 UTC. Boot 4 / Jackson 3 defaults serialize `java.time` as ISO-8601
  (see deviation note — the old `write-dates-as-timestamps` property no longer exists).
- **Actuator:** exposes `health,info`; `/actuator/health` plus custom `GET /api/v1/health`.
- **Auditing:** `AuditEntity` (createdAt/updatedAt/createdBy/updatedBy) + `@EnableJpaAuditing`;
  `AuditorAware` returns `"system"` until Phase 5 resolves the JWT principal.

### Database / migration setup

- Created dedicated dev DB `donation_matching_dev` (PostgreSQL 18, Homebrew). The pre-existing
  `donation_matching_portal` DB contains stale tables that would collide with Phase 2 migrations.
- Flyway applied `V1` baseline on first startup (`flyway_schema_history` verified).
- `docker-compose.yml` + `.env.example` document the same DB name for team use.

### Tests created and results

| Test | Covers |
|---|---|
| `PlatformApplicationTests` | Full context starts (H2 test profile) |
| `HealthControllerTest` | `/api/v1/health` → 200, service + status + database UP |
| `GlobalExceptionHandlerTest` | 404 / 422 (+`fieldErrors`) / 500 envelopes via a probe controller |
| `DatasourceConfigTest` | Datasource uses `${DB_*}` env placeholders, no hardcoded credentials |

Result: `./mvnw clean test` → **BUILD SUCCESS, 6/6 tests pass**.

### Verification performed

- `./mvnw clean test` passes.
- App started against local PostgreSQL 18 with only env vars supplied:
  `GET /api/v1/health` → `{"service":"donation-matching-platform","status":"UP","database":"UP",...}`;
  `/actuator/health` → UP; unknown route → 404 error envelope; `flyway_schema_history` row V1 applied.
- No secrets committed; `.env` absent and gitignored.
- Confirmed no business-domain code (no User/Donation/Request/Match/Allocation entities,
  no repositories, no JWT, no auth endpoints, no domain APIs).

### Deviations from Phase 0 (or from the Phase 1 brief)

1. **Spring Boot 4.1 API changes** (must be shared with Dev2):
   - Flyway no longer auto-configures from raw `flyway-core` → `spring-boot-starter-flyway`.
   - Actuator health types moved to `org.springframework.boot.health.*`
     (`HealthEndpoint` in `.actuate.endpoint`, `Health`/`Status` in `.contributor`); health()
     now returns a `HealthDescriptor` (composite components keyed by name, e.g. `"db"`).
   - Jackson 3 (`tools.jackson.databind`): `write-dates-as-timestamps` enum constant no longer
     exists; ISO-8601 is the default. Property removed.
   - WebMVC test annotations moved to `org.springframework.boot.webmvc.test.autoconfigure`
     (`@WebMvcTest`, `@AutoConfigureMockMvc`).
2. **Error envelope `path` field omitted** — the brief listed it as an option, but AGENTS.md §12
   (authoritative) defines exactly `timestamp, status, error, message, fieldErrors?`. Keeping the
   envelope identical to Phase 0 avoids contract drift. Easy to add later if needed.
3. **Package renamed** to `com.ngo.platform` (Phase 0 recommended this). Maven coordinates
   (`donation-matching-portal:hackathon`) unchanged.
4. **Optimistic-lock → 409** handler added now (foundation for Phase 9), per §9/§12.
5. **Maven wrapper fixed**: `.mvn/wrapper/maven-wrapper.properties` was missing; `./mvnw` now works.

### Known limitations

- Security is `permitAll` for everything — local-dev only; Phase 5 adds real auth.
- `AuditorAware` records `"system"` until Phase 5.
- No schema/entities yet (intentional — Phase 2).
- `docker-compose.yml` provided but not exercised on this machine (Docker not installed);
  local Homebrew PostgreSQL was used for verification instead.

### Decisions deferred to later phases

- JWT, password hashing, roles, ownership checks → Phase 5/6.
- Entities + domain schema migrations → Phase 2.
- Repositories → Phase 3. DTOs/validation/mappers → Phase 4.
- Donation workflow → Phase 7; Request workflow → Phase 8.
- Counter write-hook + matching integration → Phase 9.
- OpenAPI documentation → after DTOs/controllers exist.
- Custom logback config → default logging suffices; handler never logs request bodies/secrets.

---

## PHASE 1 STATUS:
COMPLETE

## CODE STATUS:
Phase 1 foundation only — no business-domain code. (See build record above.)

## DATABASE STATUS:
Dev database `donation_matching_dev` created; Flyway baseline V1 applied; no domain tables.

## API STATUS:
Infrastructure only: `GET /api/v1/health` (+ Actuator `/actuator/health`); error and page
envelopes implemented in the shared `common` package. Business APIs not implemented.

## NEXT PHASE:
Phase 2 — JPA entities and PostgreSQL domain schema.

---

## PHASE 2 — BUILD RECORD

### What was built

The domain data model only — JPA entities, enums, and the PostgreSQL schema via
Flyway `V2__domain_schema.sql`. No repositories, services, controllers, DTOs,
auth, or matching logic. Schema is reproducible purely from migrations; the
application was verified against local PostgreSQL 18 and the tests run against
H2 (PostgreSQL mode) with the same Flyway migrations.

### Entities created

| Entity | Package | Owner | Role |
|---|---|---|---|
| `User` | `user/entity` | Dev1 | Auth identity + profile (email, name, passwordHash, role, status) |
| `Donation` | `donation/entity` | Dev1 | Donor pledge (category, itemName, condition, quantity, counter, expiry, pickup Location) |
| `Request` | `request/entity` | Dev1 | Acceptor request (itemName, category, urgency, quantity, counter, delivery Location, purpose) |
| `Match` | `match/entity` | **Dev2** | Minimal admin-match header (request, matchedBy, status) — see deviation 1 |
| `Allocation` | `allocation/entity` | **Dev2** | First-class join row: donation + request + quantity + fulfillment status |

> Ownership note: per the phase brief, Dev1 scaffolded the `match` and `allocation`
> data models so the schema and integration tests could exist. Dev2 owns those
> two packages and all their mutation logic from Phase 3 onward.

### Enums created (all persisted as VARCHAR via `@Enumerated(STRING)` + DB CHECK)

| Enum | Package | Values |
|---|---|---|
| `UserRole` | `user/entity` | DONOR, ACCEPTOR, ADMIN |
| `UserStatus` | `user/entity` | ACTIVE, DELETED |
| `Category` | `common` | FOOD, MEDICAL, CLOTHING, MONETARY, OTHER |
| `DonationStatus` | `donation/entity` | AVAILABLE, PARTIALLY_ALLOCATED, FULLY_ALLOCATED, CANCELLED, REJECTED, EXPIRED |
| `DonationCondition` | `donation/entity` | NEW, USED_GOOD, USED_FAIR, PERISHABLE |
| `RequestStatus` | `request/entity` | OPEN, PARTIALLY_FULFILLED, FULFILLED, CANCELLED |
| `RequestUrgency` | `request/entity` | LOW, MEDIUM, CRITICAL |
| `MatchStatus` | `match/entity` | ACTIVE, CLOSED |
| `AllocationStatus` | `allocation/entity` | PLEDGED, MATCHED, IN_TRANSIT, DELIVERED, CANCELLED |

Embeddable value object: `Location` (address, city, optional lat/lng) in
`common`, embedded as `pickup_*` on Donation and `delivery_*` on Request via
`@AttributeOverrides`.

### Relationships (all unidirectional, all `@ManyToOne LAZY`, no cascades)

```
User ──< Donation   (donor_id)
User ──< Request    (acceptor_id)
Match ──< Allocation (match_id, NOT NULL)
Request ──< Match    (request_id)
Donation ──< Allocation (donation_id)
Request ──< Allocation (request_id)
```

No inverse `OneToMany` collections exist by design — Phase 3 repositories query
by owner/FK id. This avoids a massive lazy graph and accidental eager loading.

### Flyway migration

- `src/main/resources/db/migration/V2__domain_schema.sql` — creates `users`,
  `donations`, `requests`, `matches`, `allocations`.
- `V1__baseline.sql` was NOT modified.
- Applied + verified on both H2 (tests) and local PostgreSQL 18.

### Tables / constraints / indexes (summary)

- **Tables:** users, donations, requests, matches, allocations.
- **NOT NULL:** email, name, password_hash, role, status; item metadata;
  quantities; counters; donor/acceptor/matched_by FKs; version; created/updated.
- **UNIQUE:** users.email (`uq_users_email`).
- **CHECK:** role/status/category/condition/urgency/status enum values;
  `quantity > 0`; `allocated_quantity >= 0`; `allocated_quantity <= quantity`
  (both donations and requests); `PERISHABLE` requires `expiry_date`
  (`chk_donations_perishable_expiry`).
- **FOREIGN KEY:** donations.donor_id → users.id; requests.acceptor_id →
  users.id; matches.request_id → requests.id; matches.matched_by_id → users.id;
  allocations.{donation_id,request_id,match_id} → their tables.
- **Indexes (each justified by a known Phase 0 query):**
  `idx_donations_{donor_id,status,category}`, `idx_requests_{acceptor_id,status,urgency}`,
  `idx_matches_request_id`, `idx_allocations_{donation_id,request_id,status}`.

### Optimistic locking (`@Version` + `version BIGINT NOT NULL DEFAULT 0`)

- `Donation` and `Request` — mandated by Phase 0 §9 (matching counter writes
  must be concurrency-safe; OptimisticLockException → 409).
- `Allocation` — added per the phase brief §13 ("especially consider the
  Allocation/domain concurrency"); protects future fulfillment-status transitions.
- `User` and `Match` — intentionally NO version (not justified by any
  concurrent-mutation requirement).

### Derived quantities (never stored)

- `Donation.getAvailableQuantity()` = `quantity − allocatedQuantity`.
- `Request.getRemainingQuantity()` = `quantity − allocatedQuantity`.
- `allocated_quantity` columns are the single-writer Dev2 counters (Phase 0 §14);
  Dev1 only reads them via these derived getters.

### Tests created and results

| Test | Covers |
|---|---|
| `user/UserEntityTest` (4) | identity id, role/status round-trip, email uniqueness, required fields, audit timestamps |
| `donation/DonationEntityTest` (5) | persistence, donor relationship, defaults, derived availableQuantity, optimistic lock, non-positive quantity, perishable-expiry |
| `request/RequestEntityTest` (4) | persistence, acceptor relationship, urgency/status, derived remainingQuantity, optimistic lock, non-positive quantity |
| `allocation/AllocationEntityTest` (4) | all three relationships, split-across-requests, optimistic lock, non-positive quantity |
| `common/DatabaseSchemaTest` (6) | tables exist, FKs, unique email, CHECK constraints, indexes |

All tests are `@SpringBootTest` + `@ActiveProfiles("test")` running the **real
Flyway migrations on H2 (PostgreSQL mode)** — the H2 schema is produced by the
same `V2__domain_schema.sql`, so the tests validate the migration itself.

Result: `./mvnw clean test` → **BUILD SUCCESS, 29/29 tests pass**
(23 new Phase 2 + 6 Phase 1 regression).

### Verification performed

- `./mvnw clean test` passes (H2 + Flyway).
- App started against local PostgreSQL 18: Flyway history shows `1 baseline`,
  `2 domain schema`, both success; all 5 tables created; `allocations` has its
  3 FKs; `donations` has 7 CHECK constraints and 3 indexes; `users` unique email;
  a probe INSERT/round-trip succeeded and was rolled back.
- No secrets committed; `git status` contains only expected entity/enum/migration/
  test files plus the Phase 1 uncommitted set.

### Deviations from Phase 0 / the phase brief

1. **Match entity added** although the brief listed only User/Donation/Request/
   Allocation "at minimum". Justified: Phase 0 §14 defines the
   `allocations.match_id → matches.id` FK, so the schema is incomplete without
   it. Kept as the minimal header (request, matchedBy, status) — functional
   truth stays in Allocation.
2. **Money embeddable deferred.** Phase 0 §2 lists it, but §17 Q6/Q11 flag
   currency handling and MONETARY condition/expiry semantics as open questions.
   The universal `quantity` column already supports the Q6 default
   (quantity = amount); adding Money later is purely additive.
3. **`Category` centralized in `common`** (not `DonationCategory`) because Request
   uses the same vocabulary; avoids a request→donation package dependency.
   This also satisfies Phase 0 §18.5(d) "shared enum/status string values".
4. **`common` package extended** with `Category` and `Location` (additive,
   Dev1-owned; consistent with the shared-enum integration boundary).
5. **`UserStatus` (ACTIVE/DELETED)** added for Phase 0 §4 "account state
   (active/deleted)".
6. **`@Version` on Allocation** beyond Phase 0's explicit Donation/Request —
   brief §13 explicitly asked to consider it.
7. **Location columns are nullable** at DB level (Phase 0 §17.10 — optional for
   MONETARY); required-ness for non-monetary is a service-layer rule (Phases 7/8).
8. **No `user_roles` join table** — single role per account (Phase 0 §17.1).

### Deferred decisions

- Money embeddable + MONETARY currency/condition/expiry semantics → resolve
  Phase 0 §17 Q6/Q11 before or during Phase 4 DTO design.
- `UNIQUE(donation_id, request_id)` on allocations deliberately NOT added (a
  CANCELLED + re-match would violate it); Dev2's matching transaction must
  enforce one-active-allocation-per-pair. Revisit a partial unique index in
  Phase 9 if needed.
- Email normalization (lowercase on write) → Phase 5 auth; DB already enforces
  uniqueness via `uq_users_email`.
- Non-monetary location required-ness → Phases 7/8 service validation.
- No inverse `OneToMany` collections → Phase 3 repositories query by owner id.

### Known risks / revisit points

- `chk_donations_perishable_expiry` encodes a business rule at DB level (works
  on H2 + PG); revisit if the rule evolves.
- `@Version` on Allocation is a Phase 2 decision Dev2 should confirm during the
  fulfillment work.
- Tests use H2; PG behavior verified manually. A PG-backed CI profile is Phase 10.
- Dev2 should confirm the Match header shape (matchedBy as FK to users) when
  implementing matching in Phase 9.

---

## PHASE 2 STATUS:
COMPLETE

## CODE STATUS:
Phase 2 data model only — entities, enums, embeddable, and domain schema. No
repositories, services, controllers, DTOs, auth, or matching logic.

## DATABASE STATUS:
Flyway V1 (baseline) + V2 (domain schema) applied on `donation_matching_dev`;
tables users/donations/requests/matches/allocations with FKs, CHECK/UNIQUE
constraints, indexes, and optimistic-lock version columns.

## API STATUS:
Infrastructure only (health + error/page envelopes). No business endpoints.

## NEXT PHASE:
Phase 3 — Repository layer.
