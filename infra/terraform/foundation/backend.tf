terraform {
  backend "gcs" {
    bucket = "flash-sale-tfstate-a3f9c1"
    prefix = "foundation"
  }
}
