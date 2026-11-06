<!--
Sync Impact Report
- Version change: (template chưa điền) → 1.0.0
- Nguyên tắc: thêm mới I–VI (không có nguyên tắc cũ để đổi tên)
- Section thêm: Ràng buộc kỹ thuật và công nghệ; Quy trình phát triển và cổng chất lượng
- Section xóa: không
- Mẫu phụ thuộc: không sửa (chúng đọc constitution lúc chạy)
- TODO hoãn: không
-->
# Constitution Đồ án 2 – Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale

## Core Principles

### I. Ranh giới service và dữ liệu riêng (BẮT BUỘC)
Hệ thống MUST gồm đúng 9 service: `api-gateway`, `discovery-server`, `config-server`,
`identity-service`, `restaurant-service`, `order-service`, `payment-service`,
`flashsale-service`, `notification-service`. Mỗi service nghiệp vụ MUST có database PostgreSQL
riêng. Service MUST NOT đọc database của service khác và MUST NOT có khóa ngoại giữa hai database.
Lý do: tính độc lập triển khai và dữ liệu là nền tảng của kiến trúc microservices.

### II. Giao tiếp: sự kiện cho ghi, REST cho đọc
Thay đổi trạng thái liên service MUST đi qua sự kiện Kafka, dùng Transactional Outbox ở phía
gửi và Idempotent Consumer ở phía nhận. REST/OpenFeign MUST chỉ dùng để đọc hoặc kiểm tra hợp lệ.
Chỉ OpenFeign được dùng làm HTTP client; MUST NOT dùng RestTemplate hoặc WebClient.
Lý do: tránh giao dịch phân tán và đảm bảo không mất hoặc xử lý trùng sự kiện.

### III. Xác thực tập trung tại API Gateway
Chỉ API Gateway được giải mã JWT. Service phía sau MUST đọc danh tính từ header `X-User-Id` và
`X-User-Roles`, và MUST NOT mở cổng ra ngoài mạng Docker nội bộ.
Bí mật (mật khẩu, khóa VNPay, chuỗi bí mật) MUST NOT vào Git; MUST dùng biến môi trường.
Lý do: một điểm xác thực duy nhất, giảm bề mặt tấn công và rò rỉ bí mật.

### IV. Schema do Flyway quản lý
Bảng MUST do Flyway tạo; Hibernate MUST đặt `ddl-auto=validate`. Migration `V1`, `V2` đã chạy
MUST NOT bị sửa; thay đổi schema MUST là file mới (`V3__...` trở đi). Tiền là `BIGINT` (đồng),
thời gian là `TIMESTAMPTZ` (UTC), trạng thái là `VARCHAR` + `CHECK` và map bằng
`@Enumerated(EnumType.STRING)`. Khi tài liệu và `database/<service>/V*.sql` lệch nhau, SQL là
nguồn chuẩn. Lý do: lịch sử schema bất biến và kiểu dữ liệu nhất quán giữa các service.

### V. Spec-Driven, từng bước có duyệt (BẮT BUỘC)
Mỗi tính năng MUST đi qua thứ tự: `/speckit-specify` → `/speckit-clarify` → `/speckit-plan` →
`/speckit-tasks` → `/speckit-analyze` → `/speckit-implement` → `/speckit-converge`.
MUST dừng sau mỗi bước để sinh viên duyệt. MUST NOT viết code ngoài danh sách trong `tasks.md`
và MUST NOT chạy `/speckit-implement` khi sinh viên chưa yêu cầu. MUST NOT làm tính năng
Should, Could, Won't trừ khi được giao rõ. Lý do: đồ án một người, 12 tuần, cần kiểm soát phạm vi.

### VI. Hỏi, không đoán
Mâu thuẫn hoặc mơ hồ MUST được hỏi lại sinh viên. Các điểm trong `docs/quyet-dinh-con-treo.md`
MUST NOT được tự chọn thay sinh viên; gặp thì dừng và hỏi. MUST NOT đoán tên dependency hay phiên
bản; MUST tra start.spring.io hoặc tài liệu chính thức rồi ghi lại phiên bản đã dùng.
Khi kế hoạch lệch `docs/tien-do-thiet-ke-csdl.md`, theo file tiến độ. Lý do: quyết định thuộc về
sinh viên; đoán sai tốn nhiều hơn hỏi.

## Ràng buộc kỹ thuật và công nghệ

- Phiên bản cố định: Java 21, Spring Boot 4.x, Spring Cloud 2025.1.x.
- Công nghệ theo mục 2 của `docs/ke-hoach-do-an-2.md`. MUST NOT thêm MongoDB, Elasticsearch,
  Debezium, ELK, Redlock, Kubernetes.
- Chạy service từ IDE trên Windows MUST thêm `-Duser.timezone=UTC` (tránh lỗi múi giờ
  `Asia/Saigon` với PostgreSQL 16).
- Tài liệu, spec, tasks và phản hồi viết bằng tiếng Việt; tên class, biến, bảng, commit prefix
  bằng tiếng Anh.

## Quy trình phát triển và cổng chất lượng

- Thứ tự đọc trước khi làm việc: `docs/ke-hoach-do-an-2.md` → `docs/tien-do-thiet-ke-csdl.md` →
  `docs/quyet-dinh-con-treo.md` → `docs/use-case-tong-hop.md`, `docs/thiet-ke-csdl.md` →
  `database/<service>/V*.sql`.
- Mỗi kế hoạch (`/speckit-plan`) MUST có bước Constitution Check đối chiếu sáu nguyên tắc trên.
- Hoàn thành một tính năng MUST kèm cập nhật `docs/tien-do-thiet-ke-csdl.md` (đã xong gì, quyết
  định mới).

## Governance

Constitution này có hiệu lực cao hơn mọi thực hành khác của dự án. Sửa đổi MUST được sinh viên
duyệt, ghi vào Sync Impact Report, và nếu đổi quy tắc đang áp dụng thì MUST nêu cách chuyển đổi
mã hiện có. Phiên bản theo semantic versioning: MAJOR cho xóa hoặc định nghĩa lại nguyên tắc
không tương thích; MINOR cho thêm nguyên tắc hoặc mở rộng đáng kể; PATCH cho làm rõ, sửa chữ.
Mỗi lần `/speckit-analyze` và review tính năng MUST kiểm tra tuân thủ; vi phạm MUST được sửa hoặc
được biện minh bằng văn bản. Hướng dẫn chạy hằng ngày nằm ở `CLAUDE.md`.

**Version**: 1.0.0 | **Ratified**: 2026-10-28 | **Last Amended**: 2026-10-28
