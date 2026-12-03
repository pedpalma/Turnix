DEV = docker compose -f compose.yaml -f compose.dev.yaml

.PHONY: up down logs dev dev-db test test-api test-web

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
