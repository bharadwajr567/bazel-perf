package config

import (
	"os"
	"strconv"
)

type Config struct {
	ServiceName  string
	Port         int
	DatabaseURL  string
	OtelEndpoint string
	Debug        bool
}

func Load() *Config {
	port, _ := strconv.Atoi(getEnv("PORT", "8081"))
	debug, _ := strconv.ParseBool(getEnv("DEBUG", "false"))
	return &Config{
		ServiceName:  getEnv("SERVICE_NAME", "inventory-service"),
		Port:         port,
		DatabaseURL:  getEnv("DATABASE_URL", "postgresql://localhost:5432/orders"),
		OtelEndpoint: getEnv("OTEL_ENDPOINT", "http://localhost:4317"),
		Debug:        debug,
	}
}

func getEnv(key, defaultVal string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return defaultVal
}
