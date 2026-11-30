# Infrastructure (AWS, Terraform)

The app runs on ECS Fargate behind an Application Load Balancer, with Postgres on RDS.
GitHub Actions builds the image, pushes it to ECR and runs Terraform. It logs in to AWS with
OIDC: no AWS keys are stored in GitHub.

| Folder | What | Who runs it |
|---|---|---|
| `bootstrap/` | state bucket, ECR repository, GitHub OIDC login, the two GitHub roles | you, by hand (once, then rarely) |
| `.` | network, database, load balancer, ECS | GitHub Actions |

##  Bootstrap Infra Requirements

Run once by hand with Terraform 1.10+ and the `ecommerce-project` AWS profile (admin rights),
never in GitHub: it creates the login GitHub uses and decides what the deploy role may do.
`terraform output` (after the init below) prints the values for GitHub.

It creates:

- **ECR repository `ecommerce-backend`**: the app's images. Tags can't be overwritten (each deploy
  is `:<git-sha>`), every image is scanned on push, the last 20 are kept for rollbacks.
- **S3 bucket `ecommerce-tfstate-<account>-aps1`**: the Terraform state of the main stack. Versioned,
  encrypted, never public, https only, protected from `terraform destroy`.
- **GitHub OIDC provider**: AWS accepts sign-ins from GitHub Actions.
- **Role `github-ecommerce-plan`**: read only, for `terraform plan` on pull requests.
- **Role `github-ecommerce-deploy`**: deploys. Only runs on `main` or in the `production`
  environment can use it, never a pull request. It can manage the app's services in this region,
  `ecommerce-*` IAM roles for ECS tasks and parameters under `/ecommerce/`, push only to its own
  ECR repository, nothing else.

### Where the bootstrap's state lives

The very first apply had to keep its state in a local file (the bucket didn't exist yet). It was
then moved into the bucket (`bootstrap/terraform.tfstate`) and the local copy deleted. The backend
block is in `bootstrap/main.tf`; the bucket name has the account id in it, so it is passed at init
instead of being written in this public repository. To change the bootstrap later, from any
machine with the `ecommerce-project` profile:

```bash
cd infra/bootstrap
terraform init -backend-config="bucket=ecommerce-tfstate-<account>-aps1"
terraform plan
terraform apply
```

## Then in GitHub

Repository → Settings → Secrets and variables → Actions.

**Variables** (from `terraform output`, none of them is secret):

| Name | Value |
|---|---|
| `AWS_REGION` | `aws_region` |
| `TF_STATE_BUCKET` | `tf_state_bucket` |
| `ECR_REPOSITORY` | `ecr_repository` |
| `AWS_DEPLOY_ROLE_ARN` | `aws_deploy_role_arn` |
| `AWS_PLAN_ROLE_ARN` | `aws_plan_role_arn` |
| `AUTH0_DOMAIN` | your Auth0 domain, ex: `dev-xxxx.us.auth0.com` |

**Secrets** (the app's own, copied into SSM Parameter Store on each deploy):

| Name | What |
|---|---|
| `JWT_SECRET` | `openssl rand -base64 48` |
| `ADMIN_PASSWORD` | password of the first admin account |
| `AUTH0_CLIENT_ID`, `AUTH0_CLIENT_SECRET` | Auth0 application |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Razorpay test mode |
| `CASHFREE_CLIENT_ID`, `CASHFREE_CLIENT_SECRET` | Cashfree sandbox |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP for order emails |
| `DEMO_SELLER_PASSWORD` | password of the demo seller `demo-seller@ecommerce.com` (demo data is on in dev). Not set: no demo data |

The database password is not one of them: RDS generates it and keeps it in Secrets Manager.

**Environment**: Settings → Environments → New environment `production`. Add yourself under
"Required reviewers" if every deploy should wait for your approval.

## Deploying (GitHub Actions → Deploy)

Runs by itself after **Ecommerce Backend CI** passes on `main`:

1. **Build and push image**: on an ARM runner, pushed to ECR as `:<git sha>` (skipped if already there).
2. **Terraform plan**: what would change, on the run's summary page. Read it before approving.
3. **Apply (needs approval)**: waits for a reviewer of the `production` environment, copies the
   app secrets from GitHub into SSM (`/ecommerce/dev/*`, only changed ones), runs `terraform apply`
   (waits until the new tasks are healthy, a broken version is rolled back by ECS), then checks
   `/actuator/health` over https.

**Roll back**: Actions → Deploy → Run workflow, `image_tag` = an earlier git sha (still in ECR).

**Restart** (ex: the database password rotated, it changes every 60 days): Run workflow with
`force_restart` ticked. New tasks read the current secrets.

After the first deploy, point the domain at the load balancer: a CNAME record
`ecommerce-api` → the `alb_dns_name` shown on the run's summary page (DNS is at dns.host, not Route 53).
