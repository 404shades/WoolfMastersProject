variable "alb_name" {
  description = "Load balancer name (max 32 chars), from the naming module"
  type        = string
}

variable "target_group_name" {
  description = "Target group name (max 32 chars), from the naming module"
  type        = string
}

variable "vpc_id" {
  description = "VPC ID"
  type        = string
}

variable "public_subnet_ids" {
  description = "Public subnets of the load balancer (at least two availability zones)"
  type        = list(string)
}

variable "alb_security_group_id" {
  description = "Security group of the load balancer"
  type        = string
}

variable "container_port" {
  description = "Port the app listens on in the container"
  type        = number
}

variable "certificate_arn" {
  description = "ACM certificate for https, empty serves plain http only"
  type        = string
  default     = ""
}

variable "health_check_path" {
  description = "Path the load balancer checks on each task"
  type        = string
  default     = "/actuator/health/readiness"
}

variable "health_check_interval" {
  description = "Seconds between health checks"
  type        = number
  default     = 15
}

variable "health_check_timeout" {
  description = "Seconds before a health check counts as failed"
  type        = number
  default     = 5
}

variable "healthy_threshold" {
  description = "Passed checks in a row before a task gets traffic"
  type        = number
  default     = 2
}

variable "unhealthy_threshold" {
  description = "Failed checks in a row before a task stops getting traffic"
  type        = number
  default     = 3
}

variable "idle_timeout" {
  description = "Seconds an idle connection stays open"
  type        = number
  default     = 60
}

variable "enable_deletion_protection" {
  description = "Block deleting the load balancer (prod)"
  type        = bool
  default     = false
}
