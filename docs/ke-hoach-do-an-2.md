# Kế hoạch Đồ án 2 – Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale (Microservices)

<!-- pdf:skip-start -->
> **Tài liệu ngữ cảnh dự án.** Cập nhật lần cuối: 2026-11-19 (công nghệ frontend của tính năng 003 và trạng thái tuần 3; trước đó 2026-10-28: đồng bộ tiến độ, các quyết định 2026-10-20 và 2026-10-28).
> Chi tiết use case (danh sách, phân rã «include»/«extend», ghi chú đặc tả, điểm còn mở) nằm ở `docs/use-case-tong-hop.md`; hình vẽ nằm trong `use-case-tong-quat-theo-phan-he.drawio`, `use-case-phan-ra.drawio` và bản PDF `use-case-hinh-ve.pdf`.
> Thiết kế CSDL, mã SQL, tiến độ chi tiết và quy ước viết code nằm cùng thư mục `docs/`: `tien-do-thiet-ke-csdl.md` (**đọc trước khi viết code**), `thiet-ke-csdl.md`, `ma-sql-tao-database.md`, `quyet-dinh-con-treo.md`. **Khi file đó lệch file này: theo `docs/tien-do-thiet-ke-csdl.md`; về cấu trúc bảng thì theo file SQL.**
> Claude / Claude Code: đọc file này trước khi phân tích, thiết kế hoặc viết code cho dự án. Mọi quyết định dưới đây đã được sinh viên chốt. Nếu yêu cầu mới mâu thuẫn với file này, hãy hỏi lại trước khi làm, và cập nhật file (kể cả mục "Nhật ký quyết định") khi phạm vi thay đổi.

## 0. Tóm tắt nhanh

| Hạng mục | Giá trị |
| --- | --- |
| Loại đề tài | Đồ án 2 (đại học), giả định 1 sinh viên thực hiện |
| Thời gian | 12 tuần; **đang ở tuần 3 (2026-10-28)** |
| Mục tiêu chính | Làm nổi bật kiến trúc microservices; Flash Sale không bán vượt số suất (oversell) |
| Backend | Java 21, **Spring Boot 4.x**, **Spring Cloud 2025.1.x** (Gateway, Eureka, Config, OpenFeign, Resilience4j) |
| Công cụ điều khiển AI khi code | **Spec Kit** cho Claude Code (specify → plan → tasks → implement → converge) |
| Messaging / dữ liệu | Apache Kafka (KRaft), PostgreSQL 16 (database per service), Redis |
| Frontend | Một ứng dụng React + TypeScript (Vite) + Tailwind, phân trang theo vai trò, phục vụ qua Nginx |
| Hạ tầng | Docker Compose (không dùng Kubernetes) |
| Tác nhân chính | 4: Guest, Customer, Merchant, Admin — **không có Shipper/Tài xế** |
| Service | 9: 3 hạ tầng + 6 nghiệp vụ — **không có delivery-service** |
| Use case | 42 (31 Must, 7 Should, 4 Could) |
| Đơn hàng | **Một đơn chỉ thuộc một nhà hàng**; VNPay trả trước, quán xác nhận sau |
| Thời hạn đã chốt | X = 10 phút (thanh toán VNPay), Y = 7 phút (quán xác nhận), H = 5 phút (giữ chỗ Flash Sale); nằm trong cấu hình |

**Tiến độ hiện tại (2026-10-28)**

| Hạng mục | Trạng thái |
| --- | --- |
| Tác nhân, 42 use case, MoSCoW, biểu đồ use case (tổng quát và phân rã 6 phân hệ) | **Xong**. Biểu đồ phân rã đã có UC35.3; còn xuất lại PDF |
| Đặc tả chi tiết từng use case (kịch bản) | Chưa làm; làm sát tuần cần dùng, ưu tiên nhóm Must theo luồng nghiệp vụ |
| ERD, thiết kế CSDL (42 bảng, 6 database), mã SQL Flyway, từ điển dữ liệu | **Xong**; đã chạy thử trên PostgreSQL 16 (39 phép thử ràng buộc đạt). Còn xuất lại PDF/PNG của ERD |
| Kiến trúc, danh sách service, sự kiện Kafka (mục 5, 6) | Xong ở mức tổng quan |
| API spec (OpenAPI), sequence diagram, danh sách Kafka topic chi tiết, wireframe | Chưa làm; làm sát tuần cần dùng (tuần 3 chỉ cần OpenAPI và sequence diagram của identity) |
| Chọn công nghệ code (Spring Boot 4, Spec Kit) | Đã chốt; Spec Kit sinh viên đã tải về, chưa chạy `specify init` |
| Code | Chưa bắt đầu; tuần 3 là bước đầu tiên |

**Nhật ký quyết định**

