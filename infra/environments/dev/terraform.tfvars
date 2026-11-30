environment = "dev"
aws_region  = "ap-south-1"

vpc_cidr             = "10.20.0.0/16"
availability_zones   = ["ap-south-1a", "ap-south-1b"]
public_subnet_cidrs  = ["10.20.0.0/24", "10.20.1.0/24"]
private_subnet_cidrs = ["10.20.10.0/24", "10.20.11.0/24"]

database_instance_class         = "db.t4g.micro"
database_storage_gb             = 20
database_multi_az               = false
database_backup_retention_days  = 7
database_password_rotation_days = 60

domain_name     = "ecommerce-api.rohantech.tech"
certificate_arn = "arn:aws:acm:ap-south-1:701843239687:certificate/b47d7cb9-cbda-46d7-ba1a-fef9d54e4ede"

task_cpu      = 512
task_memory   = 1024
desired_count = 1

auth0_domain     = "dev-gy3xcn1rq6x1c2o2.us.auth0.com"
payment_provider = "RANDOM"

demo_data_enabled = true

custom_tags = {
  Owner = "404shades"
}
