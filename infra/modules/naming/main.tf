# ============================================================================
# Naming Module - one place for every resource name
# ============================================================================
# Pattern: {project}-{env}-{region}-{resource}, ex: ecommerce-dev-aps1-vpc
# ============================================================================

locals {
  project = lower(replace(var.project, "/[^a-zA-Z0-9-]/", ""))

  env_map = {
    "dev"     = "dev"
    "staging" = "stg"
    "prod"    = "prd"
  }
  env = lookup(local.env_map, var.environment, substr(var.environment, 0, 3))

  region_map = {
    "ap-south-1"     = "aps1"
    "ap-southeast-1" = "apse1"
    "us-east-1"      = "use1"
    "us-west-2"      = "usw2"
    "eu-west-1"      = "euw1"
    "eu-central-1"   = "euc1"
  }
  region = lookup(local.region_map, var.region, "unk")

  # ecommerce-dev-aps1
  prefix = "${local.project}-${local.env}-${local.region}"
  # ecommerce-dev (for the 32 character names)
  short_prefix = "${local.project}-${local.env}"
}
