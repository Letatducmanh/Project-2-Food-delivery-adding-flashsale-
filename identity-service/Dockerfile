# Ngữ cảnh build là GỐC kho mã (cần POM cha và thư mục database/): docker compose build identity-service
FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY discovery-server/pom.xml discovery-server/
COPY api-gateway/pom.xml api-gateway/
# POM cha khai báo cả ba module nên cần pom của discovery-server và api-gateway để Maven nạp được dự án.
# Khi POM cha thêm module mới, PHẢI thêm dòng COPY <module>/pom.xml tương ứng ở đây (và ở Dockerfile
# của mọi module khác), nếu không build trong Docker báo thiếu module.
COPY identity-service/pom.xml identity-service/
COPY restaurant-service/pom.xml restaurant-service/
COPY order-service/pom.xml order-service/
COPY event-consumer-common/pom.xml event-consumer-common/
COPY payment-service/pom.xml payment-service/
COPY flashsale-service/pom.xml flashsale-service/
# Migration Flyway nằm ngoài module (nguồn duy nhất của cấu trúc bảng); Maven chép vào db/migration lúc build
# (identity-service/pom.xml, khối resources), nên phải có mặt trong tầng build.
COPY database/identity-service database/identity-service
COPY identity-service/src identity-service/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl identity-service -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /build/identity-service/target/identity-service-*.jar app.jar
USER app
# 8082: API nghiệp vụ (không publish ra máy host, chỉ Gateway trong mạng Docker nối tới).
# 8083: cổng quản trị (actuator) cho healthcheck của Compose, cũng không publish.
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