| Ngày | Quyết định | Lý do |
| --- | --- | --- |
| 2026-10-06 | Bỏ tác nhân Tài xế, 6 use case liên quan và delivery-service. Nhà hàng tự giao, trạng thái giao hàng do Merchant cập nhật trong order-service (`OrderDelivering`, `OrderCompleted`). | Phần tài xế dài và nhiều nghiệp vụ, không phục vụ mục tiêu làm nổi bật kiến trúc microservices; tiết kiệm thời gian cho Flash Sale. |
| 2026-10-07 | Bổ sung: Gateway truyền header định danh, Redis blacklist token, Resilience4j Bulkhead, Docker network nội bộ, Nginx phục vụ frontend, Kafka KRaft, composite/covering index; chọn Tailwind. Could: Google OAuth2, Prometheus + Grafana. Không dùng: RestTemplate/WebClient, MongoDB, Elasticsearch, Debezium, JetCache, Redlock, ELK, partitioning (mục 2). | Đối chiếu với một dự án Flash Sale quy mô lớn hơn; chỉ lấy những gì rẻ và phục vụ mục tiêu đồ án, tránh tốn RAM. |
| 2026-10-07 | Rà soát vai trò tác nhân: Đăng nhập chỉ gắn với tác nhân có tài khoản (không gắn Guest); Đăng ký đối tác chuyển sang Guest; "tự giao hàng" gộp vào Cập nhật trạng thái đơn; thêm Quên mật khẩu, Cập nhật trạng thái hoạt động của quán, Quản lý danh mục loại hình quán, Đọc đánh giá. Bảng use case đánh số lại: 42 use case. Đăng nhập Google (Could) là phần mở rộng của Đăng nhập, không tính thành use case riêng. | Mỗi use case phải là một mục tiêu trọn vẹn trong hệ thống; bổ sung các use case còn thiếu để luồng nghiệp vụ khép kín. |
| 2026-10-07 | Mỗi giỏ hàng và mỗi đơn chỉ chứa món của một nhà hàng. Đặt món đa cửa hàng đưa vào Won't (hướng phát triển). | Nhà hàng tự giao nên đơn nhiều quán phải tách đơn và hoàn tiền một phần; giữ Saga gọn, dành thời gian cho Flash Sale. |
| 2026-10-07 | Mọi món ăn phải được Admin duyệt trước khi hiển thị. Merchant nhập thông tin, mô tả món và tải lên giấy tờ an toàn vệ sinh thực phẩm liên quan; Admin xem rồi duyệt hoặc từ chối. | Kiểm soát chất lượng và an toàn thực phẩm của món bán trên nền tảng. |
| 2026-10-07 | Đánh giá nhà hàng/món ăn nâng từ Could lên Should; dữ liệu đánh giá lưu trong PostgreSQL của restaurant-service. | Đọc đánh giá (Guest) và viết đánh giá (Customer) là vai trò chính của tác nhân. |
| 2026-10-07 | Thanh toán VNPay trả trước, quán xác nhận sau; quán từ chối hoặc quá hạn không xác nhận thì hệ thống tự hoàn tiền. Đơn Flash Sale chỉ thanh toán VNPay. | Tránh khách đặt rồi không nhận hàng (bùng đơn); Flash Sale cần chốt thanh toán trong thời hạn giữ chỗ. |
| 2026-10-07 | Món trong giỏ chỉ có ghi chú tự do (ví dụ "ít đá", "không hành"), không làm nhóm tùy chọn size/topping có giá cộng thêm; nhóm tùy chọn đưa vào Won't (hướng phát triển). Giỏ hàng lưu Redis, tự xóa sau 24 giờ; Guest phải đăng nhập mới thêm vào giỏ được. | Ghi chú đủ đáp ứng nhu cầu dặn quán; nhóm tùy chọn làm restaurant-service và cách tính giá phức tạp hơn nhiều mà không phục vụ mục tiêu đồ án. |
| 2026-10-07 | Thêm tác nhân trừu tượng "Người dùng đã đăng ký" (kế thừa Guest), Customer và Merchant kế thừa tác nhân này. Admin không kế thừa: tài khoản Admin tạo sẵn, không tự đăng ký, không có Quên mật khẩu; Admin chỉ nối trực tiếp với UC08 và UC10. UC09 bỏ Admin khỏi cột tác nhân. Biểu đồ use case tổng quát vẽ theo phân hệ của từng tác nhân. | Quên mật khẩu qua email là kẽ hở bảo mật với tài khoản quyền cao nhất; Admin không phải người dùng tự đăng ký. |
| 2026-10-07 | Khi đăng ký đối tác, nhà hàng phải tải lên giấy tờ cơ sở (giấy phép kinh doanh, giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm); Admin xem giấy tờ khi duyệt nhà hàng. Merchant cập nhật được giấy tờ cơ sở; giấy tờ mới được Admin xem lại, trong lúc chờ quán vẫn hoạt động bình thường. | Đảm bảo chất lượng quán ăn, giảm phàn nàn của khách. |
| 2026-10-07 | Loại hình quán là danh sách cố định nạp sẵn vào database của restaurant-service (12 loại: Cơm; Bún, phở, miến; Bánh mì, xôi; Đồ ăn vặt; Trà sữa, đồ uống; Cà phê; Lẩu, nướng; Gà rán, đồ ăn nhanh; Pizza, món Âu; Món chay; Bánh ngọt, tráng miệng; Hải sản). Quán chọn 1–2 loại hình khi đăng ký đối tác và sửa trong UC22; Admin kiểm tra khi duyệt nhà hàng. UC33 (Admin quản lý loại hình qua giao diện) hạ từ Must xuống Could. | Danh sách gần như không đổi; bớt một màn hình và API ở tuần 4 vốn đã nặng. Món cụ thể (ví dụ bánh đa) tìm bằng từ khóa, không cần thành loại hình. |
| 2026-10-07 | Giấy tờ của từng món chuyển thành tùy chọn (ví dụ giấy nguồn gốc nguyên liệu khi có); món vẫn phải được Admin duyệt trước khi hiển thị. Trên biểu đồ, "Tải lên giấy tờ của món" «extend» "Thêm món mới" và "Sửa thông tin món". | Giấy chứng nhận an toàn thực phẩm đã nộp ở cấp cơ sở khi đăng ký đối tác, bắt nộp lại cho từng món là thừa. |
| 2026-10-20 | Thiết kế CSDL: một container PostgreSQL 16 chứa 6 database (`identity_db`, `restaurant_db`, `order_db`, `payment_db`, `flashsale_db`, `notification_db`), mỗi database một role riêng, `REVOKE CONNECT … FROM PUBLIC`; không có khóa ngoại giữa hai database (tham chiếu logic); bảng do Flyway tạo, Hibernate chỉ `validate`; tiền `BIGINT`, thời gian `TIMESTAMPTZ`, trạng thái `VARCHAR + CHECK`. | Đúng Database per Service nhưng tiết kiệm RAM; ranh giới service rõ; lịch sử schema rõ ràng. |
| 2026-10-20 | **Không** thêm MongoDB cho đánh giá và **không** thêm `analytics_db`; dashboard (UC28, UC38) dùng truy vấn trên database từng service + API Composition. | Đánh giá đã nằm trong `restaurant_db`; dữ liệu đồ án nhỏ; đã có chỉ mục covering cho doanh thu. |
| 2026-10-28 | **Flash Sale hướng B:** mỗi khách tối đa **một lượt giữ cho mỗi món**; lượt giữ gồm `quantity` suất (1–99), không vượt hạn mức `max_per_customer` của món (quán đặt khi đăng ký món, mặc định 1). Thay cho quy tắc "mỗi khách tối đa 1 suất". Đơn Flash Sale vẫn **chỉ chứa một món**; nhiều món cùng quán là hướng phát triển. | Cho khách mua nhiều suất một món nhưng vẫn chặn vét hàng; giữ Saga gọn. Đặt `max_per_customer = 1` cho hành vi như cũ. |
| 2026-10-28 | **3C, gỡ món khỏi phiên Flash Sale** (UC35.3, «extend» UC35): chặn lượt giữ mới, **lượt đã giữ trước thời điểm gỡ vẫn hợp lệ**; thêm trạng thái `REMOVED` cho `flash_sale_items`; Redis `fs:item:{itemId}.status = REMOVED` (ghi Redis trước, DB sau). Tự động gỡ khi món bị gỡ toàn nền tảng là Could. | Công bằng với khách đã bấm mua trước, không cần luồng hủy hay hoàn tiền mới. |
| 2026-10-28 | **Thời hạn:** X = 10 phút, Y = 7 phút, H = 5 phút (nằm trong cấu hình, đổi được; demo có thể đặt 1–2 phút). | Sinh viên đề xuất, hợp khoảng Claude gợi ý. |
| 2026-10-28 | Các quyết định kỹ thuật chốt theo đề xuất (chi tiết ở `docs/quyet-dinh-con-treo.md`): các phiên Flash Sale không chồng khung giờ; món bị gỡ (`REMOVED`) là trạng thái cuối; mỗi Merchant một nhà hàng; phí giao cố định do quán đặt (cả đơn Flash Sale); khóa tài khoản thu hồi token ngay (access token 15 phút, refresh token 7 ngày); đăng ký đối tác do frontend điều phối hai bước (tuần 3 chỉ làm phần tài khoản); tài khoản tạo `ACTIVE` ngay, xác thực email để tuần 7 nếu còn thời gian. | Giữ phạm vi vừa sức trong 12 tuần. |
| 2026-10-28 | **Spring Boot 4.x + Spring Cloud 2025.1.x** thay cho "Spring Boot 3.x". | Mọi nhánh 3.x đã hết hỗ trợ mã nguồn mở từ 30/6/2026. |
| 2026-10-28 | Dùng **Spec Kit** để kiểm soát Claude Code khi viết code; đánh giá lại sau tuần 3. | Dễ kiểm soát AI; spec, plan, tasks nằm trong repo để duyệt. |
| 2026-11-18 | **ĐM-08 chốt hoàn toàn** (tính năng 003): access token chỉ trong bộ nhớ; refresh token và bản chụp người dùng (`id`, `email`, `fullName`, `roles`) ở `localStorage` khóa `giaodoan.session.v1`. Frontend dùng thêm React Router, react-hook-form, zod; chưa thêm STOMP. Tên thương hiệu tạm "Giao Nhanh". | Tải lại trang không phải đăng nhập lại; frontend cần biết vai trò để chặn trang; chi tiết ở `specs/003-giao-dien-xac-thuc/research.md` D3. |

**Quy ước khi viết code**

