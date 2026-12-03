DEV = docker compose -f compose.yaml -f compose.dev.yaml

.PHONY: up down logs dev dev-db test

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

test:
	cd backend && ./mvnw verify
