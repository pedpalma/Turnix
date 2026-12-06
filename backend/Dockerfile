# Vazio por padrão. Quem já tem o Maven e as bibliotecas os passa com --build-context m2=<pasta .m2>.
FROM scratch AS m2

FROM eclipse-temurin:21.0.12.1_1-jdk-noble AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# Os testes precisam do Docker e rodam no CI, não durante a construção da imagem.
RUN --mount=type=cache,target=/root/.m2 --mount=type=bind,from=m2,target=/m2 \
	cp -r /m2/. /root/.m2/ && ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:21.0.12.1_1-jre-noble
WORKDIR /app
RUN useradd --system --no-create-home app \
	&& mkdir /app/backups && chown app /app/backups
COPY --from=build /app/target/schedule-api.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
