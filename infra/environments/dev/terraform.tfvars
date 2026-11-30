environment = "dev"
aws_region  = "ap-south-1"

vpc_cidr             = "10.20.0.0/16"
availability_zones   = ["ap-south-1a", "ap-south-1b"]
public_subnet_cidrs  = ["10.20.0.0/24", "10.20.1.0/24"]
private_subnet_cidrs = ["10.20.10.0/24", "10.20.11.0/24"]

database_instance_class        = "db.t4g.micro"
database_storage_gb            = 20
database_multi_az              = false
database_backup_retention_days = 7

custom_tags = {
  Owner = "404shades"
}
