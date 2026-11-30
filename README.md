# Ecommerce Master Backend

[![Ecommerce Backend CI](https://github.com/404shades/WoolfMastersProject/actions/workflows/actions.yml/badge.svg)](https://github.com/404shades/WoolfMastersProject/actions/workflows/actions.yml)
[![Deploy](https://github.com/404shades/WoolfMastersProject/actions/workflows/deploy.yml/badge.svg)](https://github.com/404shades/WoolfMastersProject/actions/workflows/deploy.yml)

Spring Boot backend of a multi-vendor shop: catalog search, cart, orders with stock reservation,
payments (Cashfree, Razorpay), order emails through a transactional outbox, customer login with Auth0 (email/password and Google).

How it is built, with diagrams: [docs/architecture.md](docs/architecture.md)

## Try it online

The app is running at https://ecommerce-api.rohantech.tech. Open the API page there:

https://ecommerce-api.rohantech.tech/swagger-ui.html

Everything below is done from that page. Open an endpoint, click **Try it out**, change the example body, then **Execute**.

You don't need to copy tokens around. When a login works, the page fills in the token for you
(the lock icons close) and keeps it after a page reload. A token lasts 15 minutes, after that call `/auth/refresh`
or log in again.

Payments are in test mode. No real money moves.

### 1. Make a customer account

Or skip this and use the demo customer from [Demo accounts](#demo-accounts).

- `POST /auth/signup` with your name, an email and a password. The email doesn't have to be real.
- `POST /auth/login` with the same email and password.

You can also log in with Google: open https://ecommerce-api.rohantech.tech/auth/customer/oauth2/authorization/google
in the browser. Google asks which account to use, and you end up on a page with your token.
Click **Copy token**, then on the API page click **Authorize** and paste it.
If that Gmail address already has a password account here, the page says so. Log in with the password instead,
then you can link Google to it with `POST /users/me/linked-accounts/google`.

<img src="docs/images/google-login-result.png" alt="Page shown after Google login, with the access token" width="420">

### 2. Find something to buy

- `GET /products` lists everything. Try `q=charger`, `minPrice`, `maxPrice` or `sortBy=price`.
- Copy the `sysId` of a product you like.

### 3. Cart and order

- `POST /cart/items` with `{"productId": "<sysId>", "quantity": 1}`
- `GET /cart` to see it.
- `POST /orders` with `{"shippingAddress": "12 MG Road, Pune"}`. Copy the `orderId`.

The stock is kept aside for your order. If you don't pay within 30 minutes the order expires
and the stock goes back on sale. You can also cancel it yourself with `POST /orders/{orderId}/cancel`.

### 4. Pay

- `POST /orders/{orderId}/payments`. The answer has a `checkoutUrl`. Open it in the browser.
- The provider is picked at random each time, Razorpay or Cashfree, so both can be tried.
  If you want the other one, start another payment on the same order (it may take a try or two).
- Click **Pay** and follow the hint shown under it:
  - **Cashfree**: choose Wallets, then Test Wallet, Proceed to Pay, then Success.
  - **Razorpay**: it first asks for a mobile number, use your own. Then Netbanking, any bank, then Success.
- The page waits for the provider to confirm and then shows **Paid**. `GET /orders/{orderId}` now says `PAID`.

Click Failure instead of Success to see a failed payment.

| | Checkout page | After clicking Pay |
|---|---|---|
| **Cashfree** | <img src="docs/images/cashfree-checkout-page.png" alt="Checkout page for a Cashfree payment" width="360"> | <img src="docs/images/cashfree-window.png" alt="Cashfree payment window" width="400"> |
| **Razorpay** | <img src="docs/images/razorpay-checkout-page.png" alt="Checkout page for a Razorpay payment" width="360"> | <img src="docs/images/razorpay-window.png" alt="Razorpay payment window" width="400"> |

### 5. Ship and deliver as the seller

All products belong to the demo seller, see [Demo accounts](#demo-accounts) below.

- `POST /auth/login` as the seller.
- `GET /vendor/order-items` shows the items you have to send. Copy the `itemId`.
- `PATCH /vendor/order-items/{itemId}/ship`, then `PATCH /vendor/order-items/{itemId}/deliver`.
- Log in as the customer again: the order is now `COMPLETED`.

Doing a step out of order (for example delivering before shipping) gives a `409` with the reason.
The seller can't open the `/admin` endpoints, they answer `403`.

Order emails (placed, paid, shipped, delivered) are sent to a test inbox, so you won't get them yourself.

### Demo accounts

| Role | Email | Password | What it can do |
|---|---|---|---|
| Seller | `demo-seller@ecommerce.com` | `seller` | Sells all the demo products, ships and delivers their orders |
| Admin | `admin@ecommerce.com` | `admin` | Sees all users and orders, approves or rejects sellers (`/admin` endpoints) |
| Customer | `demo-customer@ecommerce.com` | `customer` | Shop, pay, cancel, see own orders. Has a saved address, so `POST /orders` works without a `shippingAddress` |

Log in with `POST /auth/login`. Everyone shares the demo customer, so you may see other reviewers' orders there.
To keep your orders to yourself, make your own customer account (step 1).
These passwords are only for the review and will be changed after it.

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
