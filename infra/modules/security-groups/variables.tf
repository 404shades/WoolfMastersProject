variable "name_prefix" {
  description = "Prefix for resource names, from the naming module"
  type        = string
}

variable "vpc_id" {
  description = "VPC the security groups belong to"
  type        = string
}

variable "container_port" {
  description = "Port the app listens on in the container"
  type        = number
}

variable "database_port" {
  description = "Port of the database"
  type        = number
}
