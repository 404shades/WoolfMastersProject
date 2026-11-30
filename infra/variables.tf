# ============================================================================
# GENERAL VARIABLES
# ============================================================================

variable "project_name" {
  description = "Project name used for resource naming"
  type        = string
  default     = "ecommerce"
}

variable "environment" {
  description = "Environment name (dev, staging, prod)"
  type        = string

  validation {
    condition     = contains(["dev", "staging", "prod"], var.environment)
    error_message = "Environment must be one of: dev, staging, prod"
  }
}

variable "aws_region" {
  description = "AWS region for all resources"
  type        = string
  default     = "ap-south-1"
}

variable "custom_tags" {
  description = "Custom tags to apply to all resources"
  type        = map(string)
  default     = {}
}

# ============================================================================
# VPC & NETWORKING VARIABLES
# ============================================================================

variable "vpc_cidr" {
  description = "CIDR block for the VPC"
  type        = string
  default     = "10.20.0.0/16"

  validation {
    condition     = can(cidrhost(var.vpc_cidr, 0))
    error_message = "vpc_cidr must be a valid CIDR block, ex: 10.20.0.0/16"
  }
}

variable "availability_zones" {
  description = "Availability zones, one public and one private subnet in each (the load balancer and RDS need at least two)"
  type        = list(string)
  default     = ["ap-south-1a", "ap-south-1b"]

  validation {
    condition     = length(var.availability_zones) >= 2
    error_message = "Use at least two availability zones."
  }
}

variable "public_subnet_cidrs" {
  description = "Public subnets: load balancer and ECS tasks (tasks get a public IP, so no NAT gateway is needed)"
  type        = list(string)
  default     = ["10.20.0.0/24", "10.20.1.0/24"]
}

variable "private_subnet_cidrs" {
  description = "Private subnets: the database only, no route to the internet"
  type        = list(string)
  default     = ["10.20.10.0/24", "10.20.11.0/24"]
}

# ============================================================================
# APPLICATION VARIABLES
# ============================================================================

variable "container_port" {
  description = "Port the Spring Boot app listens on inside the container"
  type        = number
  default     = 8080
}

variable "database_port" {
  description = "Postgres port"
  type        = number
  default     = 5432
}
