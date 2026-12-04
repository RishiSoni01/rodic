FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /src
ENV MAVEN_OPTS="-Djava.net.preferIPv4Stack=true"
ARG MAVEN_REPOSITORY=https://repo.maven.apache.org/maven2
COPY pom.xml .
RUN printf '<settings><mirrors><mirror><id>build-repository</id><mirrorOf>*</mirrorOf><url>%s</url></mirror></mirrors></settings>' "$MAVEN_REPOSITORY" > /tmp/settings.xml
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -s /tmp/settings.xml -B -DskipTests package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/target/*.jar app.jar
COPY --from=build /src/target/classes/com/rodic/site/Healthcheck.class /app/com/rodic/site/Healthcheck.class
RUN mkdir /evidence && chown 10001:10001 /evidence
USER 10001
ENTRYPOINT ["java","-jar","app.jar"]
