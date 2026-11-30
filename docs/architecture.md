# Architecture

How the shop is put together, in pictures.

1. [The big picture](#1-the-big-picture)
2. [What runs on AWS](#2-what-runs-on-aws)
3. [Inside the app](#3-inside-the-app)
4. [Placing and paying for an order](#4-placing-and-paying-for-an-order)
5. [Order, item and payment states](#5-order-item-and-payment-states)
6. [Order emails through the outbox](#6-order-emails-through-the-outbox)
7. [Login with Google](#7-login-with-google)
8. [From a push to the live site](#8-from-a-push-to-the-live-site)
9. [Database tables](#9-database-tables)

## 1. The big picture

Who talks to the app, and who the app talks to.

![Customers, sellers and admins use the app; the app talks to PostgreSQL, Auth0 and Google, Razorpay, Cashfree and Mailtrap](diagrams/fig-1-01-system.png)

## 2. What runs on AWS

Everything sits in one region (Mumbai, `ap-south-1`) and is made with Terraform (`infra/`).
The database is in private subnets, so nothing from the internet can reach it, only the app can.

![DNS points to the load balancer, which sends traffic to the ECS Fargate task; the task uses RDS, ECR, Parameter Store, Secrets Manager and CloudWatch](diagrams/fig-6-01-aws.png)

Security groups allow only these paths: internet to the load balancer, load balancer to the app, app to the database.

## 3. Inside the app

The code is split in layers. Controllers take the request, services hold the rules, repositories talk to the database.
Payment providers sit behind one `PaymentGateway` interface, so adding a provider doesn't change the services.

![Security filter, controllers, services, payment gateways, background jobs and the database](diagrams/fig-3-01-layers.png)

The main classes:

**Users and login**

![User, roles, profiles, refresh tokens and login codes, with the auth services](diagrams/fig-3-02-class-auth.png)

**Catalog, cart and orders**

![Product and category extend BaseModel; cart and order hold their items; SelfOrderService locks the cart and creates the order](diagrams/fig-3-03-class-orders.png)

**Payments**

![Razorpay, Cashfree and the fake gateway implement PaymentGateway; the registry holds them; SelfPaymentService picks one](diagrams/fig-3-04-class-payments.png)

## 4. Placing and paying for an order

Placing an order goes through these steps inside the app. The stock is taken with one `UPDATE` per product that only
works if enough is left, so two customers can never buy the same last item.

![Checkout: JWT filter, OrderController, SelfOrderService, then lock cart, take stock and save the order in one transaction](diagrams/fig-5-01-checkout-flow.png)

Then the payment. The browser is never trusted with the result. After a payment, the app always asks the provider itself.
If the webhook gets lost, the payment check job asks again every 5 minutes.

![Numbered steps from placing the order to the order becoming PAID, with Razorpay or Cashfree](diagrams/fig-5-06-payment-flow.png)

If nobody pays, the order expiry job closes the order after 30 minutes (plus 10 minutes grace for a payment
already started) and puts the stock back on sale.

## 5. Order, item and payment states

**Order**

![PLACED goes to PAID, CANCELLED or EXPIRED; PAID goes to COMPLETED](diagrams/fig-3-05-order-states.png)

Stock goes back on sale when an order is cancelled or expires.

**Order item** (each seller moves their own items)

![PENDING goes to SHIPPED then DELIVERED, or to CANCELLED](diagrams/fig-3-06-item-states.png)

**Payment** (an order can have more than one try)

![CREATED goes to SUCCESS or FAILED](diagrams/fig-3-07-payment-states.png)

## 6. Order emails through the outbox

The order change and its "send an email" event are saved in the same database transaction.
So an email is never lost, and never sent for a change that was rolled back.
A job sends the saved events later, and tries again if sending fails.

![The service writes the order and the outbox event together; the relay takes due events, sends the email and marks them SENT or retries](diagrams/fig-5-07-outbox.png)

Events: `ORDER_PLACED`, `ORDER_PAID`, `ORDER_SHIPPED`, `ORDER_CANCELLED`, `ORDER_EXPIRED`.

## 7. Login with Google

Auth0 handles Google. The app never sees a Google password, and the tokens never go in the URL:
the browser only gets a one-time code that works once, for 5 minutes.

![Browser to app to Auth0 to Google and back, ending with the one-time code swapped for tokens](diagrams/fig-7-01-google-login.png)

If the email already belongs to a password account, the login stops and the customer is asked
to log in with the password and link Google from there.

## 8. From a push to the live site

GitHub Actions logs in to AWS with OIDC, so no AWS keys are stored in GitHub.
Changes to the live site wait for a person to approve them.

![Push, CI tests and Docker build, then OIDC login, image to ECR, terraform plan, approval, terraform apply and ECS](diagrams/fig-6-02-cicd.png)

## 9. Database tables

The main tables and how they connect. Flyway creates them (`src/main/resources/db/migration`).

![Tables with their keys: users, roles, profiles, tokens, carts, products, orders, order items and payments](diagrams/fig-4-01-er.png)

Two more tables work on their own: `outbox_events` (the emails waiting to go out) and `shedlock`
(which app instance is running a job right now).
