# The API for the test stack only. Production runs the Lambda package from `mvn package`.
FROM maven:3.9-amazoncorretto-17 AS build
WORKDIR /src
COPY pom.xml .
COPY src/main src/main
# The Lambda zip is not needed here.
RUN --mount=type=cache,id=geezee-m2,target=/root/.m2 mvn -B -q -DskipTests -Dassembly.skipAssembly=true package

FROM amazoncorretto:17-alpine
WORKDIR /app
COPY --from=build /src/target/geezee-api-0.1.0.jar app.jar
USER 1000
# A small heap and one compiler tier: several of these run side by side on a laptop.
ENTRYPOINT ["java", "-Xmx256m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-jar", "app.jar"]