- Tên service (artifactId, tên trong Eureka, prefix route Gateway) dùng đúng tên ở mục 5: `api-gateway`, `discovery-server`, `config-server`, `identity-service`, `restaurant-service`, `order-service`, `payment-service`, `flashsale-service`, `notification-service`.
- Mỗi service nghiệp vụ có database PostgreSQL riêng; không service nào đọc trực tiếp database của service khác.
- Thay đổi trạng thái liên service đi qua sự kiện Kafka (mục 6); REST/Feign chỉ dùng để đọc dữ liệu hoặc kiểm tra hợp lệ. Chỉ dùng OpenFeign, không dùng RestTemplate/WebClient.
- Chỉ API Gateway giải mã JWT; service phía sau đọc `X-User-Id`, `X-User-Roles` do Gateway gắn vào header và không mở cổng ra ngoài mạng Docker nội bộ.
- Cấu trúc bảng lấy từ file SQL trong `database/` (bản sao ở `docs/ma-sql-tao-database.md`); không tự thiết kế lại data model. Quy ước map entity JPA, Flyway, Outbox, múi giờ: `docs/tien-do-thiet-ke-csdl.md` mục 5.
- Quy tắc nghiệp vụ đã chốt nằm ở cuối mục 4; đặc tả use case và code phải bám theo.
- Ưu tiên làm hết nhóm Must trước tuần 10; Should/Could chỉ làm khi còn thời gian.
<!-- pdf:skip-end -->

## 1. Tổng quan và phạm vi

Dự án xây dựng hệ thống đặt và giao đồ ăn trực tuyến theo kiến trúc microservices trong 12 tuần, với điểm nhấn là module Flash Sale chịu được tải đột biến và không bán vượt số suất (oversell).

**Mục tiêu đồ án**

- Hoàn thiện luồng nghiệp vụ cốt lõi: khách đặt món → thanh toán (VNPay trả trước, COD trả khi nhận) → nhà hàng xác nhận → nhà hàng tự giao → khách nhận hàng.
- Flash Sale đảm bảo 3 điều: không oversell, mỗi khách chỉ mua trong hạn mức quán đặt (một lượt giữ cho mỗi món, tối đa `max_per_customer` suất, mặc định 1), hệ thống không sập khi lượng truy cập tăng đột ngột.
- Áp dụng và giải thích được các pattern microservices tiêu biểu: API Gateway, Service Discovery, Saga, Circuit Breaker, Event-Driven.
- Chứng minh bằng số liệu: load test kịch bản khoảng 1.000 người dùng đồng thời tranh 100 suất, tồn kho cuối cùng phải khớp.

**Phạm vi ưu tiên (MoSCoW)** — làm hết nhóm Must trước tuần 10; Should/Could chỉ làm khi còn thời gian.

| Mức ưu tiên | Nội dung |
| --- | --- |
| Must (bắt buộc) | Đăng ký/đăng nhập JWT, phân quyền theo vai trò; đăng xuất thu hồi token (Redis blacklist); quản lý nhà hàng và thực đơn; kiểm duyệt nhà hàng (kèm giấy tờ cơ sở) và món ăn; tìm kiếm, lọc theo loại hình quán; giỏ hàng và đặt hàng (một quán mỗi đơn); thanh toán COD + VNPay sandbox (VNPay trả trước, quán từ chối thì hoàn tiền); Flash Sale (trừ kho nguyên tử, hạn mức mua mỗi khách, rate limit, tạo đơn bất đồng bộ, hoàn kho khi quá hạn, Admin gỡ món khỏi phiên); nhà hàng tự cập nhật trạng thái giao hàng; thông báo real-time; API Gateway truyền header định danh + Service Discovery; chạy toàn bộ bằng Docker Compose; load test Flash Sale |
| Should (nên có) | Config Server; Transactional Outbox; Distributed Tracing (Zipkin); đánh giá nhà hàng/món ăn; quên mật khẩu qua email; xác thực email khi đăng ký; dashboard thống kê cho Admin và nhà hàng; integration test với Testcontainers; Swagger tập trung qua Gateway |
| Could (có thì tốt) | Admin quản lý danh mục loại hình quán qua giao diện; mã giảm giá; nhà hàng phản hồi đánh giá; Admin ẩn đánh giá vi phạm; đăng nhập Google (OAuth2); tự động gỡ món khỏi phiên Flash Sale khi món bị gỡ toàn nền tảng; CI/CD với GitHub Actions; deploy lên VPS/cloud; Prometheus + Grafana theo dõi load test |
| Won't (ngoài phạm vi) | Tác nhân tài xế và điều phối giao hàng; đặt món nhiều nhà hàng trong một đơn (hướng phát triển); đơn Flash Sale nhiều món (hướng phát triển); tùy chọn món dạng size/topping có giá cộng thêm (hướng phát triển); lọc theo khoảng cách/định vị; app mobile native; gợi ý món bằng AI; tối ưu tuyến đường giao hàng; Kubernetes; thanh toán thật; Elasticsearch, MongoDB, Debezium, ELK, cache 2 lớp, Redlock (lý do ở mục 2) |

## 2. Công nghệ sử dụng

Backend dùng Java 21 + Spring Boot 4.x / Spring Cloud 2025.1.x, giao tiếp đồng bộ qua REST/OpenFeign và bất đồng bộ qua Kafka; toàn bộ hệ thống chạy cục bộ bằng Docker Compose.

| Nhóm | Công nghệ |
| --- | --- |
| Backend | Java 21 (LTS), Spring Boot 4.x, Spring Web (MVC), Spring Data JPA, Spring Security, Bean Validation, Flyway, MapStruct, Lombok |
| Microservices | Spring Cloud Gateway, Netflix Eureka, Spring Cloud Config, OpenFeign (client REST duy nhất), Resilience4j (Circuit Breaker, Retry, Bulkhead) |
| Messaging | Apache Kafka chế độ KRaft (không cần Zookeeper) + Kafka UI (quan sát topic, message) |
| CSDL & Cache | PostgreSQL 16 (mỗi service một database), Redis (cache, giỏ hàng, tồn kho Flash Sale, rate limit, blacklist token đã thu hồi) |
| Real-time | WebSocket (STOMP); **client STOMP ở frontend chưa thêm** (thêm ở tính năng thông báo, tuần 7) |
| Thanh toán | VNPay Sandbox + Mock Payment (dùng khi test/demo) |
| Frontend | ReactJS + TypeScript (Vite), Tailwind CSS (thành phần giao diện từ shadcn/ui), **React Router, react-hook-form + zod** (sinh viên đồng ý 2026-11-18), Axios, TanStack Query (React Query); kiểm thử logic bằng Vitest + Testing Library; bản build phục vụ qua Nginx. Phiên bản thật: `docs/phien-ban-cong-nghe.md` mục 6 |
| Quan sát hệ thống | Spring Boot Actuator, Micrometer Tracing + Zipkin; Prometheus + Grafana (Could) |
| Kiểm thử | JUnit 5, Mockito, Testcontainers, Postman, k6 hoặc JMeter (load test) |
| DevOps | Docker, Docker Compose (mạng nội bộ, chỉ mở cổng Gateway và Nginx), Git + GitHub |
| Phát triển với AI | Claude Code + Spec Kit (spec → plan → tasks → implement), `CLAUDE.md`, constitution của dự án |
| Thiết kế & tài liệu | draw.io hoặc StarUML (UML), Figma (giao diện), Swagger/OpenAPI |

Hai quyết định giúp tiết kiệm thời gian: một container PostgreSQL chứa nhiều database riêng cho từng service (vẫn đúng Database per Service), và một ứng dụng React duy nhất phân trang theo vai trò thay vì 3 app riêng. Phiên bản đã chốt: Spring Boot 4.x và Spring Cloud 2025.1.x (các nhánh Boot 3.x đã hết hỗ trợ mã nguồn mở từ 30/6/2026). Phiên bản cụ thể của từng thư viện (Gateway, OpenFeign, Resilience4j, springdoc, Testcontainers, Hibernate…) phải tra tài liệu chính thức khi dựng project, không đoán.

