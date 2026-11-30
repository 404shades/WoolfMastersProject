# ============================================================================
# Security Groups - each layer only accepts traffic from the layer in front of it
#   internet --80/443--> ALB --container_port--> ECS tasks --database_port--> RDS
# Rules are separate resources (aws_vpc_security_group_*_rule), like tring-infra:
# a rule can change without the whole group being replaced.
# ============================================================================

# ALB Security Group
resource "aws_security_group" "alb" {
  name_prefix = "${var.name_prefix}-alb-sg-"
  description = "Load balancer: http/https from the internet"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name_prefix}-alb-sg"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_http" {
  security_group_id = aws_security_group.alb.id
  description       = "HTTP from the internet (redirected to HTTPS once a certificate is set)"
  from_port         = 80
  to_port           = 80
  ip_protocol       = "tcp"
  cidr_ipv4         = "0.0.0.0/0"

  tags = {
    Name = "${var.name_prefix}-alb-http"
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb_https" {
  security_group_id = aws_security_group.alb.id
  description       = "HTTPS from the internet"
  from_port         = 443
  to_port           = 443
  ip_protocol       = "tcp"
  cidr_ipv4         = "0.0.0.0/0"

  tags = {
    Name = "${var.name_prefix}-alb-https"
  }
}

# the load balancer only talks to the app, nothing else
resource "aws_vpc_security_group_egress_rule" "alb_to_ecs" {
  security_group_id            = aws_security_group.alb.id
  description                  = "Forward requests and health checks to the ECS tasks"
  from_port                    = var.container_port
  to_port                      = var.container_port
  ip_protocol                  = "tcp"
  referenced_security_group_id = aws_security_group.ecs_task.id

  tags = {
    Name = "${var.name_prefix}-alb-to-ecs"
  }
}

# ECS Task Security Group
resource "aws_security_group" "ecs_task" {
  name_prefix = "${var.name_prefix}-ecs-task-sg-"
  description = "ECS tasks: only the load balancer may connect"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name_prefix}-ecs-task-sg"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_vpc_security_group_ingress_rule" "ecs_from_alb" {
  security_group_id            = aws_security_group.ecs_task.id
  description                  = "App port, from the load balancer only"
  from_port                    = var.container_port
  to_port                      = var.container_port
  ip_protocol                  = "tcp"
  referenced_security_group_id = aws_security_group.alb.id

  tags = {
    Name = "${var.name_prefix}-ecs-from-alb"
  }
}

# the app calls ECR, Auth0, Razorpay/Cashfree, SMTP and the database
resource "aws_vpc_security_group_egress_rule" "ecs_all" {
  security_group_id = aws_security_group.ecs_task.id
  description       = "Outbound: image pull, Auth0, payment providers, SMTP, database"
  ip_protocol       = "-1"
  cidr_ipv4         = "0.0.0.0/0"

  tags = {
    Name = "${var.name_prefix}-ecs-egress"
  }
}

# RDS Security Group
resource "aws_security_group" "rds" {
  name_prefix = "${var.name_prefix}-rds-sg-"
  description = "Database: only the ECS tasks may connect"
  vpc_id      = var.vpc_id

  tags = {
    Name = "${var.name_prefix}-rds-sg"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_vpc_security_group_ingress_rule" "rds_from_ecs" {
  security_group_id            = aws_security_group.rds.id
  description                  = "Postgres, from the ECS tasks only"
  from_port                    = var.database_port
  to_port                      = var.database_port
  ip_protocol                  = "tcp"
  referenced_security_group_id = aws_security_group.ecs_task.id

  tags = {
    Name = "${var.name_prefix}-rds-from-ecs"
  }
}