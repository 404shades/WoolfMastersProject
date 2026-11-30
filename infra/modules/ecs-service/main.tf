# ============================================================================
# ECS Service - the Spring Boot app on Fargate behind the load balancer
# ============================================================================
# Settings come in two kinds:
#   environment_variables  plain values, visible in the task definition
#   secrets                references only (SSM parameter / Secrets Manager ARNs),
#                          ECS reads the values when a task starts, they never show up
#                          in the task definition, terraform state or logs
# A deploy only changes the image tag; ECS starts the new task, waits until the load
# balancer reports it healthy, then stops the old one. A task that never gets healthy
# rolls the service back to the previous version (deployment circuit breaker).
# ============================================================================

data "aws_region" "current" {}

# ----------------------------------------------------------------------------
# Logs
# ----------------------------------------------------------------------------
resource "aws_cloudwatch_log_group" "app" {
  name              = var.log_group_name
  retention_in_days = var.log_retention_days

  tags = {
    Name = var.log_group_name
  }
}

# ----------------------------------------------------------------------------
# IAM: execution role (ECS itself) and task role (the running app)
# ----------------------------------------------------------------------------
data "aws_iam_policy_document" "ecs_tasks_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

# used by ECS to start the task: pull the image, write logs, read the secrets
resource "aws_iam_role" "execution" {
  name               = var.execution_role_name
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json

  tags = {
    Name = var.execution_role_name
  }
}

resource "aws_iam_role_policy_attachment" "execution_managed" {
  role       = aws_iam_role.execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

data "aws_iam_policy_document" "execution_secrets" {
  statement {
    sid       = "AppParameters"
    actions   = ["ssm:GetParameters"]
    resources = ["${var.ssm_parameter_path_arn}*"]
  }

  # the database password RDS keeps in Secrets Manager
  statement {
    sid       = "DatabaseSecret"
    actions   = ["secretsmanager:GetSecretValue"]
    resources = var.secrets_manager_arns
  }
}

resource "aws_iam_role_policy" "execution_secrets" {
  name   = "read-app-secrets"
  role   = aws_iam_role.execution.id
  policy = data.aws_iam_policy_document.execution_secrets.json
}

# what the app itself may call in AWS: nothing yet. it talks to Postgres, Auth0,
# the payment providers and SMTP, none of them through AWS
resource "aws_iam_role" "task" {
  name               = var.task_role_name
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json

  tags = {
    Name = var.task_role_name
  }
}

# ----------------------------------------------------------------------------
# Task definition
# ----------------------------------------------------------------------------
locals {
  container_definition = {
    name      = var.service_name
    image     = var.image
    essential = true

    portMappings = [{
      containerPort = var.container_port
      protocol      = "tcp"
    }]

    environment = [
      for name, value in var.environment_variables : { name = name, value = value }
    ]

    secrets = [
      for name, value_from in var.secrets : { name = name, valueFrom = value_from }
    ]

    logConfiguration = {
      logDriver = "awslogs"
      options = {
        "awslogs-group"         = aws_cloudwatch_log_group.app.name
        "awslogs-region"        = data.aws_region.current.name
        "awslogs-stream-prefix" = "app"
      }
    }

    # liveness only (is the JVM alive), not readiness: a database hiccup must not get
    # the container killed. the load balancer checks readiness separately
    healthCheck = {
      command     = ["CMD-SHELL", "wget -qO- http://localhost:${var.container_port}/actuator/health/liveness >/dev/null || exit 1"]
      interval    = 15
      timeout     = 5
      retries     = 4
      startPeriod = var.health_check_grace_period
    }

    # time for Spring to finish running requests and stop the scheduled jobs cleanly
    stopTimeout = 30
  }
}

resource "aws_ecs_task_definition" "app" {
  family                   = var.service_name
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = var.cpu
  memory                   = var.memory
  execution_role_arn       = aws_iam_role.execution.arn
  task_role_arn            = aws_iam_role.task.arn

  runtime_platform {
    operating_system_family = "LINUX"
    cpu_architecture        = var.cpu_architecture
  }

  container_definitions = jsonencode([local.container_definition])

  tags = {
    Name = var.service_name
  }
}

# ----------------------------------------------------------------------------
# Service
# ----------------------------------------------------------------------------
resource "aws_ecs_service" "app" {
  name            = var.service_name
  cluster         = var.cluster_id
  task_definition = aws_ecs_task_definition.app.arn
  desired_count   = var.desired_count
  launch_type     = "FARGATE"

  network_configuration {
    subnets          = var.subnet_ids
    security_groups  = [var.security_group_id]
    assign_public_ip = true # public subnets without a NAT gateway: needed to pull the image and call out
  }

  load_balancer {
    target_group_arn = var.target_group_arn
    container_name   = var.service_name
    container_port   = var.container_port
  }

  # Spring needs time to start and run migrations before health checks count
  health_check_grace_period_seconds = var.health_check_grace_period

  # the old task keeps serving until the new one is healthy: no downtime on deploy
  deployment_minimum_healthy_percent = 100
  deployment_maximum_percent         = 200

  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }

  wait_for_steady_state = true

  propagate_tags = "SERVICE"

  tags = {
    Name = var.service_name
  }
}
