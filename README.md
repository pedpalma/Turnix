# Turnix

Sistema web para consultar e organizar a escala de trabalho de uma equipe.

## Tecnologias

- **API** (`backend/`): Java 21, Spring Boot, Flyway e Postgres 17
- **Web** (`frontend/`): Next.js, TypeScript, Tailwind e componentes no padrão do shadcn/ui

Tudo roda em Docker.

## Como rodar

É preciso ter Docker com Compose.

```sh
cp .env.example .env   # e troque a senha
make dev
curl http://localhost:8080/actuator/health
```

A resposta deve trazer `"status":"UP"`. A verificação inclui a conexão com o banco. O site fica em `http://localhost:3000`.

| Comando | Faz |
| --- | --- |
| `make dev` | Sobe tudo, com o site, a API e o banco acessíveis só em `127.0.0.1` |
| `make dev-db` | Sobe só o banco, para rodar a API pela IDE com `DB_PASSWORD` definida |
| `make up` | Sobe tudo sem abrir portas no host |
| `make down` | Para tudo e mantém os dados |
| `make logs` | Acompanha os logs |
| `make test` | Roda todos os testes |
| `make test-api` | Roda os testes da API; precisa do Java 21 e do Docker |
| `make test-web` | Roda os testes da web; precisa do Node 24 |

## Web

Para desenvolver com recarga automática, com o Node 24:

```sh
cd frontend
npm ci
npm run dev
```

- **Identidade:** o nome, o logo e as cores ficam em `src/brand`. Os ícones do site são `icon.svg` e `apple-icon.png`, em `src/app`.
- **Componentes:** com `npm run dev`, a página `/catalog` mostra todos, nos dois temas. Ela não existe na imagem do Docker.
- **Testes:** usam o Chromium e o WebKit, o motor do Safari. Na primeira vez, instale os dois com `npx playwright install --with-deps chromium webkit`.
- **Antes de enviar:** `npm run format`, `npm run lint` e `npm run typecheck`.

## Banco de dados

As tabelas são criadas por migrações do Flyway em `backend/src/main/resources/db/migration`, aplicadas quando a API sobe. Uma migração já publicada não é alterada: a mudança entra em uma nova.
