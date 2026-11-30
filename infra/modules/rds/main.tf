# ============================================================================
# RDS Postgres - private subnets only, reachable from the ECS tasks only
# ============================================================================
# The master password is never written anywhere: RDS generates it and keeps it in
# Secrets Manager (manage_master_user_password). ECS reads it from there at start
# ============================================================================

resource "aws_db_subnet_group" "main" {
  name        = "${var.identifier}-subnets"
  description = "Private subnets of ${var.identifier}"
  subnet_ids  = var.private_subnet_ids

  tags = {
    Name = "${var.identifier}-subnets"
  }
}

resource "aws_db_parameter_group" "main" {
  name        = "${var.identifier}-pg${var.engine_major_version}"
  family      = "postgres${var.engine_major_version}"
  description = "Postgres ${var.engine_major_version} settings of ${var.identifier}"

  parameter {
    name         = "rds.force_ssl"
    value        = "1"
    apply_method = "pending-reboot"
  }

  # queries slower than this show up in the database log, 0 logs nothing extra
  parameter {
    name  = "log_min_duration_statement"
    value = tostring(var.slow_query_log_ms)
  }

  tags = {
    Name = "${var.identifier}-pg${var.engine_major_version}"
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_db_instance" "main" {
  identifier = var.identifier

  engine         = "postgres"
  engine_version = var.engine_major_version
  instance_class = var.instance_class

  db_name  = var.db_name
  username = var.master_username
  port     = var.port

  # RDS creates the password and stores it in Secrets Manager 
  manage_master_user_password = true

  allocated_storage     = var.allocated_storage_gb
  max_allocated_storage = var.max_allocated_storage_gb
  storage_type          = "gp3"
  storage_encrypted     = true

  db_subnet_group_name   = aws_db_subnet_group.main.name
  vpc_security_group_ids = [var.security_group_id]
  publicly_accessible    = false
  multi_az               = var.multi_az

  parameter_group_name = aws_db_parameter_group.main.name

  backup_retention_period = var.backup_retention_days
  backup_window           = "20:00-20:30"
  maintenance_window      = "sun:21:00-sun:22:00"
  copy_tags_to_snapshot   = true

  auto_minor_version_upgrade = true
  apply_immediately          = var.apply_immediately

  deletion_protection       = var.deletion_protection
  skip_final_snapshot       = !var.deletion_protection
  final_snapshot_identifier = var.deletion_protection ? "${var.identifier}-final" : null

  tags = {
    Name = var.identifier
  }
}

# RDS changes the generated password on this schedule (its default is every 7 days).
# The app reads the password only when a task starts, so after a rotation the service needs a
# restart: any deploy does it, or a manual run of the deploy workflow (it reads the current one)
resource "aws_secretsmanager_secret_rotation" "master_password" {
  secret_id          = aws_db_instance.main.master_user_secret[0].secret_arn
  rotate_immediately = false

  rotation_rules {
    automatically_after_days = var.password_rotation_days
  }
}
