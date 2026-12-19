# Build stage
FROM ubuntu:24.04 AS build
WORKDIR /app

# Update and install Maven and Java
RUN apt-get update && apt-get install -y \
    maven \
    openjdk-21-jdk \
    curl && \
    apt-get clean && \
    rm -rf /var/lib/apt/lists/*

COPY pom.xml .
COPY src ./src

RUN mvn clean package -DskipTests

# Runtime stage
FROM ubuntu:24.04
WORKDIR /app

# Install Java JRE only (+ curl for the healthcheck)
RUN apt-get update && apt-get install -y \
    openjdk-21-jre-headless \
    curl && \
    apt-get clean && \
    rm -rf /var/lib/apt/lists/* && \
    useradd --system --uid 10001 --no-create-home app

COPY --from=build /app/target/*.jar app.jar

USER app

EXPOSE 9090

ENV JAVA_OPTS="-Xmx512m -Xms256m"

HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS http://localhost:9090/actuator/health || exit 1

# exec: java pasa a ser el proceso principal y recibe SIGTERM al parar el contenedor.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
