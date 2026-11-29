# These go into GitHub: Settings -> Secrets and variables -> Actions -> Variables.
# None of them is a secret, an ARN only names a role, it can't be used without GitHub's token.

output "aws_region" {
  description = "GitHub variable AWS_REGION"
  value       = var.aws_region
}

output "tf_state_bucket" {
  description = "GitHub variable TF_STATE_BUCKET"
  value       = aws_s3_bucket.state.bucket
}

output "ecr_repository" {
  description = "GitHub variable ECR_REPOSITORY (where the pipeline pushes images)"
  value       = aws_ecr_repository.app.repository_url
}

output "aws_deploy_role_arn" {
  description = "GitHub variable AWS_DEPLOY_ROLE_ARN (deploy workflow)"
  value       = aws_iam_role.deploy.arn
}

output "aws_plan_role_arn" {
  description = "GitHub variable AWS_PLAN_ROLE_ARN (pull request plans)"
  value       = aws_iam_role.plan.arn
}
