# Database Schema (Phase 2)

ER diagram for the domain model. Source of truth: `V2__domain_schema.sql` (Flyway).
Interactive DBML version: [`er-diagram.dbml`](./er-diagram.dbml) — paste into [dbdiagram.io](https://dbdiagram.io).

```mermaid
erDiagram
    USERS {
        bigint id PK
        varchar(255) email UK "unique"
        varchar(255) name
        varchar(255) password_hash
        varchar(20) role "DONOR | ACCEPTOR | ADMIN"
        varchar(20) status "ACTIVE | DELETED"
        timestamp created_at
        timestamp updated_at
        varchar(255) created_by
        varchar(255) updated_by
    }

    DONATIONS {
        bigint id PK
        bigint donor_id FK
        varchar(20) category "FOOD | MEDICAL | CLOTHING | MONETARY | OTHER"
        varchar(255) item_name
        varchar(20) condition "NEW | USED_GOOD | USED_FAIR | PERISHABLE"
        integer quantity "> 0"
        integer allocated_quantity "0 <= allocated <= quantity; Dev2 writes"
        date expiry_date "required when PERISHABLE"
        varchar(255) pickup_address
        varchar(100) pickup_city
        double pickup_latitude
        double pickup_longitude
        varchar(30) status "AVAILABLE | PARTIALLY_ALLOCATED | FULLY_ALLOCATED | CANCELLED | REJECTED | EXPIRED"
        bigint version "optimistic lock"
        timestamp created_at
        timestamp updated_at
        varchar(255) created_by
        varchar(255) updated_by
    }

    REQUESTS {
        bigint id PK
        bigint acceptor_id FK
        varchar(255) item_name
        varchar(20) category "FOOD | MEDICAL | CLOTHING | MONETARY | OTHER"
        varchar(20) urgency "LOW | MEDIUM | CRITICAL"
        integer quantity "> 0"
        integer allocated_quantity "0 <= allocated <= quantity; Dev2 writes"
        varchar(255) delivery_address
        varchar(100) delivery_city
        double delivery_latitude
        double delivery_longitude
        varchar(1000) purpose
        varchar(30) status "OPEN | PARTIALLY_FULFILLED | FULFILLED | CANCELLED"
        bigint version "optimistic lock"
        timestamp created_at
        timestamp updated_at
        varchar(255) created_by
        varchar(255) updated_by
    }

    MATCHES {
        bigint id PK
        bigint request_id FK
        bigint matched_by_id FK "admin (users.id)"
        varchar(20) status "ACTIVE | CLOSED"
        timestamp created_at
        timestamp updated_at
        varchar(255) created_by
        varchar(255) updated_by
    }

    ALLOCATIONS {
        bigint id PK
        bigint donation_id FK
        bigint request_id FK
        bigint match_id FK
        integer quantity "> 0"
        varchar(20) status "PLEDGED | MATCHED | IN_TRANSIT | DELIVERED | CANCELLED"
        bigint version "optimistic lock"
        timestamp created_at
        timestamp updated_at
        varchar(255) created_by
        varchar(255) updated_by
    }

    USERS ||--o{ DONATIONS : "donor (1 : N)"
    USERS ||--o{ REQUESTS : "acceptor (1 : N)"
    USERS ||--o{ MATCHES : "matched_by (1 : N)"
    REQUESTS ||--o{ MATCHES : "request (1 : N)"
    DONATIONS ||--o{ ALLOCATIONS : "donation (1 : N)"
    REQUESTS ||--o{ ALLOCATIONS : "request (1 : N)"
    MATCHES ||--o{ ALLOCATIONS : "match (1 : N)"
```

## Relationships summary

| From | To | Cardinality | FK column |
|---|---|---|---|
| `users` | `donations` | 1 : N | `donations.donor_id` |
| `users` | `requests` | 1 : N | `requests.acceptor_id` |
| `users` | `matches` | 1 : N | `matches.matched_by_id` |
| `requests` | `matches` | 1 : N | `matches.request_id` |
| `donations` | `allocations` | 1 : N | `allocations.donation_id` |
| `requests` | `allocations` | 1 : N | `allocations.request_id` |
| `matches` | `allocations` | 1 : N | `allocations.match_id` |

`Allocation` is the first-class join row that enables partial/split matching: one
request can receive allocations from several donations, and one donation can be
split across several requests. `donations.allocated_quantity` and
`requests.allocated_quantity` are single-writer counters (Dev2 writes, Dev1 reads).

## Indexes

- `donations`: `(donor_id)`, `(status)`, `(category)`
- `requests`: `(acceptor_id)`, `(status)`, `(urgency)`
- `matches`: `(request_id)`
- `allocations`: `(donation_id)`, `(request_id)`, `(status)`
