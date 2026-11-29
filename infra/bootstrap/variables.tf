# ============================================================================
# GENERAL VARIABLES
# ============================================================================

variable "project_name" {
  description = "Project name used for resource naming"
  type        = string
  default     = "ecommerce"

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,20}$", var.project_name))
    error_message = "Use 3-21 lowercase letters, digits or dashes, starting with a letter."
  }
}

variable "aws_region" {
  description = "AWS region for all resources"
  type        = string
  default     = "ap-south-1"
}

variable "aws_profile" {
  description = "Local AWS CLI profile with admin rights, used only to run this bootstrap by hand"
  type        = string
  default     = "ecommerce-project"
}

variable "custom_tags" {
  description = "Custom tags to apply to all resources"
  type        = map(string)
  default     = {}
}

# ============================================================================
# GITHUB VARIABLES
# ============================================================================

variable "github_repository" {
  description = "GitHub repository (owner/name) whose workflows may assume the roles"
  type        = string
  default     = "404shades/WoolfMastersProject"

  validation {
    condition     = can(regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$", var.github_repository))
    error_message = "Use the form owner/repository."
  }
}

variable "github_deploy_branch" {
  description = "Branch whose workflows may deploy"
  type        = string
  default     = "main"
}

variable "github_deploy_environment" {
  description = "GitHub environment whose jobs may deploy (jobs with an environment get this as their identity)"
  type        = string
  default     = "production"
}

variable "ecr_images_to_keep" {
  description = "How many images the ECR repository keeps (older ones are deleted), each one is a version to roll back to"
  type        = number
  default     = 20

  validation {
    condition     = var.ecr_images_to_keep >= 5
    error_message = "Keep at least 5 images, so there is always something to roll back to."
  }
}

variable "noncurrent_state_retention_days" {
  description = "How long old versions of the state file are kept, to recover from a broken apply"
  type        = number
  default     = 90
}
