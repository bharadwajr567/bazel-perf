from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    service_name: str = "analytics-service"
    port: int = 8082
    workers: int = 4
    log_level: str = "INFO"
    database_url: str = "postgresql://analytics:analytics@localhost:5432/analytics"
    otel_endpoint: str = "http://localhost:4317"
    environment: str = "local"

    class Config:
        env_prefix = "ANALYTICS_"
        case_sensitive = False
