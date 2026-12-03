DEV = docker compose -f compose.yaml -f compose.dev.yaml

.PHONY: up down logs dev dev-db test test-api test-web admin-create admin-password

up:
	docker compose up -d --build

down:
	docker compose down

logs:
	docker compose logs -f

dev:
	$(DEV) up -d --build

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
