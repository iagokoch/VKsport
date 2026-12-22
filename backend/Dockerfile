FROM eclipse-temurin:21-jdk AS construcao
WORKDIR /app
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY src/main src/main
# Os testes rodam no CI; aqui não há Docker para o Postgres deles. O cache guarda as dependências.
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw -q -B -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=construcao /app/target/backend-*.jar app.jar
USER 10001
ENTRYPOINT ["java", "-jar", "app.jar"]
