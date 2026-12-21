FROM eclipse-temurin:21-jdk AS construcao
WORKDIR /app
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY src src
# Os testes rodam no CI; aqui não há Docker para o Postgres deles.
RUN sh ./mvnw -q -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=construcao /app/target/backend-*.jar app.jar
USER 10001
ENTRYPOINT ["java", "-jar", "app.jar"]
