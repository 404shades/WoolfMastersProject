variable "project" {
  description = "Project name, ex: ecommerce"
  type        = string
}

variable "environment" {
  description = "Environment name (dev, staging, prod)"
  type        = string
}

variable "region" {
  description = "AWS region, ex: ap-south-1"
  type        = string
}
