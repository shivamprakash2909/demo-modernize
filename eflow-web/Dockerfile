FROM maven:3.9-amazoncorretto-8 AS build
WORKDIR /src
COPY pom.xml ./pom.xml
COPY eflow-web-app/pom.xml ./eflow-web-app/pom.xml
COPY eflow-web-war/pom.xml ./eflow-web-war/pom.xml
RUN mvn -q -B dependency:go-offline
COPY eflow-web-app/src ./eflow-web-app/src
COPY eflow-web-war/src ./eflow-web-war/src
RUN mvn -q -B package -DskipTests \
    && cp /root/.m2/repository/org/postgresql/postgresql/42.7.3/postgresql-42.7.3.jar /tmp/postgresql.jar

FROM amazoncorretto:8
ARG WILDFLY_VERSION=26.1.3.Final
RUN yum install -y tar gzip shadow-utils && yum clean all \
    && curl -fsSL "https://github.com/wildfly/wildfly/releases/download/${WILDFLY_VERSION}/wildfly-${WILDFLY_VERSION}.tar.gz" \
       | tar -xz -C /opt \
    && mv "/opt/wildfly-${WILDFLY_VERSION}" /opt/wildfly \
    && /opt/wildfly/bin/add-user.sh -u admin -p admin --silent

COPY --from=build /tmp/postgresql.jar /tmp/postgresql.jar
COPY docker/wildfly/configure-eflow.cli /tmp/configure-eflow.cli
RUN cp /opt/wildfly/standalone/configuration/standalone-full.xml /opt/wildfly/standalone/configuration/standalone-eflow.xml \
    && /opt/wildfly/bin/jboss-cli.sh --file=/tmp/configure-eflow.cli \
    && rm -f /tmp/postgresql.jar /tmp/configure-eflow.cli \
    && rm -rf /opt/wildfly/standalone/configuration/standalone_xml_history/current

COPY --from=build /src/eflow-web-war/target/eflow-web.war /opt/wildfly/standalone/deployments/eflow-web.war

EXPOSE 8080 9990
CMD ["/opt/wildfly/bin/standalone.sh", "-c", "standalone-eflow.xml", "-b", "0.0.0.0", "-bmanagement", "0.0.0.0"]