**Công nghệ đã cân nhắc nhưng không dùng** — tham khảo từ một dự án e-commerce Flash Sale quy mô lớn hơn (22 container); các lựa chọn dưới đây không phục vụ mục tiêu của đồ án hoặc quá tốn RAM cho máy cá nhân.

| Công nghệ | Lý do không dùng |
| --- | --- |
| RestTemplate, WebClient | Chỉ dùng OpenFeign cho nhất quán; RestTemplate đang ở chế độ chỉ bảo trì |
| MongoDB | Đánh giá món lưu trong PostgreSQL của restaurant-service là đủ; thêm một loại CSDL không đáng công |
| Elasticsearch + CQRS | Tốn 1–2 GB RAM; dữ liệu món ăn ít, tìm kiếm và lọc bằng PostgreSQL là đủ; đưa vào hướng phát triển |
| Debezium CDC | Thêm cả cụm Kafka Connect; Transactional Outbox dùng cách đọc bảng outbox định kỳ là đủ |
| JetCache (Caffeine + Redis) | Cache 2 lớp phát sinh bài toán mất hiệu lực cache giữa các instance; Spring Cache + Redis là đủ |
| Redisson Redlock | Lua script trừ kho nguyên tử không cần khóa nên chịu tải tốt hơn; Redlock không có tác dụng trên 1 node Redis |
| ELK Stack | Khoảng 3 GB RAM; correlation ID trong log + Zipkin đủ để debug |
| Table partitioning, Materialized view | Dữ liệu đồ án quá nhỏ để thấy lợi ích |

## 3. Tác nhân

Hệ thống có 4 tác nhân chính (người dùng) và 3 tác nhân phụ (hệ thống bên ngoài hoặc tác vụ tự động). Trên biểu đồ use case có thêm tác nhân trừu tượng **Người dùng đã đăng ký**: tác nhân này kế thừa Khách vãng lai và giữ các use case tài khoản dùng chung (đăng nhập, quên mật khẩu, hồ sơ, nhận thông báo); Khách hàng và Chủ nhà hàng kế thừa nó (quan hệ generalization). Quản trị viên không kế thừa: tài khoản Admin được tạo sẵn, không tự đăng ký, không có quên mật khẩu, chỉ dùng đăng nhập và quản lý hồ sơ, đổi mật khẩu. Không có tác nhân Tài xế: nhà hàng tự giao và cập nhật trạng thái giao hàng.

| Tác nhân | Loại | Vai trò |
| --- | --- | --- |
| Khách vãng lai (Guest) | Chính | Xem, tìm kiếm, lọc nhà hàng và món ăn theo loại hình quán; xem thực đơn; đọc đánh giá; xem Flash Sale; đăng ký tài khoản khách hàng hoặc đăng ký đối tác nhà hàng (kèm giấy tờ cơ sở) |
| Khách hàng (Customer) | Chính | Kế thừa Guest; đặt món (một quán mỗi đơn), thanh toán, săn Flash Sale, theo dõi đơn real-time, xem lịch sử và hủy đơn, viết đánh giá |
| Chủ nhà hàng (Merchant) | Chính | Quản lý thông tin và trạng thái hoạt động của quán (mỗi Merchant một nhà hàng); quản lý thực đơn (gửi món để Admin duyệt, giấy tờ của món là tùy chọn); xác nhận/từ chối đơn; tự giao và cập nhật trạng thái đơn; đăng ký món tham gia Flash Sale (giá sale, số suất, hạn mức mỗi khách); xem báo cáo kinh doanh |
| Quản trị viên (Admin) | Chính | Kiểm duyệt nhà hàng (xem giấy tờ cơ sở) và món ăn; quản lý người dùng; quản lý danh mục loại hình quán (Could); quản lý phiên Flash Sale, duyệt và gỡ món tham gia; giám sát đơn hàng; xem thống kê |
| Cổng thanh toán VNPay | Phụ (hệ thống ngoài) | Xử lý giao dịch, gửi kết quả thanh toán (IPN), hoàn tiền |
| Dịch vụ Email (SMTP) | Phụ (hệ thống ngoài) | Gửi email xác thực tài khoản, đặt lại mật khẩu và thông báo đơn hàng |
| Bộ lập lịch (Scheduler) | Phụ (hệ thống) | Tự động mở/đóng phiên Flash Sale; hủy đơn quá hạn thanh toán hoặc quá hạn xác nhận, kèm hoàn kho và hoàn tiền |

## 4. Use case theo tác nhân

Hệ thống có 42 use case: 31 Must, 7 Should, 4 Could; cột Service cho biết service chịu trách nhiệm chính. Use case con (kể cả UC35.3 Gỡ món khỏi phiên Flash Sale) không tính thêm vào số này. Chi tiết kịch bản từng use case sẽ đặc tả sát tuần cần dùng; danh sách use case con ở `docs/use-case-tong-hop.md`.

| Mã | Use case | Tác nhân | Service | Ưu tiên |
| --- | --- | --- | --- | --- |
| UC01 | Xem danh sách nhà hàng | Guest | restaurant | Must |
| UC02 | Tìm kiếm, lọc nhà hàng và món ăn | Guest | restaurant | Must |
| UC03 | Xem chi tiết nhà hàng và thực đơn | Guest | restaurant | Must |
| UC04 | Đọc đánh giá nhà hàng, món ăn | Guest | restaurant | Should |
| UC05 | Xem phiên Flash Sale đang/sắp diễn ra | Guest | flashsale | Must |
| UC06 | Đăng ký tài khoản khách hàng | Guest | identity | Must |
| UC07 | Đăng ký đối tác nhà hàng | Guest | identity, restaurant | Must |
| UC08 | Đăng nhập, đăng xuất | Customer, Merchant, Admin | identity | Must |
| UC09 | Quên mật khẩu (đặt lại qua email) | Customer, Merchant | identity, notification | Should |
| UC10 | Quản lý hồ sơ cá nhân, đổi mật khẩu | Customer, Merchant, Admin | identity | Must |
| UC11 | Nhận thông báo | Customer, Merchant | notification | Must |
| UC12 | Quản lý địa chỉ giao hàng | Customer | identity | Must |
| UC13 | Quản lý giỏ hàng | Customer | order | Must |
| UC14 | Đặt hàng | Customer | order | Must |
| UC15 | Thanh toán đơn hàng (COD/VNPay) | Customer, VNPay | payment | Must |
| UC16 | Săn mua món Flash Sale | Customer | flashsale, order | Must |
| UC17 | Hủy đơn hàng | Customer | order, payment | Must |
| UC18 | Theo dõi trạng thái đơn real-time | Customer | order, notification | Must |
| UC19 | Xem lịch sử, chi tiết đơn hàng | Customer | order | Must |
| UC20 | Viết đánh giá món ăn, nhà hàng | Customer | restaurant | Should |
| UC21 | Áp dụng mã giảm giá | Customer | order | Could |
| UC22 | Quản lý thông tin nhà hàng | Merchant | restaurant | Must |
| UC23 | Cập nhật trạng thái hoạt động (mở/tạm ngưng nhận đơn, còn/hết món) | Merchant | restaurant | Must |
| UC24 | Quản lý thực đơn (danh mục, món ăn; gửi món để duyệt) | Merchant | restaurant | Must |
| UC25 | Xác nhận, từ chối đơn hàng | Merchant | order, payment | Must |
| UC26 | Cập nhật trạng thái đơn (chuẩn bị, đang giao, đã giao) | Merchant | order | Must |
| UC27 | Đăng ký món tham gia Flash Sale (giá sale, số suất, hạn mức mỗi khách) | Merchant | flashsale | Must |
| UC28 | Xem báo cáo kinh doanh | Merchant | order | Should |
| UC29 | Xem, phản hồi đánh giá của quán | Merchant | restaurant | Could |
| UC30 | Quản lý người dùng (khóa/mở khóa) | Admin | identity | Must |
| UC31 | Duyệt nhà hàng (xem giấy tờ cơ sở) | Admin | restaurant | Must |
| UC32 | Kiểm duyệt món ăn (duyệt, từ chối, gỡ món vi phạm) | Admin | restaurant | Must |
| UC33 | Quản lý danh mục loại hình quán | Admin | restaurant | Could |
| UC34 | Quản lý phiên Flash Sale (khung giờ) | Admin | flashsale | Must |
| UC35 | Duyệt món tham gia Flash Sale (kèm từ chối đăng ký, gỡ món khỏi phiên) | Admin | flashsale | Must |
| UC36 | Ẩn đánh giá vi phạm | Admin | restaurant | Could |
| UC37 | Giám sát đơn hàng toàn hệ thống | Admin | order | Should |
| UC38 | Xem dashboard thống kê | Admin | order, flashsale | Should |
| UC39 | Tự động mở/đóng phiên Flash Sale | Scheduler | flashsale | Must |
| UC40 | Tự động hủy đơn quá hạn (chưa thanh toán, quán chưa xác nhận), hoàn kho, hoàn tiền | Scheduler | order, flashsale, payment | Must |
| UC41 | Xử lý kết quả thanh toán (IPN) | VNPay | payment | Must |
| UC42 | Gửi email thông báo | Email (SMTP) | notification | Should |

