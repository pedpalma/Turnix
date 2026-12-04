#!/bin/sh
# Baixa o Maven antes do primeiro uso. O mvnw desiste no primeiro erro do servidor.
for delay in 5 15 30 60; do
  ./mvnw --version && exit 0
  echo "O Maven não pôde ser baixado. Nova tentativa em ${delay}s." >&2
  sleep "$delay"
done
exec ./mvnw --version
