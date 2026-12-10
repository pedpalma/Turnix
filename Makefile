DEV = docker compose -f compose.yaml -f compose.dev.yaml

# Versão mostrada no site: a tag do Git, seguida dos commits depois dela, se houver.
export APP_VERSION ?= $(shell git describe --tags --always --dirty 2>/dev/null)

.PHONY: up down logs dev dev-api dev-db test test-api test-web admin-create admin-password

up:
	docker compose up -d --build

down:
	docker compose down

logs:
	docker compose logs -f

dev:
	$(DEV) up -d --build

dev-api:
	$(DEV) stop escala-frontend
	$(DEV) up -d --build escala-api

dev-db:
	$(DEV) up -d escala-postgres

test: test-api test-web

test-api:
	cd backend && ./mvnw verify

test-web:
	cd frontend && npm ci && npm test

admin-create admin-password:
	@test -n "$(username)" || { echo "Uso: make $@ username=<usuário>"; exit 2; }
	@docker compose build -q escala-api
	@docker compose run --rm --no-deps escala-api $@ "$(username)"