**Quy tắc nghiệp vụ đã chốt** (dùng khi đặc tả kịch bản use case)

- **Đăng nhập (UC08):** đăng xuất thu hồi token bằng Redis blacklist; Gateway từ chối token đã thu hồi. Access token 15 phút, refresh token 7 ngày. Đăng nhập Google (OAuth2, Could) là phần mở rộng của UC08, vẽ bằng quan hệ «extend», không tính thành use case riêng.
- **Đăng ký tài khoản (UC06, UC07):** tài khoản tạo ở trạng thái `ACTIVE` ngay; xác thực email (use case con dùng chung C01) làm ở tuần 7 nếu còn thời gian. Đăng ký đối tác do frontend điều phối hai bước: tạo tài khoản Merchant ở identity-service trước, rồi nộp hồ sơ quán và giấy tờ ở restaurant-service; bước hai lỗi thì Merchant đăng nhập và nộp lại. Tuần 3 chỉ làm phần tài khoản.
- **Khóa tài khoản (UC30):** thu hồi ngay mọi token đang dùng (Redis `auth:user-revoked:{userId}`; Gateway từ chối token cấp trước thời điểm khóa).
- **Tài khoản Admin (UC08, UC09, UC10):** tài khoản Admin được tạo sẵn bằng dữ liệu khởi tạo, không đăng ký qua giao diện và không có Quên mật khẩu. Admin đổi được mật khẩu khi đã đăng nhập (UC10); nếu quên thì người vận hành hệ thống đặt lại trực tiếp, ngoài phạm vi chức năng.
- **Giỏ hàng (UC13, UC14):**
  - Giỏ hàng và đơn hàng chỉ chứa món của một nhà hàng. Khi khách thêm món của quán khác, hệ thống hỏi có xóa giỏ hiện tại không.
  - Mỗi món trong giỏ có thể kèm ghi chú tự do (ví dụ "ít đá", "không hành"); ghi chú không làm thay đổi giá. Cùng món, cùng ghi chú thì tăng số lượng; khác ghi chú thì thành dòng riêng.
  - Ghi chú được lưu vào từng dòng món của đơn và hiển thị cho quán khi xác nhận đơn.
  - Giỏ hàng lưu trong Redis theo mã khách, tự xóa sau 24 giờ không thao tác. Guest bấm "Thêm vào giỏ" thì hệ thống yêu cầu đăng nhập.
  - Khi đặt hàng, hệ thống kiểm tra lại quán còn mở, món còn bán và giá hiện tại; nếu có thay đổi thì báo khách trước khi tạo đơn.
- **Phí giao hàng:** do quán đặt một mức cố định (mặc định 0) vì quán tự giao; đơn Flash Sale tính phí giao như đơn thường.
- **Thanh toán và xác nhận (UC14, UC15, UC25):**
  - VNPay: khách thanh toán trước → quán xác nhận hoặc từ chối → quán từ chối thì hệ thống tự hoàn tiền.
  - COD: quán xác nhận → chuẩn bị → giao → thu tiền khi giao; thanh toán ghi nhận hoàn tất khi đơn chuyển sang "đã giao".
- **Thời hạn (UC40):** đơn VNPay chưa thanh toán sau **X = 10 phút** thì hủy; đơn chưa được quán xác nhận sau **Y = 7 phút** thì hủy, nếu đã trả VNPay thì hoàn tiền; lượt giữ suất Flash Sale hết hạn sau **H = 5 phút** thì hoàn kho. Nằm trong cấu hình, đổi được.
- **Hủy đơn (UC17):** khách chỉ được hủy khi quán chưa xác nhận; đơn đã trả VNPay được hoàn tiền toàn bộ.
- **Flash Sale (UC16, UC27, UC35, UC40):**
  - Chỉ thanh toán VNPay trong thời hạn giữ chỗ H; đơn Flash Sale tạo riêng, không đi qua giỏ hàng, tạo bất đồng bộ qua Kafka, **chỉ chứa một món**; quá hạn thì hoàn kho.
  - **Hạn mức mua:** mỗi khách tối đa một lượt giữ cho mỗi món; mỗi lượt gồm `quantity` suất, không vượt hạn mức `max_per_customer` của món (quán đặt khi đăng ký, mặc định 1, tối đa 99, không vượt tổng số suất).
  - Chỉ món đã được duyệt mới đăng ký Flash Sale được; các phiên không chồng khung giờ.
  - Admin gỡ món đã duyệt khỏi phiên (UC35.3, lý do bắt buộc): chặn lượt giữ mới, lượt đã giữ trước đó vẫn hợp lệ.
- **Kiểm duyệt món (UC24, UC32):**
  - Món mới chỉ hiển thị cho khách khi Admin đã duyệt. Merchant nhập thông tin, mô tả, ảnh; giấy tờ của món là tùy chọn (ví dụ giấy nguồn gốc nguyên liệu), vì an toàn thực phẩm đã được bảo đảm bằng giấy chứng nhận của cơ sở. Admin xem rồi duyệt, hoặc từ chối kèm lý do.
  - Sửa tên, mô tả, ảnh hoặc giấy tờ → món về trạng thái "chờ duyệt" và tạm ẩn. Đổi giá hoặc bật/tắt còn món → không cần duyệt lại.
  - Admin được gỡ món đã duyệt nếu phát hiện vi phạm; món bị gỡ là trạng thái cuối (muốn bán lại phải tạo món mới).
