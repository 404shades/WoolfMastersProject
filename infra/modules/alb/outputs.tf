output "alb_dns_name" {
  description = "DNS name of the load balancer (the domain's CNAME points here)"
  value       = aws_lb.main.dns_name
}

output "alb_arn" {
  description = "ARN of the load balancer"
  value       = aws_lb.main.arn
}

output "target_group_arn" {
  description = "Target group the ECS service registers its tasks in"
  value       = aws_lb_target_group.app.arn
}

output "https_listener_arn" {
  description = "HTTPS listener, null without a certificate"
  value       = try(aws_lb_listener.https[0].arn, null)
}
