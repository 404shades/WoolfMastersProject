variable "cluster_name" {
  description = "ECS cluster name, from the naming module"
  type        = string
}

variable "container_insights" {
  description = "Per-task CPU/memory metrics in CloudWatch (costs extra)"
  type        = bool
  default     = false
}
