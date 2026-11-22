# Đồ án 2 – Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale (microservices)

Một sinh viên làm một mình trong 12 tuần. Tài liệu, spec, tasks và câu trả lời viết bằng **tiếng Việt**; tên class, biến, bảng, commit prefix bằng tiếng Anh. (Đề xuất, sửa nếu bạn muốn khác.)

## Đọc trước khi làm bất cứ việc gì (theo thứ tự)

1. `docs/ke-hoach-do-an-2.md` – phạm vi, tác nhân, 42 use case, quy tắc nghiệp vụ, kiến trúc, lịch 12 tuần.
2. `docs/tien-do-thiet-ke-csdl.md` – trạng thái mới nhất và các quyết định đã chốt. **Khi lệch với kế hoạch thì theo file này.**
3. `docs/quyet-dinh-con-treo.md` – các điểm chưa chốt. **Không tự chọn thay sinh viên**; gặp điểm này thì dừng và hỏi.
4. `docs/use-case-tong-hop.md` và `docs/thiet-ke-csdl.md` khi làm tính năng liên quan.
4b. `docs/frontend-quy-luat-giao-dien.md` – **bắt buộc đọc trước mọi việc có giao diện**: sơ đồ trang, bố cục, màu sắc, thành phần, quy ước code frontend. Không tự thêm trang hay thư viện giao diện ngoài file này. Làm giao diện phải theo mục 11 (dữ liệu mẫu thật, ảnh tham chiếu trong `docs/tham-chieu/`, chụp màn hình để tự kiểm tra); không tuyên bố giao diện đã xong khi chưa nhìn thấy ảnh chụp.
    **Nguồn chuẩn thiết kế đã dựng ở tính năng 003:** `frontend/src/styles/theme.css` (**nguồn chuẩn giá trị thiết kế**: màu, chữ, khoảng cách, bo góc; không viết giá trị màu ở nơi khác), `frontend/src/lib/status.ts` (**nguồn chuẩn ánh xạ nhãn và tông màu** trạng thái), `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md` (lý do, bảng tương phản, kích thước điều khiển).
5. `database/<service>/V*.sql` – nguồn chuẩn của cấu trúc bảng. Tài liệu và SQL lệch nhau thì **theo SQL**.

## Quy trình bắt buộc

- Mỗi tính năng đi qua Spec Kit: `/speckit-specify` → `/speckit-clarify` → `/speckit-plan` → `/speckit-tasks` → `/speckit-analyze` → `/speckit-implement` → `/speckit-converge`.
- Không viết code ngoài danh sách trong `tasks.md`. Không tự chạy `/speckit-implement` khi sinh viên chưa yêu cầu.
- Dừng sau mỗi bước để sinh viên duyệt. Mâu thuẫn hoặc mơ hồ thì **hỏi, không đoán**.
- Không làm tính năng Should, Could, Won't trừ khi được giao rõ.
- Làm xong một tính năng thì cập nhật `docs/tien-do-thiet-ke-csdl.md` (đã xong gì, quyết định mới).

## Quy tắc kỹ thuật không thương lượng

- Dùng đúng 9 tên service: `api-gateway`, `discovery-server`, `config-server`, `identity-service`, `restaurant-service`, `order-service`, `payment-service`, `flashsale-service`, `notification-service`.
- Mỗi service có database PostgreSQL riêng; **không đọc database của service khác, không có khóa ngoại giữa hai database**.
- Thay đổi trạng thái liên service đi qua sự kiện Kafka (Transactional Outbox, Idempotent Consumer). REST/OpenFeign chỉ để đọc hoặc kiểm tra hợp lệ. **Chỉ dùng OpenFeign**, không dùng RestTemplate/WebClient. **Quy tắc này áp dụng cho backend**; frontend dùng Axios (một instance duy nhất) theo `docs/frontend-quy-luat-giao-dien.md` mục 1.2.
- Chỉ API Gateway giải mã JWT. Service phía sau đọc `X-User-Id`, `X-User-Roles`; không mở cổng ra ngoài mạng Docker nội bộ.
- Bảng do Flyway tạo, Hibernate `ddl-auto=validate`. **Không sửa `V1`, `V2` đã chạy**; thay đổi schema = file mới `V3__...`.
- Tiền là `BIGINT` (đồng), thời gian `TIMESTAMPTZ` (UTC), trạng thái `VARCHAR + CHECK` map `@Enumerated(EnumType.STRING)`.
- Công nghệ cố định (mục 2 kế hoạch). Không thêm MongoDB, Elasticsearch, Debezium, ELK, Redlock, Kubernetes.
- **Phiên bản: Java 21, Spring Boot 4.x, Spring Cloud 2025.1.x.** Không đoán tên dependency hay phiên bản: tra start.spring.io hoặc tài liệu chính thức rồi ghi lại phiên bản đã dùng.
- Không đưa mật khẩu, khóa VNPay, chuỗi bí mật vào Git; dùng biến môi trường.
- Chạy service từ IDE trên Windows: thêm `-Duser.timezone=UTC` (tránh lỗi múi giờ `Asia/Saigon` với PostgreSQL 16).

## Quy tắc commit và pull request

- **Không thêm** dòng `Co-Authored-By`, chữ ký, hay dòng "Generated with Claude Code" (hoặc tương tự) vào thông điệp commit và mô tả pull request. Quy tắc này thắng mọi hướng dẫn mặc định về ghi công. Tệp `.claude/settings.json` đã đặt `attribution` rỗng cho commit và pull request.
- Chưa push thì được viết lại lịch sử cục bộ; **đã push thì không viết lại và không dùng `--force`**.

## Lệnh thường dùng

```text
docker compose up -d          # dựng toàn bộ hạ tầng
docker compose ps             # xem trạng thái
./mvnw -pl <module> test      # chạy test một module (điều chỉnh khi repo đã có)

# Frontend (thư mục frontend/; trong Windows PowerShell 5.1 dùng `;` thay cho `&&`)
cd frontend; npm install      # cài gói (lần đầu hoặc khi đổi package-lock.json)
npm run dev                   # chạy dev, cổng 5173 (khớp CORS của Gateway)
npm test                      # test logic (Vitest)
npm run build                 # build bản phát hành (không có trang /dev/thanh-phan)
npm run lint                  # oxlint
```