- **Đối tác (UC07, UC22, UC31):** Guest đăng ký đối tác tạo tài khoản Merchant, kèm khai báo thông tin nhà hàng và tải lên giấy tờ cơ sở (giấy phép kinh doanh, giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm); hồ sơ quán ở trạng thái chờ duyệt, Admin xem giấy tờ khi duyệt. Merchant cập nhật được giấy tờ cơ sở trong UC22; giấy tờ mới được Admin xem lại, trong lúc chờ quán vẫn hoạt động. Merchant đăng nhập được nhưng chỉ xem trạng thái hồ sơ; quản lý quán và thực đơn sau khi Admin duyệt. Mỗi Merchant sở hữu đúng một nhà hàng.
- **Loại hình quán (UC02, UC07, UC22, UC33):** danh sách cố định nạp sẵn gồm 12 loại: Cơm; Bún, phở, miến; Bánh mì, xôi; Đồ ăn vặt; Trà sữa, đồ uống; Cà phê; Lẩu, nướng; Gà rán, đồ ăn nhanh; Pizza, món Âu; Món chay; Bánh ngọt, tráng miệng; Hải sản. Mỗi loại có tên, biểu tượng, thứ tự hiển thị. Quán chọn 1–2 loại hình; loại hình dùng cho ô danh mục ở trang chủ và bộ lọc tìm kiếm. Món cụ thể tìm bằng từ khóa tên món. Khi chưa làm UC33 (Could), muốn đổi danh sách thì thêm migration.
- **Đánh giá (UC04, UC20):** chỉ đánh giá được đơn đã hoàn tất, mỗi đơn một lần; chấm sao từng món trong đơn kèm nhận xét chung; điểm nhà hàng là trung bình điểm các món. Lọc theo điểm đánh giá (UC02) chỉ có khi đã làm phần đánh giá.

## 5. Kiến trúc và danh sách service

Hệ thống gồm 9 service: 3 service hạ tầng (Gateway, Discovery, Config) và 6 service nghiệp vụ, mỗi service nghiệp vụ sở hữu database riêng.

<!-- diagram:architecture -->
```mermaid
flowchart TB
    FE["React Web App · Nginx<br/>Khách · Nhà hàng · Admin"]
    GW["API Gateway<br/>JWT · Header định danh · Rate limit"]
    DS["Discovery Server<br/>Eureka"]
    CS["Config Server<br/>Spring Cloud Config"]
    FE -->|HTTPS · WebSocket| GW
    subgraph BIZ["Service nghiệp vụ · mỗi service một database riêng"]
        ID["identity-service<br/>Tài khoản · JWT · Phân quyền · Địa chỉ<br/>PostgreSQL + Redis"]
        RS["restaurant-service<br/>Nhà hàng · Thực đơn · Tìm kiếm<br/>Duyệt món · Đánh giá<br/>PostgreSQL + Redis"]
        OR["order-service<br/>Giỏ hàng · Đơn hàng · Saga · State machine<br/>PostgreSQL + Redis"]
        FS["flashsale-service<br/>Phiên sale · Suất bán · Trừ kho nguyên tử<br/>Redis + PostgreSQL"]
        K[["Apache Kafka<br/>order · payment · flashsale · user · restaurant events"]]
        PM["payment-service<br/>COD · VNPay sandbox · Idempotency · Hoàn tiền<br/>PostgreSQL"]
        NT["notification-service<br/>Email · WebSocket · Đẩy trạng thái đơn<br/>PostgreSQL"]
        ID --- K
        RS --- K
        OR --- K
        FS --- K
        K --- PM
        K --- NT
    end
    GW -->|REST, định tuyến qua Eureka| BIZ
    DS -.->|đăng ký, tra cứu| BIZ
    CS -.->|nạp cấu hình| BIZ
    PM <-->|thanh toán, IPN, hoàn tiền| VNPAY(["VNPay Sandbox (ngoài)"])
    NT -->|gửi email| SMTP(["Email SMTP (ngoài)"])
```
<!-- /diagram:architecture -->

Client chỉ nói chuyện với Gateway; Flash Sale là trọng tâm kỹ thuật, hấp thụ tải đột biến bằng Redis rồi chuyển đơn sang Order Service qua sự kiện Kafka.

| # | Service | Trách nhiệm chính | Pattern áp dụng | Lưu trữ |
| --- | --- | --- | --- | --- |
| 1 | api-gateway | Cổng vào duy nhất: định tuyến, xác thực JWT, kiểm tra token bị thu hồi, truyền header định danh (X-User-Id, X-User-Roles), giới hạn tần suất | API Gateway, Gateway Offloading, Identity Propagation, Rate Limiting | Redis |
| 2 | discovery-server | Đăng ký và tra cứu địa chỉ các service | Service Registry, Client-side Discovery | Bộ nhớ trong |
| 3 | config-server | Cấu hình tập trung cho mọi service | Externalized Configuration | Git hoặc file cấu hình |
| 4 | identity-service | Tài khoản, đăng nhập, quên mật khẩu, phân quyền, hồ sơ, địa chỉ, thu hồi token khi đăng xuất hoặc bị khóa | Access Token (JWT), Token Blacklist, Database per Service | PostgreSQL (`identity_db`), Redis |
| 5 | restaurant-service | Nhà hàng, danh mục loại hình, món ăn, tìm kiếm/lọc, kiểm duyệt nhà hàng và món (giấy tờ cơ sở, giấy tờ món), đánh giá | Cache-Aside, Database per Service | PostgreSQL (`restaurant_db`), Redis, file ảnh và giấy tờ (Docker volume) |
| 6 | order-service | Giỏ hàng (một quán mỗi giỏ, ghi chú từng món), đặt hàng, vòng đời đơn | Saga (Choreography), Transactional Outbox, State, Circuit Breaker, Bulkhead | PostgreSQL (`order_db`), Redis |
| 7 | payment-service | Thanh toán COD/VNPay (VNPay trả trước), hoàn tiền khi hủy hoặc quán từ chối | Saga participant, Idempotent Consumer, Adapter, Strategy | PostgreSQL (`payment_db`) |
| 8 | flashsale-service | Phiên Flash Sale, suất bán, hạn mức mỗi khách, xử lý mua tải cao | Atomic Reservation (Redis Lua), Queue-Based Load Leveling, Rate Limiting, Cache Pre-warming, Compensating Transaction, Bulkhead | Redis, PostgreSQL (`flashsale_db`) |
| 9 | notification-service | Email và thông báo real-time | Publish–Subscribe, Observer (WebSocket), Strategy (kênh gửi) | PostgreSQL (`notification_db`) |

Pattern áp dụng chung cho mọi service: Database per Service, Event-Driven Architecture, Circuit Breaker + Retry + Timeout + Bulkhead (Resilience4j) cho lời gọi Feign, Health Check API (Actuator), Distributed Tracing, Global Exception Handler.

## 6. Giao tiếp giữa các service

REST đồng bộ chỉ dùng khi cần câu trả lời ngay (đọc dữ liệu, kiểm tra hợp lệ); mọi thay đổi trạng thái liên service đi qua sự kiện Kafka.

**Gọi đồng bộ (REST/OpenFeign)**

| Từ | Đến | Mục đích |
| --- | --- | --- |
| api-gateway | Tất cả service nghiệp vụ | Định tuyến request từ client (qua Eureka) |
| order-service | restaurant-service | Kiểm tra món (đã duyệt, còn món), giá, trạng thái mở cửa khi đặt hàng |
| order-service | identity-service | Lấy địa chỉ giao hàng của khách |
| flashsale-service | restaurant-service | Lấy thông tin món (đã duyệt) khi nhà hàng đăng ký Flash Sale |

**Sự kiện bất đồng bộ (Kafka topic)**

| Topic | Service phát | Service nhận | Sự kiện tiêu biểu |
| --- | --- | --- | --- |
| order-events | order | payment, flashsale, restaurant, notification | OrderCreated, OrderConfirmed, OrderDelivering, OrderCompleted, OrderCancelled (kèm lý do: khách hủy, quán từ chối, quá hạn) |
| payment-events | payment | order, notification | PaymentCompleted, PaymentFailed, PaymentRefunded |
| flashsale-events | flashsale | order, notification | FlashSaleReserved, FlashSaleSessionStarted |
| user-events | identity | notification | UserRegistered, PasswordResetRequested |
| restaurant-events | restaurant | notification | RestaurantApproved, DishApproved, DishRejected |

