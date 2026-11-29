# ============================================================================
# BOOTSTRAP run once in local, with an admin profile
# ============================================================================
# Creates what the main infrastructure (infra/) and GitHub Actions need before
# they can run at all:
#   - the S3 bucket that keeps the Terraform state of infra/
#   - the ECR repository the pipeline pushes the app's images to
#   - GitHub as an OIDC identity provider, so workflows log in without AWS keys
#   - two roles GitHub assumes:
#       github-ecommerce-plan    pull requests: read only, can run terraform plan
#       github-ecommerce-deploy  main / production environment: can deploy
#
# Runs on your machine with an admin profile, never in GitHub: it creates the login
# GitHub uses, and it decides what the deploy role may do.
# State: local for the very first apply (the bucket doesn't exist yet), then moved into
# the bucket with "terraform init -migrate-state" (see infra/README.md).
# ============================================================================

terraform {
  required_version = ">= 1.10.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
  }

  # state lives in the bucket this stack created. the bucket name has the account id in it,
  # so it is passed at init instead of being written here (the repository is public):
  #   terraform init -backend-config="bucket=<tf_state_bucket output>"
  backend "s3" {
    key          = "bootstrap/terraform.tfstate"
    region       = "ap-south-1"
    profile      = "ecommerce-project"
    use_lockfile = true
    encrypt      = true
  }
}

provider "aws" {
  region  = var.aws_region
  profile = var.aws_profile

  default_tags {
    tags = merge(
      {
        ManagedBy = "Terraform"
        Project   = var.project_name
        Stack     = "bootstrap"
      },
      var.custom_tags
    )
  }
}

data "aws_caller_identity" "current" {}

locals {
  account_id = data.aws_caller_identity.current.account_id

  # same short region codes as the naming module of the main stack
  region_map = {
    "ap-south-1"     = "aps1"
    "ap-southeast-1" = "apse1"
    "us-east-1"      = "use1"
    "us-west-2"      = "usw2"
    "eu-west-1"      = "euw1"
    "eu-central-1"   = "euc1"
  }
  region_short = lookup(local.region_map, var.aws_region, "unk")

  # bucket names are global across all AWS accounts, the account id keeps ours unique
  state_bucket_name = "${var.project_name}-tfstate-${local.account_id}-${local.region_short}"

  ecr_repository_name = "${var.project_name}-backend"

  # the GitHub roles are named outside the "<project>-*" prefix on purpose: the deploy
  # role may manage "<project>-*" roles (ECS task roles), but never itself
  deploy_role_name = "github-${var.project_name}-deploy"
  plan_role_name   = "github-${var.project_name}-plan"

  # who may assume the roles: "sub" claim of GitHub's token
  repo_subject_prefix = "repo:${var.github_repository}"
}
