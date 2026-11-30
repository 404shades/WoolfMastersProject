output "address" {
  description = "Host name of the database (POSTGRES_URL for the app)"
  value       = aws_db_instance.main.address
}

output "port" {
  description = "Database port"
  value       = aws_db_instance.main.port
}

output "db_name" {
  description = "Database name (POSTGRES_DB for the app)"
  value       = aws_db_instance.main.db_name
}

output "master_username" {
  description = "User the app connects with (POSTGRES_USER)"
  value       = aws_db_instance.main.username
}

output "master_user_secret_arn" {
  description = "Secrets Manager secret holding the generated password (json key \"password\")"
  value       = aws_db_instance.main.master_user_secret[0].secret_arn
}

output "instance_arn" {
  description = "ARN of the database instance"
  value       = aws_db_instance.main.arn
}