restaurant-service nhận `OrderCompleted` để biết đơn nào được phép đánh giá; payment-service nhận `OrderCancelled` để hoàn tiền nếu đơn đã trả VNPay. Sự kiện `DishRemoved` (restaurant → flashsale, tự gỡ món khỏi phiên khi món bị gỡ toàn nền tảng) chưa có trong danh sách, là mục Could. Sự kiện nào ghi vào bảng nào: `docs/thiet-ke-csdl.md` mục 4.5.

**Các luồng nghiệp vụ chính** (sequence diagram chi tiết làm sát tuần cần dùng)

1. Đăng ký, đăng nhập, đăng xuất thu hồi token, quên mật khẩu và xác thực JWT qua Gateway
2. Đăng ký đối tác và kiểm duyệt: Admin duyệt nhà hàng (xem giấy tờ cơ sở); Merchant gửi món (giấy tờ của món tùy chọn), Admin duyệt món
3. Đặt hàng COD: đặt → quán xác nhận → chuẩn bị → nhà hàng tự giao → hoàn tất, thu tiền khi giao
4. Đặt hàng VNPay theo Saga: đặt → thanh toán trước → quán xác nhận → chuẩn bị → tự giao → hoàn tất; thanh toán thất bại hoặc quá hạn → hủy đơn
5. Mua Flash Sale: rate limit → Lua script kiểm tra món còn bán, hạn mức, tồn kho và trừ kho Redis → sự kiện Kafka → tạo đơn bất đồng bộ → thanh toán VNPay trong thời hạn giữ chỗ → quá hạn thì hoàn kho; Admin gỡ món khỏi phiên giữa chừng thì chặn lượt giữ mới
6. Hủy đơn và hoàn tiền (giao dịch bù trừ): khách hủy trước khi quán xác nhận, quán từ chối, hoặc quá hạn xác nhận

## 7. Thời gian biểu 12 tuần

12 tuần chia thành 6 giai đoạn: luồng đặt hàng hoàn chỉnh phải xong ở tuần 7, Flash Sale làm trọn tuần 8–9, tuần 10–11 vừa kiểm thử vừa là vùng đệm.

<!-- diagram:roadmap -->
| Giai đoạn | Tuần | Mốc báo cáo kết thúc giai đoạn |
| --- | --- | --- |
| GĐ1 · Phân tích, thiết kế | T1–T2 | M1 · Duyệt thiết kế (cuối T2) |
| GĐ2 · Nền tảng hệ thống | T3–T4 | M2 · Demo nền tảng (cuối T4) |
| GĐ3 · Luồng đặt hàng | T5–T7 | M3 · Báo cáo giữa kỳ (cuối T7) |
| GĐ4 · Flash Sale | T8–T9 | M4 · Demo Flash Sale (cuối T9) |
| GĐ5 · Kiểm thử, hoàn thiện | T10–T11 | M5 · Code freeze (cuối T11) |
| GĐ6 · Báo cáo, bảo vệ | T12 | M6 · Nộp báo cáo, bảo vệ (T12) |
<!-- /diagram:roadmap -->

Mỗi giai đoạn kết thúc bằng một mốc báo cáo với GVHD; M3 (giữa kỳ) là mốc quan trọng nhất vì nếu trễ sẽ lấn vào thời gian làm Flash Sale.

| Tuần | Trọng tâm | Công việc chính | Sản phẩm bàn giao | Trạng thái |
| --- | --- | --- | --- | --- |
| T1 | Khảo sát, phân tích yêu cầu | Tham khảo các app giao đồ ăn phổ biến; chốt tác nhân, 42 use case, quy tắc nghiệp vụ và thời hạn X/Y/H; yêu cầu chức năng và phi chức năng; chốt phạm vi MoSCoW; vẽ Use Case Diagram tổng quát và phân rã | Đặc tả yêu cầu (SRS rút gọn), Use Case Diagram | **Gần xong**: use case, quy tắc, biểu đồ đã xong; còn đặc tả kịch bản chi tiết từng use case (làm sát tuần cần dùng) và xuất lại PDF biểu đồ |
| T2 | Thiết kế kiến trúc, dữ liệu | Phân rã service theo nghiệp vụ; sơ đồ kiến trúc; ERD từng service; thiết kế API chính (OpenAPI); sequence diagram luồng đặt hàng, kiểm duyệt món và Flash Sale; danh sách Kafka topic; wireframe Figma | Tài liệu thiết kế, ERD, API spec, wireframe | **Đang làm**: kiến trúc và ERD/CSDL **xong** (SQL đã chạy thử); còn OpenAPI, sequence diagram, Kafka topic chi tiết, wireframe: làm sát tuần cần dùng |
| T3 | Hạ tầng + Identity Service | Repo Maven multi-module; Docker Compose (PostgreSQL, Redis, Kafka KRaft, Kafka UI, mạng nội bộ); Discovery, API Gateway (truyền header định danh); đăng ký khách hàng, đăng ký đối tác (tài khoản chờ duyệt, tuần này chỉ phần tài khoản), đăng nhập, JWT, refresh token, phân quyền, đăng xuất thu hồi token; khởi tạo React + Tailwind, trang đăng nhập/đăng ký. Làm theo Spec Kit: `001-nen-tang-he-thong` → `002-tai-khoan` → `003-giao-dien-xac-thuc`. Config Server (Should) làm cuối tuần hoặc dời sau | `docker compose up` chạy toàn bộ hạ tầng; đăng nhập qua Gateway | **Xong (trừ Config Server)**: `001-nen-tang-he-thong` xong (2026-11-07), `002-tai-khoan` xong (2026-11-18), `003-giao-dien-xac-thuc` xong (2026-11-19: 7 user story, 270 test logic xanh, SC-001 35,97 giây tham khảo, SC-002 tối đa 1,65 giây một lần đo mỗi vai trò; đã rà soát cuối). Config Server (Should) chưa làm |
| T4 | Restaurant Service | CRUD nhà hàng, danh mục, món; nạp sẵn danh sách loại hình quán; upload ảnh, giấy tờ cơ sở và giấy tờ của món (tùy chọn); Admin duyệt nhà hàng và món; trạng thái hoạt động của quán; tìm kiếm, lọc; cache thực đơn bằng Redis; FE trang chủ, danh sách, chi tiết, quản lý thực đơn, màn hình duyệt của Admin | Demo nhà hàng gửi món → Admin duyệt → khách xem, tìm kiếm, lọc | Chưa bắt đầu |
| T5 | Giỏ hàng + Order Service | Giỏ hàng (Redis, một quán mỗi giỏ, ghi chú từng món); đặt hàng COD, kiểm tra món/giá qua Feign; state machine trạng thái đơn; nhà hàng xác nhận/từ chối; Circuit Breaker, Bulkhead; FE giỏ hàng, checkout, lịch sử đơn | Demo đặt đơn COD end-to-end | Chưa bắt đầu |
| T6 | Payment Service + Saga | VNPay sandbox trả trước (tạo URL, xử lý IPN/return); sự kiện Kafka order/payment; Saga choreography: quán từ chối hoặc khách hủy → hoàn tiền; idempotency cho callback; Transactional Outbox (Should) | Demo thanh toán thành công/thất bại, quán từ chối → hoàn tiền, trạng thái đơn đúng | Chưa bắt đầu |
| T7 | Notification + hoàn thiện luồng đơn | Nhà hàng cập nhật trạng thái chuẩn bị → đang giao → đã giao; Scheduler hủy đơn quá hạn thanh toán/xác nhận; Notification nhận sự kiện → email + WebSocket; xác thực email và quên mật khẩu qua email (Should); FE theo dõi đơn real-time; Admin quản lý người dùng, giám sát đơn; bổ sung Transactional Outbox nếu tuần 6 chưa kịp | Báo cáo giữa kỳ: luồng đặt → thanh toán → xác nhận → giao → hoàn tất | Chưa bắt đầu |
| T8 | Flash Sale (1): quản lý chiến dịch | Admin tạo phiên theo khung giờ (không chồng nhau); nhà hàng đăng ký món đã duyệt (giá sale, số suất, hạn mức mỗi khách); Admin duyệt, từ chối hoặc gỡ món khỏi phiên; Scheduler tự mở/đóng phiên; nạp sẵn tồn kho vào Redis; FE trang Flash Sale có đếm ngược | Demo tạo và tự động mở phiên Flash Sale | Chưa bắt đầu |
| T9 | Flash Sale (2): xử lý tải cao | Trừ kho nguyên tử bằng Redis Lua (kiểm tra món còn bán, hạn mức mỗi khách, tồn kho); rate limit tại Gateway; đẩy yêu cầu hợp lệ vào Kafka để tạo đơn bất đồng bộ; thanh toán VNPay trong thời hạn giữ chỗ, quá hạn hoàn kho; đối soát Redis ↔ DB | Demo mua Flash Sale không bán vượt số suất | Chưa bắt đầu |
| T10 | Kiểm thử, tính năng còn lại | Load test Flash Sale bằng k6/JMeter (throughput, độ trễ, kiểm chứng tồn kho); tối ưu composite/covering index, cache, connection pool; unit test + integration test (Testcontainers); dashboard thống kê; đánh giá nhà hàng/món ăn (Should); (Could) Prometheus + Grafana theo dõi load test | Báo cáo kết quả load test; bộ test tự động | Chưa bắt đầu |
| T11 | Ổn định, hoàn thiện | Distributed tracing, health check; rà soát bảo mật (phân quyền endpoint, validate, CORS, kiểm tra file upload); sửa lỗi, hoàn thiện UI; Swagger tập trung; đóng gói frontend vào Nginx; dữ liệu mẫu | Code freeze cuối tuần; bản demo ổn định | Chưa bắt đầu |
| T12 | Báo cáo, bảo vệ | Hoàn thiện quyển báo cáo; slide; kịch bản demo (ưu tiên Flash Sale + load test); quay video demo dự phòng; tổng duyệt | Nộp báo cáo, slide, mã nguồn; bảo vệ | Chưa bắt đầu |

