# ============================================================================
# ECOMMERCE BACKEND INFRASTRUCTURE
# Network, database, load balancer and ECS for the Spring Boot backend.
# Applied by GitHub Actions (see .github/workflows), state in the bootstrap's S3 bucket.
# ============================================================================

terraform {
  required_version = ">= 1.10.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
  }

  backend "s3" {
    use_lockfile = true
    encrypt      = true
  }
}

# credentials come from the environment: GitHub's OIDC role in CI,
provider "aws" {
  region = var.aws_region

  default_tags {
    tags = merge(
      {
        ManagedBy   = "Terraform"
        Project     = var.project_name
        Environment = var.environment
      },
      var.custom_tags
    )
  }
}

# ============================================================================
# Centralized naming
# ============================================================================
module "naming" {
  source = "./modules/naming"

  project     = var.project_name
  environment = var.environment
  region      = var.aws_region
}

# ============================================================================
# Base infrastructure
# ============================================================================
module "vpc" {
  source = "./modules/vpc"

  name_prefix          = module.naming.prefix
  vpc_cidr             = var.vpc_cidr
  availability_zones   = var.availability_zones
  public_subnet_cidrs  = var.public_subnet_cidrs
  private_subnet_cidrs = var.private_subnet_cidrs
}

module "security_groups" {
  source = "./modules/security-groups"

  name_prefix    = module.naming.prefix
  vpc_id         = module.vpc.vpc_id
  container_port = var.container_port
  database_port  = var.database_port
}

# ============================================================================
# Database
# ============================================================================
module "rds" {
  source = "./modules/rds"

  identifier         = module.naming.rds_identifier
  private_subnet_ids = module.vpc.private_subnet_ids
  security_group_id  = module.security_groups.rds_security_group_id

  engine_major_version     = var.database_engine_version
  instance_class           = var.database_instance_class
  db_name                  = var.database_name
  master_username          = var.database_username
  port                     = var.database_port
  allocated_storage_gb     = var.database_storage_gb
  max_allocated_storage_gb = var.database_max_storage_gb
  multi_az                 = var.database_multi_az
  backup_retention_days    = var.database_backup_retention_days
  password_rotation_days   = var.database_password_rotation_days

  # prod data can't be deleted by accident, dev can be torn down after a review
  deletion_protection = var.environment == "prod"
}

# ============================================================================
# Load balancer and ECS
# ============================================================================
data "aws_caller_identity" "current" {}

# created by the bootstrap, the pipeline pushes "<repository>:<git sha>" before apply
data "aws_ecr_repository" "app" {
  name = "${var.project_name}-backend"
}

locals {
  app_url = var.domain_name != "" ? "https://${var.domain_name}" : "http://${module.alb.alb_dns_name}"

  ssm_path_arn = "arn:aws:ssm:${var.aws_region}:${data.aws_caller_identity.current.account_id}:parameter${module.naming.ssm_path}"

  # plain settings of the app (application.properties reads them)
  app_environment = merge(
    {
      POSTGRES_URL  = module.rds.address
      POSTGRES_PORT = tostring(module.rds.port)
      POSTGRES_DB   = module.rds.db_name
      POSTGRES_USER = module.rds.master_username

      AUTH0_DOMAIN     = var.auth0_domain
      ADMIN_EMAIL      = var.admin_email
      PAYMENT_PROVIDER = var.payment_provider

      NOTIFICATION_CHANNEL = var.notification_channel
      MAIL_HOST            = var.mail_host
      MAIL_PORT            = tostring(var.mail_port)
      MAIL_FROM            = var.mail_from

      # every SQL statement in the log is noise in a deployed app
      SPRING_JPA_SHOW_SQL = "false"

      # demo seller and catalog for reviewers (its password is the DEMO_SELLER_PASSWORD secret)
      DEMO_DATA_ENABLED = tostring(var.demo_data_enabled)
    },
    var.domain_name != "" ? {
      CASHFREE_NOTIFY_URL = "https://${var.domain_name}/payments/webhooks/cashfree"
    } : {},
    var.extra_environment_variables
  )

  # secret settings: only references, ECS reads the values when a task starts.
  # the pipeline writes them to SSM from GitHub secrets, the database password is RDS's own
  app_secrets = merge(
    { for name in var.app_secret_names : name => "${local.ssm_path_arn}${name}" },
    { POSTGRES_PASSWORD = "${module.rds.master_user_secret_arn}:password::" }
  )
}

module "alb" {
  source = "./modules/alb"

  alb_name              = module.naming.alb_name
  target_group_name     = module.naming.target_group_name
  vpc_id                = module.vpc.vpc_id
  public_subnet_ids     = module.vpc.public_subnet_ids
  alb_security_group_id = module.security_groups.alb_security_group_id
  container_port        = var.container_port
  certificate_arn       = var.certificate_arn

  enable_deletion_protection = var.environment == "prod"
}

module "ecs_cluster" {
  source = "./modules/ecs-cluster"

  cluster_name       = module.naming.ecs_cluster_name
  container_insights = var.ecs_container_insights
}

module "ecs_service" {
  source = "./modules/ecs-service"

  service_name = module.naming.ecs_service_name
  cluster_id   = module.ecs_cluster.cluster_id
  image        = "${data.aws_ecr_repository.app.repository_url}:${var.image_tag}"

  container_port = var.container_port
  cpu            = var.task_cpu
  memory         = var.task_memory
  desired_count  = var.desired_count

  subnet_ids        = module.vpc.public_subnet_ids
  security_group_id = module.security_groups.ecs_task_security_group_id
  target_group_arn  = module.alb.target_group_arn

  environment_variables  = local.app_environment
  secrets                = local.app_secrets
  ssm_parameter_path_arn = local.ssm_path_arn
  secrets_manager_arns   = [module.rds.master_user_secret_arn]

  log_group_name      = module.naming.log_group_name
  log_retention_days  = var.log_retention_days
  execution_role_name = module.naming.iam_execution_role_name
  task_role_name      = module.naming.iam_task_role_name

  # the listener must exist before tasks register in the target group
  depends_on = [module.alb]
}
