# Ngữ cảnh build là GỐC kho mã (cần POM cha): docker compose build discovery-server
FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY discovery-server/pom.xml discovery-server/
# POM cha khai báo cả hai module nên cần pom của api-gateway để Maven nạp được dự án.
# Khi POM cha thêm module mới, PHẢI thêm dòng COPY <module>/pom.xml tương ứng ở đây (và ở Dockerfile
# của mọi module khác), nếu không build trong Docker báo thiếu module.
COPY api-gateway/pom.xml api-gateway/
COPY identity-service/pom.xml identity-service/
COPY restaurant-service/pom.xml restaurant-service/
COPY order-service/pom.xml order-service/
COPY event-consumer-common/pom.xml event-consumer-common/
COPY payment-service/pom.xml payment-service/
COPY flashsale-service/pom.xml flashsale-service/
COPY discovery-server/src discovery-server/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl discovery-server -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /build/discovery-server/target/discovery-server-*.jar app.jar
USER app
EXPOSE 8761
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
