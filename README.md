# HireFlow — Microservices Hiring & Talent Platform

[![Build Status](https://github.com/Rajkaran-new/hireflow/actions/workflows/ci.yml/badge.svg)](https://github.com/Rajkaran-new/hireflow/actions/workflows/ci.yml)
[![Version](https://img.shields.io/badge/version-1.0.0-informational.svg)](https://github.com/Rajkaran-new/hireflow)
[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![React](https://img.shields.io/badge/React-19-61dafb.svg)](https://react.dev/)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](#license)

**HireFlow** is a production-grade, event-driven hiring platform built with a **Spring Boot 3.5 / Spring Cloud** microservices backend and a **React 19 + Vite + Tailwind CSS** role-based frontend. It supports end-to-end recruitment workflows for **Candidates**, **Recruiters**, and **Admins** with distributed tracing, Prometheus/Grafana observability, Redis caching, and Resilience4j fault tolerance.

---

## Table of Contents

- [Key Features](#key-features)
- [System Architecture](#system-architecture)
- [Data Flow Diagrams (DFD)](#data-flow-diagrams-dfd)
- [Microservices Catalog](#microservices-catalog)
- [Screenshots](#screenshots)
- [Tech Stack](#tech-stack)
- [Getting Started](#getting-started)
- [Observability & Admin Tools](#observability--admin-tools)
- [Project Structure](#project-structure)
- [Testing](#testing)
- [Deployment](#deployment)
- [Author & Maintainer](#author--maintainer)
- [Contributing](#contributing)
- [License](#license)

---

## Key Features

- **Role-Based Access Control (RBAC):** JWT authentication (access + DB-backed refresh tokens) with `@PreAuthorize` enforcement for `JOB_SEEKER`, `RECRUITER`, and `ADMIN` roles.
- **Fault-Tolerant API Gateway:** Per-client-IP rate limiting (stricter on `/api/auth/login` and `/api/auth/register`), JWT pre-validation, CORS, security headers, trace-ID propagation, and weak `ETag` / `304` HTTP caching.
- **Candidate Experience:** Paginated job search, saved/bookmarked jobs (`job_service`), resume upload on applications, profile avatar upload, and a real-time notification center with unread badge.
- **Automated External Job Aggregation:** `job_service` imports listings from 10 external job boards on a 6-hour schedule (Adzuna, Findwork, JobDataLake with free API keys; Himalayas, Arbeitnow, AI Dev Jobs, AI Jobs Co, Freehire, Remotive, and Jobicy key-free), each isolated behind a Resilience4j circuit breaker.
- **Event-Driven Notifications:** `application_service` publishes domain events to Apache Kafka; `notification_service` consumes them asynchronously to create in-app and email notifications.
- **Two-Layer Caching:** Redis-backed `@Cacheable` query caching (`job_service`, `company_service`, `user_service`, 2–15 min TTLs with write eviction) paired with gateway-level HTTP `Cache-Control` + `ETag` caching.
- **Modern Frontend:** React 19 + Vite + Tailwind CSS with light/dark theme persistence, password-reset flow, confirmation dialogs on destructive actions, and a live admin monitoring deck at `/monitoring`.

---

## System Architecture

```mermaid
flowchart TB
    subgraph Client["Client Layer"]
        UI["React 19 Frontend (:5173 / :80)"]
    end

    subgraph Edge["Edge & Discovery"]
        GW["API Gateway (:8080)<br/>JWT Auth · Rate Limiter · ETag Cache"]
        EUREKA["Service Registry / Eureka (:8761)"]
        CFG["Config Server (:8888)"]
    end

    subgraph Services["Domain Microservices"]
        AUTH["Auth Service (:8081)"]
        USER["User Service (:8082)"]
        JOB["Job Service (:8083)"]
        COMP["Company Service (:8084)"]
        APP["Application Service (:8085)"]
        NOTIF["Notification Service (:8086)"]
    end

    subgraph Data["Data, Cache & Messaging"]
        PG[("PostgreSQL (:5432)")]
        REDIS[("Redis (:6379)")]
        KAFKA["Apache Kafka (:9092)"]
        EXT["10 External Job Boards"]
    end

    subgraph Obs["Observability"]
        ZIPKIN["Zipkin Tracing (:9411)"]
        PROM["Prometheus Metrics"]
        GRAF["Grafana Dashboards"]
    end

    UI -->|HTTP / REST| GW
    GW --> AUTH & USER & JOB & COMP & APP & NOTIF
    AUTH -->|Resilience4j WebClient| USER
    JOB -->|6h Scheduler + Circuit Breakers| EXT

    Services -.->|Register / Discover| EUREKA
    Services -.->|Fetch Config| CFG

    AUTH & USER & JOB & COMP & APP & NOTIF --> PG
    USER & JOB & COMP --> REDIS
    APP -->|Publish Events| KAFKA
    KAFKA -->|Consume Events| NOTIF

    GW & Services -.->|Spans| ZIPKIN
    GW & Services -.->|/actuator/prometheus| PROM
    PROM --> GRAF
```

---

## Data Flow Diagrams (DFD)

### Level 0 — Context Diagram

```mermaid
flowchart LR
    CAND(["Candidate (JOB_SEEKER)"])
    REC(["Recruiter (RECRUITER)"])
    ADM(["Admin (ADMIN)"])
    EXT(["External Job Boards"])

    HF(("HireFlow Platform"))

    CAND -->|"Register, profile, resume, job search, apply"| HF
    HF -->|"Job listings, application status, notifications"| CAND

    REC -->|"Company profile, job postings, status updates"| HF
    HF -->|"Candidate applications, analytics"| REC

    ADM -->|"Moderation, system health queries"| HF
    HF -->|"Metrics, circuit breaker state, traces"| ADM

    EXT -->|"Scheduled job feed imports"| HF
```

### Level 1 — Microservices & Data Flow

```mermaid
flowchart TB
    USR(["Users (Candidate / Recruiter / Admin)"]) -->|"HTTPS + JWT"| P1["1.0 API Gateway & Auth<br/>(api_gateway, auth_service)"]
    P1 <-->|"Credentials & Refresh Tokens"| D1[("D1: Users & Tokens DB")]

    P1 -->|"Profile & Skills"| P2["2.0 Profile Management<br/>(user_service)"]
    P2 <-->|"Profiles, Skills, Avatars"| D2[("D2: Profiles DB + Disk")]
    P2 <-->|"Cached Profiles"| C1[("Redis Cache")]

    P1 -->|"Job Search & Bookmarks"| P3["3.0 Job & Company Catalog<br/>(job_service, company_service)"]
    EXT(["External Job Boards"]) -->|"6h Import"| P3
    P3 <-->|"Jobs, Companies, Saved Jobs"| D3[("D3: Jobs & Companies DB")]
    P3 <-->|"Cached Listings"| C1

    P1 -->|"Apply / Update Status"| P4["4.0 Application Processing<br/>(application_service)"]
    P4 <-->|"Applications & Resumes"| D4[("D4: Applications DB + Disk")]
    P4 -->|"application-events"| K1(("Kafka Broker"))

    K1 -->|"Consume Event"| P5["5.0 Notification Engine<br/>(notification_service)"]
    P5 -->|"Persist Alerts"| D5[("D5: Notifications DB")]
    P5 -->|"In-App Alerts & Email"| USR
```

---

## Microservices Catalog

| Service | Port | Bounded Context | Key Technologies |
|---|---:|---|---|
| `api_gateway` | `8080` | Edge routing, JWT filter, rate limiting, ETag caching | Spring Cloud Gateway, Redis/Bucket4j |
| `auth_service` | `8081` | Registration, login, JWT & refresh tokens, password reset | Spring Security, Resilience4j, PostgreSQL |
| `user_service` | `8082` | Candidate/recruiter profiles, skills, avatar uploads | Spring Data JPA, Redis, Local Storage |
| `job_service` | `8083` | Job CRUD, search/pagination, saved jobs, 10-board importer | Spring Data JPA, Redis, Resilience4j |
| `company_service` | `8084` | Company profiles and recruiter associations | Spring Data JPA, Redis |
| `application_service` | `8085` | Job applications, status state machine, resume uploads | Spring Data JPA, Kafka Producer |
| `notification_service` | `8086` | Async notifications (in-app & SMTP email) | Spring Kafka Consumer, JavaMail |
| `service_registry` | `8761` | Service discovery | Netflix Eureka Server |
| `config_server` | `8888` | Centralized configuration | Spring Cloud Config |

---

## Screenshots

| | |
|---|---|
| ![Login](samples/login-page.png) | ![Admin dashboard](samples/admin-dashboard.jpeg) |
| ![Jobs](samples/jobs-page.jpeg) | ![Monitoring dashboard](samples/monitoring-page.jpeg) |

---

## Tech Stack

- **Backend:** Java 21, Spring Boot 3.5.11, Spring Cloud 2025.0.1 (Gateway, Eureka, Config Server), Resilience4j
- **Frontend:** React 19, Vite, Tailwind CSS, TanStack React Query, Axios, Zod
- **Data & Messaging:** PostgreSQL, Redis, Apache Kafka + Zookeeper
- **Observability:** Prometheus, Zipkin, Grafana, k6 load testing
- **Testing & CI:** JUnit 5, JaCoCo, Vitest, React Testing Library, Playwright, GitHub Actions, Docker Compose

---

## Getting Started

### Prerequisites

- **Java 21+**
- **Node.js 22+**
- **Docker & Docker Compose**

### 1. Clone & Configure

```bash
git clone https://github.com/Rajkaran-new/hireflow.git
cd hireflow
cp .env.example .env
cp frontend/.env.example frontend/.env
```

- Root `.env` configures backend secrets (`JWT_SECRET`, `CORS_ALLOWED_ORIGINS`, `MAIL_USERNAME`/`MAIL_PASSWORD`).
- `frontend/.env` configures `VITE_API_BASE_URL`, `VITE_ALLOW_SELF_REGISTER`, and `VITE_ZIPKIN_URL`.
- See [`STARTUP.md`](./STARTUP.md) for running services directly from source without Docker.

### 2. Run Full Stack with Docker Compose

```bash
docker compose up -d --build
```

A default seeded admin account is available in Compose (`admin@hireflow.local` / `Pass123!`, configurable via `ADMIN_SEED_*` env vars — see [`API_DOCS.md`](./API_DOCS.md)).

### 3. Run Frontend Dev Server (Optional)

```bash
cd frontend
npm install
npm run dev
```

### 4. Run Local Validation Scripts

```powershell
./scripts/synthetic-checks.ps1   # route/guard smoke checks against the gateway
./scripts/journey-checks.ps1     # candidate/employer/admin end-to-end flows
```

Additional local-ops scripts (bootstrap, demo data seeding, DB backup/restore, failure-injection drills, and health dashboard) live in `scripts/` — see [`STARTUP.md`](./STARTUP.md).

---

## Observability & Admin Tools

- **Admin Monitoring Dashboard:** Available at `/monitoring` (`ADMIN` role required) — live per-service health, heap/CPU, DB connections, request counts, circuit-breaker states, and gateway rate-limit rejections with sparklines and JSON export.
- **Zipkin:** Distributed traces across all 7 HTTP-facing services at `http://localhost:9411/zipkin/`.
- **Prometheus:** Every service exposes `/actuator/prometheus` (scrape config in [`API_DOCS.md`](./API_DOCS.md)).
- **Grafana:** Pre-built dashboards in `operations/grafana/dashboards/` (service overview, Kafka/DB overview).
- **k6 Load Tests:** Scripts in `performance/k6/` (`k6 run performance/k6/login-search-apply.js`).

---

## Project Structure

```text
hireflow/
├── api_gateway/            # Spring Cloud Gateway, JWT filter, rate limiter, ETag cache
├── auth_service/           # Authentication, JWT/refresh tokens, password reset
├── user_service/           # Profiles, skills, avatar storage
├── job_service/            # Jobs, search, bookmarks, external job board importer
├── company_service/        # Companies & recruiters
├── application_service/    # Applications, state machine, resume storage, Kafka producer
├── notification_service/   # Kafka consumer, in-app & email notifications
├── service_registry/       # Eureka discovery server
├── config_server/          # Centralized Spring Cloud Config
├── frontend/               # React 19 + Vite + Tailwind app
├── operations/grafana/     # Grafana dashboard JSONs
├── performance/k6/         # k6 load testing scripts
├── scripts/                # PowerShell ops, validation, seeding & deploy templates
├── .github/workflows/      # GitHub Actions CI/CD pipeline
├── docker-compose.yml      # Full local stack (15 containers)
├── docker-compose.core.yml # Backend split compose (cloud private subnet)
├── docker-compose.edge.yml # Frontend/proxy split compose (cloud public subnet)
├── API_DOCS.md             # Full API reference, DFDs & architecture notes
├── STARTUP.md              # Local run-from-source & ops scripts guide
├── ENVIRONMENTS.md         # Dev/UAT/Prod Spring profiles & branch flow
├── OCI_DEPLOYMENT_GUIDE.md # Oracle Cloud Always Free 3-VM deployment guide
└── AWS_DEPLOYMENT_GUIDE.md # Single-EC2 AWS deployment guide
```

---

## Testing

- **Backend:** `./mvnw clean verify` per service (JaCoCo coverage reports generated via root `pom.xml`). Unit/integration tests cover `job_service`, `application_service`, `auth_service`, `user_service`, `company_service`, `notification_service`, and `api_gateway`.
- **Frontend:** `npm run test` (Vitest + React Testing Library) and `npm run test:e2e` (Playwright).
- **CI Pipeline:** GitHub Actions runs the full backend test matrix, frontend tests, Docker builds, and an integration smoke stage against the full Compose stack.

---

## Deployment

Three deployment paths are documented:

1. **Oracle Cloud Always Free (3-VM Split, Free):** [`OCI_DEPLOYMENT_GUIDE.md`](./OCI_DEPLOYMENT_GUIDE.md) — `docker-compose.core.yml` on a private-subnet VM + `docker-compose.edge.yml` reverse proxy on a public-subnet VM.
2. **AWS EC2 (Single Instance, Paid):** [`AWS_DEPLOYMENT_GUIDE.md`](./AWS_DEPLOYMENT_GUIDE.md) — full `docker-compose.yml` on a right-sized EC2 instance with Elastic IP, CORS, and AWS Budgets safety net.
3. **CI-Driven SSH Deploy (Template):** `scripts/deploy-uat.sh` and `scripts/deploy-production.sh` wired into `.github/workflows/ci.yml` — see [`DEPLOYMENT_SCRIPTS.md`](./DEPLOYMENT_SCRIPTS.md) and [`ENVIRONMENTS.md`](./ENVIRONMENTS.md).

---

## Author & Maintainer

- **Rajkaran Yadav** — [GitHub (@Rajkaran-new)](https://github.com/Rajkaran-new) · [yadavrajkaran854@gmail.com](mailto:yadavrajkaran854@gmail.com)

---

## Contributing

Contributions are welcome! Please open an issue or submit a pull request.

---

## License

MIT — Copyright (c) 2026 Rajkaran Yadav
