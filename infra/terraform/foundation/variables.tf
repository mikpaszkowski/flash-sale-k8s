variable "project_id" {
  description = "The project ID of the GCP project where resources will be created."
  type        = string
}

variable "region" {
  description = "europe-west1"
  type        = string
  default     = "europe-west1"
}
