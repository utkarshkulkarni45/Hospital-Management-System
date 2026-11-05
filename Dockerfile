FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app
RUN useradd --system --home-dir /app --shell /usr/sbin/nologin hms
COPY --from=build /workspace/target/*.jar app.jar
USER hms
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
