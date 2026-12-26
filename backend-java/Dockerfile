FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY backend-java/pom.xml ./pom.xml
RUN mvn -q -B dependency:go-offline
COPY backend-java/src ./src
COPY frontend ./src/main/resources/static
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/krikbuzz-live-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
