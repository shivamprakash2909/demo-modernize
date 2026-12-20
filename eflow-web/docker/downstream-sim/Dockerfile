FROM maven:3.9-amazoncorretto-8 AS build
WORKDIR /sim
COPY src ./src
RUN mkdir -p out && javac -source 1.8 -target 1.8 -encoding UTF-8 -d out src/com/lumenpoc/sim/DownstreamSimMain.java

FROM amazoncorretto:8
WORKDIR /sim
COPY --from=build /sim/out ./out
EXPOSE 8090
CMD ["java", "-cp", "/sim/out", "com.lumenpoc.sim.DownstreamSimMain"]
