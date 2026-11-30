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

  # prod data can't be deleted by accident, dev can be torn down after a review
  deletion_protection = var.environment == "prod"
}
