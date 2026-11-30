output "service_name" {
  description = "ECS service name"
  value       = aws_ecs_service.app.name
}

output "task_definition_arn" {
  description = "Task definition the service runs (changes with every image)"
  value       = aws_ecs_task_definition.app.arn
}

output "log_group_name" {
  description = "CloudWatch log group of the app"
  value       = aws_cloudwatch_log_group.app.name
}

output "execution_role_arn" {
  description = "Task execution role"
  value       = aws_iam_role.execution.arn
}

output "task_role_arn" {
  description = "Task role"
  value       = aws_iam_role.task.arn
}
