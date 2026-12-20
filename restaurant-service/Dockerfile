# Ngữ cảnh build là GỐC kho mã (cần POM cha và thư mục database/): docker compose build restaurant-service
FROM maven:3-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY discovery-server/pom.xml discovery-server/
COPY api-gateway/pom.xml api-gateway/
COPY identity-service/pom.xml identity-service/
# POM cha khai báo cả bốn module nên cần pom của discovery-server, api-gateway và identity-service để Maven nạp được dự án.
# Khi POM cha thêm module mới, PHẢI thêm dòng COPY <module>/pom.xml tương ứng ở đây (và ở Dockerfile
# của mọi module khác), nếu không build trong Docker báo thiếu module.
COPY restaurant-service/pom.xml restaurant-service/
COPY order-service/pom.xml order-service/
COPY event-consumer-common/pom.xml event-consumer-common/
COPY payment-service/pom.xml payment-service/
COPY flashsale-service/pom.xml flashsale-service/
# Migration Flyway nằm ngoài module (nguồn duy nhất của cấu trúc bảng); Maven chép vào db/migration lúc build
# (restaurant-service/pom.xml, khối resources), nên phải có mặt trong tầng build.
COPY database/restaurant-service database/restaurant-service
COPY restaurant-service/src restaurant-service/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl restaurant-service -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /build/restaurant-service/target/restaurant-service-*.jar app.jar
# Kho tệp giấy tờ: tạo thư mục thuộc user app TRƯỚC khi đổi user, để Docker volume restaurant_documents
# được khởi tạo với đúng chủ và user app ghi được.
RUN mkdir -p /data/restaurant-documents && chown app:app /data/restaurant-documents
# Kho ảnh món (tính năng 005): riêng với kho giấy tờ (ảnh món phục vụ công khai, giấy tờ thì riêng tư); cùng cách: tạo
# thư mục thuộc user app TRƯỚC khi đổi user để Docker volume restaurant_images được khởi tạo với đúng chủ.
RUN mkdir -p /data/restaurant-images && chown app:app /data/restaurant-images
USER app
# 8084: API nghiệp vụ (không publish ra máy host, chỉ Gateway trong mạng Docker nối tới).
# 8085: cổng quản trị (actuator) cho healthcheck của Compose, cũng không publish.
EXPOSE 8084
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
