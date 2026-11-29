# ============================================================================
# ECR REPOSITORY - the app's Docker images
# ============================================================================
# Created here and not in the main stack: the pipeline pushes the image before
# terraform apply runs, so the repository has to exist before the first deploy.
# Like the state bucket it lives as long as the project, deploys only use it.

resource "aws_ecr_repository" "app" {
  name = local.ecr_repository_name

  # a tag (the git sha) can never point to another image later: what was deployed
  # stays exactly what CI tested, and a rollback gets the same image back
  image_tag_mutability = "IMMUTABLE"

  # AWS checks every pushed image for known vulnerabilities
  image_scanning_configuration {
    scan_on_push = true
  }

  encryption_configuration {
    encryption_type = "AES256"
  }

  # terraform refuses to delete the repository while it still has images
  force_delete = false

  tags = {
    Name = local.ecr_repository_name
  }
}

# keeps the newest images for rollbacks, older ones are removed so storage doesn't pile up
resource "aws_ecr_lifecycle_policy" "app" {
  repository = aws_ecr_repository.app.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Remove images that lost their tag (failed or replaced pushes) after a day"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 1
        }
        action = { type = "expire" }
      },
      {
        rulePriority = 2
        description  = "Keep the last ${var.ecr_images_to_keep} images"
        selection = {
          tagStatus   = "any"
          countType   = "imageCountMoreThan"
          countNumber = var.ecr_images_to_keep
        }
        action = { type = "expire" }
      }
    ]
  })
}
