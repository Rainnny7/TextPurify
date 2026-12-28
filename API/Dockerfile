# Stage 1: Build
FROM maven:3.9-eclipse-temurin-25 AS build

WORKDIR /usr/local/app

# Copy only the files needed for the build
COPY pom.xml ./
COPY src ./src

# Build the app
RUN mvn clean package -q -DskipTests -T4C

# Stage 2: Runtime
FROM eclipse-temurin:25-jre

WORKDIR /usr/local/app

# Copy the jar from the build stage
COPY --from=build /usr/local/app/target/TextPurify-API.jar ./TextPurify-API.jar

# Expose port, as set by server.port in application.yml
EXPOSE 7500

# Start the app
CMD ["java", "-jar", "TextPurify-API.jar"]
