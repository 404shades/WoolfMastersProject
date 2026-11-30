# ============================================================================
# ECS Cluster - Fargate only, no servers to manage
# ============================================================================

resource "aws_ecs_cluster" "main" {
  name = var.cluster_name

  # per-task CPU/memory metrics in CloudWatch, costs extra so off in dev
  setting {
    name  = "containerInsights"
    value = var.container_insights ? "enabled" : "disabled"
  }

  tags = {
    Name = var.cluster_name
  }
}

resource "aws_ecs_cluster_capacity_providers" "main" {
  cluster_name       = aws_ecs_cluster.main.name
  capacity_providers = ["FARGATE"]

  default_capacity_provider_strategy {
    capacity_provider = "FARGATE"
    weight            = 1
  }
}
