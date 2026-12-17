package config

import "testing"

func TestNewConfig(t *testing.T) {
	t.Setenv("DATABASE_URL", "")
	if _, err := NewConfig(); err == nil {
		t.Fatal("expected error when DATABASE_URL is empty")
	}

	t.Setenv("DATABASE_URL", "postgres://user:pass@localhost:5432/db")
	t.Setenv("PORT", "")
	cfg := NewConfigMust()
	if cfg.Port != "8080" {
		t.Errorf("expected default port 8080, got %s", cfg.Port)
	}
}
