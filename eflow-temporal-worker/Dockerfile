FROM maven:3.9-amazoncorretto-8 AS build
WORKDIR /src
COPY pom.xml ./pom.xml
COPY eflow-worker-app/pom.xml ./eflow-worker-app/pom.xml
COPY eflow-worker-war/pom.xml ./eflow-worker-war/pom.xml
RUN mvn -q -B dependency:go-offline
COPY eflow-worker-app/src ./eflow-worker-app/src
COPY eflow-worker-war/src ./eflow-worker-war/src
RUN mvn -q -B package -DskipTests

FROM amazoncorretto:8
ARG WILDFLY_VERSION=26.1.3.Final
RUN yum install -y tar gzip shadow-utils && yum clean all \
    && curl -fsSL "https://github.com/wildfly/wildfly/releases/download/${WILDFLY_VERSION}/wildfly-${WILDFLY_VERSION}.tar.gz" \
       | tar -xz -C /opt \
    && mv "/opt/wildfly-${WILDFLY_VERSION}" /opt/wildfly \
    && /opt/wildfly/bin/add-user.sh -u admin -p admin --silent

COPY --from=build /src/eflow-worker-war/target/eflow-worker.war /opt/wildfly/standalone/deployments/eflow-worker.war

EXPOSE 8080 9990
CMD ["/opt/wildfly/bin/standalone.sh", "-c", "standalone-full.xml", "-b", "0.0.0.0", "-bmanagement", "0.0.0.0"]
