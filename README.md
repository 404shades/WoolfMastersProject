# Ecommerce Master Backend

[![Ecommerce Backend CI](https://github.com/404shades/WoolfMastersProject/actions/workflows/actions.yml/badge.svg)](https://github.com/404shades/WoolfMastersProject/actions/workflows/actions.yml)
[![Deploy](https://github.com/404shades/WoolfMastersProject/actions/workflows/deploy.yml/badge.svg)](https://github.com/404shades/WoolfMastersProject/actions/workflows/deploy.yml)

Spring Boot backend of a multi-vendor shop: catalog search, cart, orders with stock reservation,
payments (Cashfree, Razorpay), order emails through a transactional outbox, customer login with Auth0 (email/password and Google).

## Run it

With Docker (Postgres included):

```bash
cp .env.example .env    # fill in JWT_SECRET, ADMIN_PASSWORD, POSTGRES_PASSWORD and the keys you have
docker compose up --build
```

Without Docker: Java 21 and a Postgres database, settings as environment variables (see `.env.example`), then

```bash
./mvnw spring-boot:run
```

API docs: http://localhost:8080/swagger-ui.html

## Tests

```bash
./mvnw test
```

Needs a Postgres database (same `POSTGRES_*` variables). CI runs every test on each push against Postgres 16
and checks that the Docker image builds.
