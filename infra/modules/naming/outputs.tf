output "prefix" {
  description = "Prefix for most names, ex: ecommerce-dev-aps1"
  value       = local.prefix
}

output "short_prefix" {
  description = "Prefix for names limited to 32 characters, ex: ecommerce-dev"
  value       = local.short_prefix
}

output "alb_name" {
  description = "Application Load Balancer (max 32 chars)"
  value       = "${local.short_prefix}-alb"
}

output "target_group_name" {
  description = "ALB target group (max 32 chars)"
  value       = "${local.short_prefix}-tg"
}

output "ecs_cluster_name" {
  description = "ECS cluster"
  value       = "${local.prefix}-cluster"
}

output "ecs_service_name" {
  description = "ECS service, also the container name"
  value       = "${local.prefix}-backend"
}

output "rds_identifier" {
  description = "RDS instance identifier"
  value       = "${local.prefix}-db"
}

output "log_group_name" {
  description = "CloudWatch log group of the app"
  value       = "/ecs/${local.prefix}-backend"
}

output "iam_execution_role_name" {
  description = "ECS task execution role: pulls the image, reads secrets, writes logs"
  value       = "${local.prefix}-ecs-exec"
}

output "iam_task_role_name" {
  description = "ECS task role: what the running app itself may call in AWS"
  value       = "${local.prefix}-ecs-task"
}

output "ssm_path" {
  description = "Parameter Store path of the app's settings and secrets, ex: /ecommerce/dev/"
  value       = "/${local.project}/${var.environment}/"
}
