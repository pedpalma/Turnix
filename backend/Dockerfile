FROM eclipse-temurin:21.0.12.1_1-jdk-noble AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN .mvn/download-maven.sh
RUN ./mvnw -B -q dependency:go-offline
COPY src src
# Os testes precisam do Docker e rodam no CI, não durante a construção da imagem.
RUN ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:21.0.12.1_1-jre-noble
WORKDIR /app
RUN useradd --system --no-create-home app
COPY --from=build /app/target/schedule-api.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
