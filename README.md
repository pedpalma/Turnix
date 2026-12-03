# Escala NOC

Sistema web para consultar e mudar a escala do NOC.

## Tecnologias

Java 21, Spring Boot, Flyway e Postgres 17, em Docker.

## Como rodar

É preciso ter Docker com Compose.

```sh
cp .env.example .env   # e troque a senha
make dev
curl http://localhost:8080/actuator/health
```

A resposta deve trazer `"status":"UP"`. A verificação inclui a conexão com o banco.

| Comando | Faz |
| --- | --- |
| `make dev` | Sobe tudo, com a API e o banco acessíveis só em `127.0.0.1` |
| `make dev-db` | Sobe só o banco, para rodar a API pela IDE com `DB_PASSWORD` definida |
| `make up` | Sobe tudo sem abrir portas no host |
| `make down` | Para tudo e mantém os dados |
| `make logs` | Acompanha os logs |
| `make test` | Roda os testes; precisa do Java 21 e do Docker |

## Banco de dados

As tabelas são criadas por migrações do Flyway em `backend/src/main/resources/db/migration`, aplicadas quando a API sobe. Uma migração já publicada não é alterada: a mudança entra em uma nova.
