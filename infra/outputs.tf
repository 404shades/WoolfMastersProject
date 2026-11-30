output "name_prefix" {
  description = "Prefix of every resource name in this environment"
  value       = module.naming.prefix
}

output "vpc_id" {
  description = "VPC ID"
  value       = module.vpc.vpc_id
}

output "public_subnet_ids" {
  description = "Public subnets (load balancer, ECS tasks)"
  value       = module.vpc.public_subnet_ids
}

output "private_subnet_ids" {
  description = "Private subnets (database)"
  value       = module.vpc.private_subnet_ids
}

output "security_group_ids" {
  description = "Security groups of the load balancer, the ECS tasks and the database"
  value = {
    alb      = module.security_groups.alb_security_group_id
    ecs_task = module.security_groups.ecs_task_security_group_id
    rds      = module.security_groups.rds_security_group_id
  }
}

output "database" {
  description = "How the app reaches the database. The password stays in Secrets Manager"
  value = {
    address         = module.rds.address
    port            = module.rds.port
    name            = module.rds.db_name
    username        = module.rds.master_username
    password_secret = module.rds.master_user_secret_arn
  }
}

output "app_url" {
  description = "Public address of the API"
  value       = local.app_url
}

output "alb_dns_name" {
  description = "Load balancer address: the domain's CNAME record points here"
  value       = module.alb.alb_dns_name
}

output "ecs" {
  description = "Where the app runs"
  value = {
    cluster   = module.ecs_cluster.cluster_name
    service   = module.ecs_service.service_name
    log_group = module.ecs_service.log_group_name
    image     = "${data.aws_ecr_repository.app.repository_url}:${var.image_tag}"
  }
}