Cột Trạng thái nên cập nhật mỗi tuần trước buổi gặp GVHD (Chưa bắt đầu / Đang làm / Hoàn thành / Trễ hạn). Sau tuần 3, đánh giá có giữ Spec Kit không (tiêu chí trong hướng dẫn Spec Kit).

## 8. Mốc báo cáo với giảng viên hướng dẫn

Có 6 mốc báo cáo, từ mốc M2 trở đi mỗi mốc đều có demo chạy được thay vì chỉ slide.

| Mốc | Thời điểm | Nội dung trình bày | Minh chứng nộp |
| --- | --- | --- | --- |
| M1 – Duyệt thiết kế | Cuối tuần 2 | Phạm vi MoSCoW, tác nhân, use case, quy tắc nghiệp vụ, kiến trúc, ERD, API chính | SRS rút gọn, tài liệu thiết kế, wireframe |
| M2 – Demo nền tảng | Cuối tuần 4 | Hạ tầng chạy bằng Docker Compose, đăng nhập qua Gateway, quản lý thực đơn và kiểm duyệt món | Demo trực tiếp, link repository |
| M3 – Báo cáo giữa kỳ | Cuối tuần 7 | Luồng đặt hàng end-to-end: đặt → thanh toán → xác nhận → giao → hoàn tất; quán từ chối → hoàn tiền; cập nhật real-time | Demo + báo cáo giữa kỳ |
| M4 – Demo Flash Sale | Cuối tuần 9 | Mở phiên tự động, trừ kho nguyên tử, hạn mức mua mỗi khách, gỡ món khỏi phiên, hoàn kho khi quá hạn | Demo + sequence diagram Flash Sale |
| M5 – Code freeze | Cuối tuần 11 | Kết quả load test, bộ test tự động, tracing | Báo cáo kiểm thử, biểu đồ hiệu năng |
| M6 – Nộp và bảo vệ | Tuần 12 | Bảo vệ đồ án | Quyển báo cáo, slide, mã nguồn, video demo |

Mẫu báo cáo tiến độ gửi thầy cô mỗi tuần:

```text
BÁO CÁO TIẾN ĐỘ – TUẦN X
1. Đã hoàn thành: ...
2. Chưa hoàn thành và lý do: ...
3. Kế hoạch tuần tới: ...
4. Khó khăn / cần thầy cô góp ý: ...
5. Minh chứng: link commit, video demo, ảnh chụp màn hình
```

## 9. Rủi ro và phương án xử lý

Rủi ro lớn nhất là trễ tiến độ do độ phức tạp của microservices; tuần 10–11 được giữ làm vùng đệm.

| Rủi ro | Ảnh hưởng | Phương án |
| --- | --- | --- |
| Microservices phức tạp, một người làm khó kịp | Trễ tiến độ | Giới hạn 6 service nghiệp vụ; dùng chung một khung project; xong hết Must rồi mới làm Should/Could |
| Tuần 4 quá tải (thêm kiểm duyệt nhà hàng và món, upload giấy tờ) | Trễ M2, kéo trễ tuần 5 | Giấy tờ chỉ cần upload và hiển thị cho Admin xem, không xử lý nội dung; tạo sẵn dữ liệu mẫu món đã duyệt để tuần 5 không bị chặn |
| Máy cá nhân không đủ RAM chạy mọi container | Không chạy được demo | Một PostgreSQL nhiều database; giới hạn heap JVM từng service; chỉ bật service cần thiết khi dev; Kafka KRaft bỏ Zookeeper; không dùng Elasticsearch/ELK |
| Kafka và Saga khó debug | Tốn thời gian sửa lỗi | Kafka UI, correlation ID trong log, tracing bằng Zipkin |
| VNPay sandbox lỗi hoặc thay đổi (kể cả API hoàn tiền) | Không demo được thanh toán, hoàn tiền | Adapter + Mock Payment bật bằng cấu hình |
| Lỗi tồn kho Flash Sale (oversell, lệch Redis–DB) | Sai nghiệp vụ cốt lõi | Lua script nguyên tử, ràng buộc CHECK ở PostgreSQL làm lớp chặn thứ hai, job đối soát, test đồng thời bằng k6 ngay tuần 9 |
| Trễ mốc giữa kỳ | Thiếu thời gian cho Flash Sale | Dùng vùng đệm tuần 10–11; cắt các hạng mục Could |
| Spring Boot 4 còn mới, thư viện đi kèm có thể lệch phiên bản; Claude Code sinh code lệch thiết kế | Mất thời gian sửa lỗi build, lệch data model | Tra tài liệu chính thức trước khi chốt phiên bản; dùng Spec Kit để duyệt spec/plan/tasks trước khi code; bước plan phải khớp file SQL, `ddl-auto=validate` bắt lỗi lệch bảng |

## 10. Gợi ý cấu trúc quyển báo cáo

Nên viết song song với tiến độ: mỗi tuần ghi thiết kế và quyết định vào chương tương ứng, để tuần 12 chỉ còn chỉnh sửa.

1. Chương 1 – Tổng quan đề tài: bối cảnh, mục tiêu, phạm vi
2. Chương 2 – Cơ sở lý thuyết và công nghệ: microservices, các pattern, Spring Cloud, Kafka, Redis, bài toán Flash Sale
3. Chương 3 – Phân tích và thiết kế: tác nhân, use case, kiến trúc, CSDL, API, sequence diagram
4. Chương 4 – Cài đặt và triển khai: cấu trúc mã nguồn, giao diện, Docker Compose
5. Chương 5 – Kiểm thử và đánh giá: unit/integration test, kết quả load test Flash Sale
6. Chương 6 – Kết luận và hướng phát triển
