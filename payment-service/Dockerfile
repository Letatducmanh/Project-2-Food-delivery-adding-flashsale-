# Ngữ cảnh build là GỐC kho mã (cần POM cha, thư viện event-consumer-common và thư mục database/):
# docker compose build payment-service
FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY discovery-server/pom.xml discovery-server/
COPY api-gateway/pom.xml api-gateway/
COPY identity-service/pom.xml identity-service/
COPY restaurant-service/pom.xml restaurant-service/
COPY order-service/pom.xml order-service/
# POM cha khai báo mọi module nên cần pom của các module khác để Maven nạp được dự án.
# Khi POM cha thêm module mới, PHẢI thêm dòng COPY <module>/pom.xml tương ứng ở đây (và ở Dockerfile
# của mọi module khác), nếu không build trong Docker báo thiếu module.
COPY event-consumer-common/pom.xml event-consumer-common/
COPY payment-service/pom.xml payment-service/
COPY flashsale-service/pom.xml flashsale-service/
# Migration Flyway nằm ngoài module (nguồn duy nhất của cấu trúc bảng); Maven chép vào db/migration lúc build
# (payment-service/pom.xml, khối resources), nên phải có mặt trong tầng build.
COPY database/payment-service database/payment-service
# Thư viện dùng chung được build cùng (-am) nên cần mã nguồn của nó.
COPY event-consumer-common/src event-consumer-common/src
COPY payment-service/src payment-service/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl payment-service -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /build/payment-service/target/payment-service-*.jar app.jar
USER app
# 8090: máy chủ web nhúng (không có đường HTTP nghiệp vụ ở 010) và 8091: cổng quản trị (actuator) cho healthcheck
# của Compose. Cả hai KHÔNG publish ra máy host.
EXPOSE 8090
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
