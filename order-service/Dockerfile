# Ngữ cảnh build là GỐC kho mã (cần POM cha và thư mục database/): docker compose build order-service
FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY discovery-server/pom.xml discovery-server/
COPY api-gateway/pom.xml api-gateway/
COPY identity-service/pom.xml identity-service/
COPY restaurant-service/pom.xml restaurant-service/
# POM cha khai báo cả năm module nên cần pom của các module khác để Maven nạp được dự án.
# Khi POM cha thêm module mới, PHẢI thêm dòng COPY <module>/pom.xml tương ứng ở đây (và ở Dockerfile
# của mọi module khác), nếu không build trong Docker báo thiếu module.
COPY order-service/pom.xml order-service/
COPY event-consumer-common/pom.xml event-consumer-common/
COPY payment-service/pom.xml payment-service/
COPY flashsale-service/pom.xml flashsale-service/
# Migration Flyway nằm ngoài module (nguồn duy nhất của cấu trúc bảng); Maven chép vào db/migration lúc build
# (order-service/pom.xml, khối resources), nên phải có mặt trong tầng build.
COPY database/order-service database/order-service
# Thư viện dùng chung (event-consumer-common) được build cùng (-am) nên cần mã nguồn của nó.
COPY event-consumer-common/src event-consumer-common/src
COPY order-service/src order-service/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl order-service -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /build/order-service/target/order-service-*.jar app.jar
USER app
# 8086: API nghiệp vụ (không publish ra máy host, chỉ Gateway trong mạng Docker nối tới).
# 8087: cổng quản trị (actuator) cho healthcheck của Compose, cũng không publish.
EXPOSE 8086
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
