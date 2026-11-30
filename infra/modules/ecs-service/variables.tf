variable "service_name" {
  description = "ECS service name, also the task family and container name"
  type        = string
}

variable "cluster_id" {
  description = "ECS cluster the service runs in"
  type        = string
}

variable "image" {
  description = "Full image reference, repository:tag"
  type        = string
}

variable "container_port" {
  description = "Port the app listens on in the container"
  type        = number
}

variable "cpu" {
  description = "Task CPU units (1024 = 1 vCPU)"
  type        = number
  default     = 512
}

variable "memory" {
  description = "Task memory in MB"
  type        = number
  default     = 1024
}

variable "cpu_architecture" {
  description = "ARM64 (Graviton, cheaper) or X86_64. Must match the image's architecture"
  type        = string
  default     = "ARM64"

  validation {
    condition     = contains(["ARM64", "X86_64"], var.cpu_architecture)
    error_message = "cpu_architecture must be ARM64 or X86_64."
  }
}

variable "desired_count" {
  description = "Number of running tasks"
  type        = number
  default     = 1
}

variable "subnet_ids" {
  description = "Subnets the tasks run in"
  type        = list(string)
}

variable "security_group_id" {
  description = "Security group of the tasks"
  type        = string
}

variable "target_group_arn" {
  description = "Load balancer target group the tasks register in"
  type        = string
}

variable "health_check_grace_period" {
  description = "Seconds after start before failing health checks count (Spring start + migrations)"
  type        = number
  default     = 120
}

variable "environment_variables" {
  description = "Plain settings, visible in the task definition"
  type        = map(string)
  default     = {}
}

variable "secrets" {
  description = "Secret settings: env var name -> SSM parameter or Secrets Manager ARN (\"<arn>:<json key>::\" for one key)"
  type        = map(string)
  default     = {}
}

variable "ssm_parameter_path_arn" {
  description = "ARN prefix of the app's SSM parameters, ex: arn:aws:ssm:<region>:<account>:parameter/ecommerce/dev/"
  type        = string
}

variable "secrets_manager_arns" {
  description = "Secrets Manager secrets the tasks may read (the database password)"
  type        = list(string)
}

variable "log_group_name" {
  description = "CloudWatch log group of the app"
  type        = string
}

variable "log_retention_days" {
  description = "Days the app's logs are kept"
  type        = number
  default     = 14
}

variable "execution_role_name" {
  description = "Name of the task execution role (must start with the project name)"
  type        = string
}

variable "task_role_name" {
  description = "Name of the task role (must start with the project name)"
  type        = string
}
