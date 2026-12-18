# Stage 1: build the jar with the full JDK. Nothing of this stage is shipped.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# The cache keeps downloaded libraries between builds, outside the image.
# -Dmaven.test.skip: the tests need Docker, so they run on the laptop, not here.
# A download that hangs is dropped after 20 s and tried again (Maven's own
# limit is 30 minutes, which once made this step take 9).
RUN --mount=type=cache,target=/root/.m2 \
    for try in 1 2 3; do \
      sh ./mvnw -B package -Dmaven.test.skip=true --no-transfer-progress \
        -Daether.connector.connectTimeout=10000 -Daether.connector.requestTimeout=20000 && break; \
    done && cp target/*.jar /app.jar

# Stage 2: only a Java runtime and the jar.
FROM eclipse-temurin:25-jre
# Not root: if the app is ever broken into, it can't change the container.
# /keys belongs to the app; the signing key volume is mounted there.
RUN useradd --system --uid 10001 fdl && mkdir /keys && chown fdl /keys && chmod 700 /keys
COPY --from=build /app.jar /app.jar
USER fdl
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=65", "-jar", "/app.jar"]
