# The backend only. The web page is served by GitHub Pages.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:25-jre
COPY --from=build /app/target/*.jar /app.jar
USER 1000
CMD ["java", "-jar", "/app.jar"]
