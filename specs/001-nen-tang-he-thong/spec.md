# Feature Specification: Nền tảng hệ thống

**Feature Branch**: `001-nen-tang-he-thong`

**Created**: 2026-10-28

**Status**: Draft

**Input**: User description: "tính năng 001-nen-tang-he-thong" (nội dung lấy từ `docs/huong-dan-spec-kit-claude-code.md` mục 5 và 7)

## Clarifications

### Session 2026-10-28

- Q: Tính năng 001 chỉ tạo `discovery-server`, `api-gateway` và dự án cha, hay tạo luôn khung rỗng cho cả 9 service? → A: Chỉ `discovery-server`, `api-gateway` và dự án cha; dự án cha giữ cấu hình chung để service sau chỉ cần thêm module và khai báo.
- Q: identity-service ký JWT và API Gateway kiểm tra JWT bằng khóa bí mật dùng chung hay bằng cặp khóa? → A: Cặp khóa bất đối xứng; identity giữ khóa bí mật để ký, Gateway chỉ giữ khóa công khai (qua biến môi trường hoặc file mount).
- Q: Giới hạn tần suất mặc định của cổng là bao nhiêu? → A: 10 yêu cầu/giây, tối đa dồn 20, cho mỗi người dùng (hoặc mỗi địa chỉ khi chưa đăng nhập).
- Q: Giới hạn kích thước nội dung yêu cầu cho các route thường là bao nhiêu? → A: 1 MB; route upload giấy tờ có giới hạn riêng tối thiểu 10 MB; giới hạn cấu hình theo từng route.
- Yêu cầu do sinh viên nêu trực tiếp trong lệnh clarify (không phải câu hỏi lựa chọn): (1) giới hạn kích thước theo route; (2) route công khai gồm callback IPN và trang trả về của VNPay, giới hạn tần suất theo địa chỉ không được chặn nhầm VNPay; (3) chặn truy cập từ ngoài vào đường quản trị nội bộ, chỉ đường kiểm tra sức khỏe cần thiết là công khai; (4) cổng chuyển tiếp WebSocket (STOMP) kèm xác thực lúc bắt tay, phần thông báo làm ở tính năng sau.
- Q: Khi bộ nhớ đệm không truy cập được, cổng xử lý yêu cầu cần đăng nhập thế nào? → A: Từ chối bằng 503, kèm log cảnh báo; route công khai không bị ảnh hưởng.
- Q: Header `X-User-Roles` biểu diễn danh sách vai trò theo định dạng nào? → A: Mã vai trò viết hoa, cách nhau bằng dấu phẩy, không khoảng trắng, không tiền tố (ví dụ `CUSTOMER,MERCHANT`); mã hợp lệ là `CUSTOMER`, `MERCHANT`, `ADMIN`.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Dựng toàn bộ hạ tầng bằng một lệnh (Priority: P1)

Là nhà phát triển, tôi chạy một lệnh duy nhất trên máy cá nhân (Windows + Docker Desktop) để dựng toàn bộ hạ tầng dùng chung: cơ sở dữ liệu cho các service nghiệp vụ, bộ nhớ đệm, hàng đợi sự kiện, công cụ quan sát sự kiện và máy chủ đăng ký dịch vụ. Cổng vào duy nhất (`api-gateway`) có hai chế độ: khi phát triển nó chạy từ máy tôi (`mvnw` hoặc IDE) nên lệnh mặc định **không** dựng nó; khi demo hoặc kiểm thử tích hợp tôi thêm profile `gateway` để dựng nó trong container. Nhờ vậy các tính năng sau (tài khoản, thực đơn, đơn hàng, Flash Sale) có sẵn nền để chạy mà không phải cài đặt thủ công từng thành phần.

**Why this priority**: Mọi tính năng sau đều phụ thuộc vào nền này; không có hạ tầng chạy được thì không thể làm hay kiểm thử gì khác.

**Independent Test**: Trên máy sạch (chưa có dữ liệu cũ), chạy lệnh dựng hạ tầng, đợi tới khi mọi thành phần báo khỏe, rồi kiểm tra từng thành phần truy cập được. Giá trị mang lại: môi trường làm việc sẵn sàng.

**Acceptance Scenarios**:

1. **Given** máy chưa có container của dự án, **When** nhà phát triển chạy lệnh dựng hạ tầng, **Then** tất cả thành phần hạ tầng khởi động và báo trạng thái khỏe trong thời gian chấp nhận được.
2. **Given** hạ tầng vừa dựng lần đầu, **When** kiểm tra cơ sở dữ liệu, **Then** có đủ 6 database riêng cho 6 service nghiệp vụ, mỗi database chỉ kết nối được bằng tài khoản của chính service đó.
3. **Given** hạ tầng đang chạy, **When** nhà phát triển mở công cụ quan sát sự kiện, **Then** xem được danh sách chủ đề và thông điệp của hàng đợi sự kiện.
4. **Given** hạ tầng đang chạy, **When** nhà phát triển tắt rồi bật lại, **Then** dữ liệu đã có không bị mất, và khi muốn làm lại từ đầu có cách xóa sạch dữ liệu bằng một lệnh.
5. **Given** hạ tầng đang chạy, **When** thử truy cập trực tiếp từ ngoài mạng nội bộ vào cơ sở dữ liệu, bộ nhớ đệm hay hàng đợi sự kiện, **Then** chỉ các cổng đã được quy định cho nhà phát triển mới truy cập được; các service nghiệp vụ sau này không mở cổng ra ngoài.

---

### User Story 2 - Mọi yêu cầu từ ngoài đi qua một cổng duy nhất, tìm service qua đăng ký dịch vụ (Priority: P1)

Là hệ thống, mọi yêu cầu từ bên ngoài chỉ đi vào qua một cổng duy nhất. Cổng này tìm service đích qua máy chủ đăng ký dịch vụ (theo tên service, không theo địa chỉ cố định) và chuyển yêu cầu tới đó. Service phía sau tự đăng ký khi khởi động và biến mất khỏi danh sách khi dừng.

**Why this priority**: Là điều kiện để các service sau này giao tiếp được và để áp dụng xác thực, giới hạn tần suất tập trung.

**Independent Test**: Khởi động một service mẫu hoặc service giả, kiểm tra nó xuất hiện trong máy chủ đăng ký dịch vụ, gọi tới nó qua cổng bằng tiền tố đường dẫn theo tên service và nhận được phản hồi; dừng service rồi gọi lại thì nhận lỗi rõ ràng.

**Acceptance Scenarios**:

1. **Given** một service đã đăng ký, **When** gọi qua cổng theo đường dẫn có tiền tố đúng tên service, **Then** yêu cầu tới đúng service và phản hồi trả về nguyên vẹn.
2. **Given** service đích không có trong danh sách đăng ký, **When** gọi qua cổng, **Then** cổng trả lỗi theo định dạng lỗi chung, không để lộ chi tiết nội bộ.
3. **Given** một đường dẫn không thuộc service nào, **When** người gọi đã xác thực gọi qua cổng, **Then** trả lỗi "không tìm thấy" (404) theo định dạng lỗi chung; người gọi chưa xác thực nhận 401 (xem hợp đồng HTTP của cổng).
4. **Given** bất kỳ yêu cầu nào đi qua cổng, **When** yêu cầu được chuyển tiếp, **Then** mã truy vết (correlation ID) được gắn vào yêu cầu và phản hồi để lần theo log.

---

### User Story 3 - Cổng xác thực người dùng và chuyển danh tính cho service phía sau (Priority: P1)

Là hệ thống, cổng kiểm tra mã xác thực (JWT) của mỗi yêu cầu cần đăng nhập. Nếu hợp lệ, cổng chuyển danh tính người dùng (mã người dùng, các vai trò) cho service phía sau qua header; service phía sau chỉ tin các header này và không tự giải mã token. Nếu token sai, hết hạn, bị đăng xuất hoặc thuộc tài khoản bị khóa thì cổng từ chối ngay.

**Why this priority**: Đây là quy tắc bảo mật cốt lõi của hệ thống (chỉ Gateway giải mã JWT); các tính năng tài khoản, đơn hàng, Flash Sale đều dựa vào đó.

**Independent Test**: Dùng token tạo thủ công (hoặc bộ giả lập) và đặt sẵn dữ liệu thu hồi trong bộ nhớ đệm; gọi một route được bảo vệ trong các trường hợp token hợp lệ, hết hạn, sai chữ ký, bị đưa vào danh sách đăng xuất, và token cấp trước hoặc đúng thời điểm tài khoản bị khóa. Kiểm tra kết quả và header nhận được ở service giả.

**Acceptance Scenarios**:

1. **Given** token hợp lệ chưa hết hạn và chưa bị thu hồi, **When** gọi route cần đăng nhập, **Then** yêu cầu được chuyển tiếp kèm `X-User-Id` và `X-User-Roles` đúng với nội dung token.
2. **Given** token hết hạn hoặc sai chữ ký hoặc không đúng định dạng, **When** gọi route cần đăng nhập, **Then** cổng trả "chưa xác thực" (401) theo định dạng lỗi chung và không chuyển tiếp.
3. **Given** token đã bị đưa vào danh sách đăng xuất (theo mã định danh token), **When** gọi route cần đăng nhập, **Then** cổng trả 401.
4. **Given** tài khoản đã bị khóa ở thời điểm T, **When** gọi route cần đăng nhập bằng token cấp trước hoặc đúng thời điểm T, **Then** cổng trả 401; token cấp sau T thì không bị chặn bởi lý do này.
5. **Given** yêu cầu từ ngoài tự gắn sẵn header `X-User-Id` hoặc `X-User-Roles` giả, **When** yêu cầu đi qua cổng, **Then** cổng xóa hoặc ghi đè các header đó; service phía sau không bao giờ nhận danh tính do người gọi tự khai.
6. **Given** route công khai (ví dụ xem thực đơn, đăng nhập, đăng ký, callback IPN và trang trả về của VNPay), **When** gọi không kèm token, **Then** yêu cầu vẫn được chuyển tiếp mà không có header danh tính.
7. **Given** route chỉ dành cho một vai trò (ví dụ Admin), **When** người gọi có token hợp lệ nhưng không đủ vai trò, **Then** cổng trả "không đủ quyền" (403).
8. **Given** kết nối WebSocket (STOMP) tới cổng, **When** bắt tay có token hợp lệ, **Then** kết nối được chuyển tiếp tới service đích kèm `X-User-Id` và `X-User-Roles`; **When** bắt tay thiếu token hoặc token không hợp lệ (cùng các điều kiện như yêu cầu thường), **Then** cổng từ chối bắt tay.
9. **Given** yêu cầu từ ngoài tới đường quản trị nội bộ của service (ví dụ actuator), **When** đi qua cổng, **Then** cổng không chuyển tiếp và trả lỗi chuẩn; không có đường quản trị nào công khai.

---

### User Story 4 - Giới hạn tần suất yêu cầu tại cổng (Priority: P2)

Là hệ thống, cổng giới hạn số yêu cầu mỗi người dùng trên mỗi nhóm route (hoặc mỗi địa chỉ trên mỗi nhóm route khi chưa đăng nhập) trong một khoảng thời gian, để bảo vệ các service phía sau khỏi bị quá tải hoặc bị lạm dụng. Giới hạn có thể đặt chặt hơn cho từng nhóm route (ví dụ route mua Flash Sale làm ở tính năng sau).

**Why this priority**: Cần cho Flash Sale về sau, nhưng hệ thống vẫn chạy và xác thực được khi chưa có giới hạn.

**Independent Test**: Gọi liên tục một route vượt ngưỡng cấu hình và kiểm tra các yêu cầu vượt ngưỡng bị từ chối, trong khi người dùng khác vẫn gọi bình thường.

**Acceptance Scenarios**:

1. **Given** một người dùng đã gọi vượt ngưỡng trong khoảng thời gian quy định, **When** gửi thêm yêu cầu, **Then** cổng trả "quá nhiều yêu cầu" (429) theo định dạng lỗi chung.
2. **Given** người dùng A bị giới hạn, **When** người dùng B gọi, **Then** B không bị ảnh hưởng.
3. **Given** hết khoảng thời gian giới hạn, **When** người dùng bị chặn gọi lại, **Then** yêu cầu được chấp nhận trở lại.
4. **Given** có thể đặt ngưỡng khác nhau cho từng nhóm route, **When** thay đổi cấu hình, **Then** không cần sửa mã để đổi ngưỡng.

---

### User Story 5 - Khung dùng chung cho mọi service về sau (Priority: P2)

Là nhà phát triển, tôi có một kho mã duy nhất gồm dự án cha và hai module của tính năng này (`discovery-server`, `api-gateway`). Dự án cha giữ quy ước build chung (phiên bản, plugin). Kho mã có cấu hình mẫu theo biến môi trường, định dạng lỗi chung và kiểm tra sức khỏe. Nhờ vậy, tính năng sau thêm service mới chỉ cần tạo module và khai báo vào dự án cha, không phải dựng lại từ đầu. Không tạo khung rỗng cho 7 service còn lại.

**Why this priority**: Giảm lặp lại cho các tính năng sau, nhưng bản thân nó không cho người dùng cuối giá trị trực tiếp.

**Independent Test**: Build toàn bộ kho mã bằng một lệnh, chạy test của một module riêng lẻ, và kiểm tra các service đã có trả về trạng thái sức khỏe.

**Acceptance Scenarios**:

1. **Given** kho mã vừa lấy về, **When** build bằng một lệnh, **Then** dự án cha cùng `discovery-server` và `api-gateway` build thành công.
2. **Given** một module, **When** chạy test của riêng module đó, **Then** chỉ module đó được kiểm thử.
3. **Given** một service đang chạy, **When** kiểm tra sức khỏe, **Then** nhận được trạng thái đúng.
4. **Given** mật khẩu, khóa bí mật, **When** cần cấu hình, **Then** giá trị đến từ biến môi trường, có giá trị mặc định chỉ dành cho dev, và không có bí mật thật nào trong kho mã.
5. **Given** một service mới ở tính năng sau, **When** tạo module và khai báo vào dự án cha, **Then** module thừa hưởng phiên bản và plugin chung mà không phải khai báo lại.

---

### Edge Cases

- Bộ nhớ đệm (nơi lưu dữ liệu thu hồi token) tạm thời không truy cập được: cổng từ chối yêu cầu cần đăng nhập bằng 503 (đã chốt), không cho qua; route công khai vẫn hoạt động; có log cảnh báo.
- Service đích chậm hoặc không phản hồi: cổng trả lỗi hết thời gian chờ (504) theo định dạng chung, không treo vô hạn.
- Token có vai trò rỗng hoặc nhiều vai trò: header `X-User-Roles` phải biểu diễn đúng một hoặc nhiều vai trò theo một định dạng thống nhất.
- Đồng hồ lệch nhẹ giữa các thành phần khi kiểm tra hạn token và thời điểm khóa tài khoản. Hạn chế đã biết: cổng chấp nhận độ lệch mặc định của Spring Security khi kiểm `exp`; lệch lớn hơn có thể gây 401 sai. Ghi lại, không xử lý thêm ở tính năng này.
- Máy nhà phát triển chạy service từ IDE trên Windows: phải đặt múi giờ UTC (`-Duser.timezone=UTC`) để khỏi lỗi kết nối cơ sở dữ liệu.
- Cổng đã được dùng bởi chương trình khác trên máy nhà phát triển (xung đột cổng, ví dụ container PostgreSQL thử nghiệm cũ `pg-csdl` đang chiếm cổng): tài liệu hướng dẫn phải nói cách xử lý.
- Dựng lại hạ tầng sau khi sửa script khởi tạo database: phải có hướng dẫn xóa dữ liệu cũ vì script khởi tạo chỉ chạy lần đầu.
- Kafka và các thành phần khởi động chậm hơn service phụ thuộc: service chờ hoặc thử lại thay vì thoát.
- Yêu cầu có nội dung vượt giới hạn của route (1 MB với route thường, tối thiểu 10 MB với route upload giấy tờ) hoặc tiêu đề bất thường: cổng từ chối (413 cho nội dung quá lớn) theo định dạng lỗi chung.
- VNPay gọi callback IPN dồn dập từ cùng một địa chỉ: không bị chặn bởi giới hạn tần suất theo địa chỉ.
- Kết nối WebSocket đang mở khi token hết hạn hoặc bị thu hồi: tính năng này chỉ kiểm tra lúc bắt tay; xử lý kết nối đang mở để tính năng thông báo quyết định.

## Requirements *(mandatory)*

### Functional Requirements

**Hạ tầng và môi trường dev**

- **FR-001**: Hệ thống MUST cho phép dựng toàn bộ hạ tầng dùng chung bằng một lệnh duy nhất trên máy cá nhân, và dừng/xóa bằng một lệnh. Có hai chế độ: (a) **mặc định (phát triển)** dựng PostgreSQL, Redis, Kafka, Kafka UI, `discovery-server`, **không gồm `api-gateway`** (gateway chạy từ máy nhà phát triển bằng `mvnw` hoặc IDE); (b) **chế độ `gateway` (demo, kiểm thử tích hợp)** dựng thêm `api-gateway` trong container bằng profile Compose `gateway`.
- **FR-002**: Hạ tầng MUST gồm: một máy chủ cơ sở dữ liệu quan hệ chứa 6 database riêng cho 6 service nghiệp vụ (identity, restaurant, order, payment, flashsale, notification), một bộ nhớ đệm, một hàng đợi sự kiện, một công cụ xem chủ đề và thông điệp của hàng đợi, máy chủ đăng ký dịch vụ và cổng vào duy nhất.
- **FR-003**: Mỗi database MUST chỉ kết nối được bằng tài khoản riêng của service tương ứng; không tài khoản nào truy cập được database của service khác.
- **FR-004**: Các database và tài khoản MUST được tạo tự động khi dựng hạ tầng lần đầu, từ script khởi tạo đã có trong kho mã (`database/postgres-init`).
- **FR-005**: Dữ liệu của cơ sở dữ liệu, bộ nhớ đệm và hàng đợi MUST được giữ lại giữa các lần tắt/bật; MUST có cách xóa sạch để làm lại từ đầu.
- **FR-006**: Mỗi thành phần hạ tầng MUST có kiểm tra sức khỏe; thành phần phụ thuộc MUST chỉ khởi động sau khi thành phần nó cần đã khỏe.
- **FR-007**: Cổng ra ngoài mạng nội bộ MUST chỉ gồm sáu cổng sau, tất cả chỉ bind `127.0.0.1`: API Gateway `8080`, máy chủ đăng ký dịch vụ `8761`, PostgreSQL `5434`, Redis `6380`, Kafka `9094`, công cụ xem hàng đợi (Kafka UI) `8089`. Ở chế độ mặc định (không có `api-gateway` trong Compose) Compose chỉ publish năm cổng, cổng `8080` do gateway chạy trên máy host mở; ở chế độ `gateway` Compose publish đủ sáu cổng. Các cổng này không trùng PostgreSQL cài sẵn (5432), `pg-csdl` (15432) và bộ thí nghiệm cũ (5433, 6379, 9092, 8088). Các service nghiệp vụ MUST NOT mở cổng ra ngoài mạng Docker nội bộ.
- **FR-008**: Mật khẩu, khóa bí mật MUST đến từ biến môi trường; tệp mẫu biến môi trường MUST có trong kho mã, tệp chứa giá trị thật MUST bị loại khỏi Git. **Ngoại lệ đã biết:** sáu mật khẩu dev dạng `<tên>_dev_pwd` nằm trong script khởi tạo database (`database/postgres-init/00-create-databases.sql`), và mật khẩu dev `postgres_dev_pwd` của tài khoản `postgres` làm giá trị mặc định trong `docker-compose.yml` (ghi đè bằng `POSTGRES_PASSWORD` trong `.env`); chúng phải được đổi trước khi demo hoặc triển khai.

**Kho mã và khung chung**

- **FR-009**: Kho mã MUST là một dự án nhiều module gồm dự án cha và đúng hai module `discovery-server`, `api-gateway`. Dự án cha MUST giữ phiên bản và plugin chung để module sau chỉ cần khai báo. Tính năng này MUST NOT tạo khung rỗng cho 7 service còn lại; mỗi service được tạo ở tính năng của nó, với tên đúng danh sách 9 tên cố định (`api-gateway`, `discovery-server`, `config-server`, `identity-service`, `restaurant-service`, `order-service`, `payment-service`, `flashsale-service`, `notification-service`).
- **FR-010**: Build toàn bộ và chạy test từng module MUST thực hiện được bằng một lệnh.
- **FR-011**: Mỗi service đã có MUST cung cấp kiểm tra sức khỏe. Mã truy vết trong log áp dụng cho `api-gateway` ở tính năng này; các service nghiệp vụ về sau thêm mã truy vết khi chúng được tạo.
- **FR-012**: Mọi lỗi do cổng sinh ra MUST theo một định dạng lỗi chung thống nhất (mã lỗi, thông điệp, thời điểm, mã truy vết); định dạng này là tham chiếu cho frontend và các service sau.
- **FR-013**: Các phiên bản công nghệ đã dùng (Java, Spring Boot, Spring Cloud và các thư viện chính) MUST được ghi lại trong kho mã sau khi tra cứu nguồn chính thức.

**Đăng ký dịch vụ và định tuyến**

- **FR-014**: Máy chủ đăng ký dịch vụ MUST cho phép service tự đăng ký lúc khởi động, tự gỡ khi dừng hoặc mất tín hiệu sống, và có giao diện xem danh sách service đang chạy.
- **FR-015**: Cổng MUST tìm service đích qua máy chủ đăng ký dịch vụ theo tên service, và định tuyến theo tiền tố đường dẫn gắn với tên service.
- **FR-016**: Cổng MUST gắn mã truy vết vào mọi yêu cầu và phản hồi.
- **FR-017**: Cổng MUST có thời gian chờ tối đa cho service đích và trả lỗi chuẩn khi quá hạn hoặc khi service đích không khả dụng.
- **FR-018**: Cổng MUST cấu hình được các nguồn gốc (CORS) cho phép gọi từ frontend.
**Xác thực và danh tính**

- **FR-019**: Cổng MUST là thành phần duy nhất giải mã và kiểm tra chữ ký, hạn dùng của JWT; service phía sau MUST NOT giải mã JWT. Cổng MUST kiểm tra chữ ký chỉ bằng khóa công khai của cặp khóa bất đối xứng; khóa bí mật chỉ do identity-service giữ và MUST NOT xuất hiện trong cấu hình của cổng. Khóa công khai MUST đến từ biến môi trường hoặc file mount, không đưa vào Git.
- **FR-020**: Cổng MUST phân biệt route công khai và route cần đăng nhập; danh sách route công khai MUST cấu hình được.
- **FR-021**: Với route cần đăng nhập, cổng MUST từ chối (401) khi token thiếu, sai định dạng, sai chữ ký hoặc hết hạn.
- **FR-022**: Cổng MUST từ chối (401) token có mã định danh nằm trong danh sách đăng xuất, đọc từ khóa `auth:blacklist:{jti}` trong bộ nhớ đệm.
- **FR-023**: Cổng MUST từ chối (401) token được cấp trước hoặc đúng thời điểm ghi tại khóa `auth:user-revoked:{userId}` của chính người dùng đó; hai kiểm tra trên nên gộp thành một lượt đọc để giảm độ trễ.
- **FR-024**: Với yêu cầu hợp lệ, cổng MUST đặt `X-User-Id` và `X-User-Roles` từ nội dung token, trong đó `X-User-Roles` là các mã vai trò viết hoa cách nhau bằng dấu phẩy, không khoảng trắng, không tiền tố (ví dụ `CUSTOMER,MERCHANT`); MUST xóa mọi giá trị hai header này do người gọi tự gửi, kể cả ở route công khai.
- **FR-025**: Cổng MUST hỗ trợ khai báo vai trò được phép cho từng nhóm route và trả 403 khi người gọi không đủ vai trò.
- **FR-026**: Quy ước thời hạn token đã chốt (access token 15 phút, refresh token 7 ngày) là ràng buộc cho identity-service ở tính năng 002 khi cấp token. Cổng chỉ kiểm tra `exp` của access token và không ép hạn tối đa.
- **FR-027**: Khi bộ nhớ đệm không truy cập được, cổng MUST có hành vi đã định sẵn và ghi log cảnh báo (xem Edge Cases).

**Giới hạn tần suất**

- **FR-028**: Cổng MUST giới hạn số yêu cầu theo người dùng (đã đăng nhập) hoặc theo địa chỉ nguồn (chưa đăng nhập), mỗi người dùng hoặc địa chỉ tính riêng trên mỗi nhóm route, trong một khoảng thời gian, trả 429 khi vượt.
- **FR-029**: Ngưỡng giới hạn MUST cấu hình được theo từng nhóm route mà không sửa mã; giá trị mặc định chung là 10 yêu cầu/giây, tối đa dồn 20, áp cho mỗi người dùng trên mỗi nhóm route, ngưỡng riêng cho route mua Flash Sale để tính năng Flash Sale cấu hình sau.
- **FR-030**: Trạng thái đếm giới hạn MUST dùng chung giữa các bản sao của cổng (không tính riêng từng bản).

**Bảo vệ tại cổng**

- **FR-031**: Cổng MUST giới hạn kích thước nội dung yêu cầu theo từng route, cấu hình được không cần sửa mã: mặc định 1 MB; route upload giấy tờ MUST cho tối thiểu 10 MB. Kích thước được đo bằng header `Content-Length`: yêu cầu có `Content-Length` vượt giới hạn MUST bị từ chối (413) theo định dạng lỗi chung trước khi tới service đích. Thân chunked (không có `Content-Length`) nằm ngoài phạm vi của cổng; Nginx ở lớp ngoài giới hạn chúng ở tuần 11 (`client_max_body_size 1m` cho `/api`, `10m` cho đường tải giấy tờ) và mỗi service về sau đặt giới hạn riêng của framework.
- **FR-032**: Danh sách route công khai MUST gồm callback IPN và trang trả về của VNPay (không có token). Giới hạn tần suất theo địa chỉ MUST NOT chặn nhầm các route này: chúng được miễn giới hạn mặc định hoặc có ngưỡng riêng đủ cao, cấu hình được. Tính hợp lệ của callback do payment-service kiểm tra ở tính năng thanh toán.
- **FR-033**: Cổng MUST NOT chuyển tiếp yêu cầu từ ngoài tới đường quản trị nội bộ của service (ví dụ actuator). Không có đường quản trị nào công khai; mọi yêu cầu tới đường này bị từ chối theo định dạng lỗi chung. Cổng cũng áp dụng hướng này cho chính nó (kiểm tra sức khỏe cho Docker chỉ có ở cổng quản trị nội bộ, không publish ra ngoài).
- **FR-034**: Cổng MUST chuyển tiếp được kết nối WebSocket (STOMP) tới service đích và MUST xác thực lúc bắt tay bằng cùng quy tắc như yêu cầu thường (chữ ký, hạn dùng, danh sách đăng xuất, thu hồi theo người dùng, gắn `X-User-Id` và `X-User-Roles`). Chỉ phần chuyển tiếp và xác thực thuộc tính năng này; nội dung thông báo làm ở tính năng sau.

### Key Entities *(include if feature involves data)*

- **Service đã đăng ký**: một service đang chạy, gồm tên, địa chỉ, trạng thái sống; do máy chủ đăng ký dịch vụ quản lý.
- **Route**: ánh xạ từ tiền tố đường dẫn tới tên service; gồm cờ công khai/cần đăng nhập, danh sách vai trò được phép, ngưỡng giới hạn tần suất.
- **Danh tính người dùng chuyển tiếp**: mã người dùng và danh sách vai trò, rút ra từ token và đặt vào header; không được lưu thêm ở đâu.
- **Dấu thu hồi token**: hai loại — theo mã token (`auth:blacklist:{jti}`, hết hạn cùng token) và theo người dùng (`auth:user-revoked:{userId}`, ghi thời điểm khóa); do identity-service ghi ở tính năng sau, cổng chỉ đọc.
- **Bộ đếm giới hạn tần suất**: trạng thái đếm theo người dùng hoặc địa chỉ, theo nhóm route.
- **Lỗi chuẩn**: mã lỗi, thông điệp, thời điểm, mã truy vết.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Nhà phát triển trên máy sạch dựng được toàn bộ hạ tầng bằng một lệnh và thấy mọi thành phần khỏe trong vòng 5 phút (không kể thời gian tải ảnh lần đầu), ở cả hai chế độ của FR-001.
- **SC-002**: 100% yêu cầu tới route cần đăng nhập mang token sai, hết hạn, đã đăng xuất hoặc thuộc tài khoản bị khóa đều bị từ chối, không có trường hợp lọt qua trong bộ kiểm thử.
- **SC-003**: 100% yêu cầu hợp lệ tới service phía sau mang danh tính đúng với token; không có trường hợp header danh tính do người gọi tự khai tới được service phía sau.
- **SC-004**: Khi một người dùng gọi vượt ngưỡng, 100% yêu cầu vượt ngưỡng trong cùng khoảng thời gian bị từ chối còn người dùng khác không bị ảnh hưởng.
- **SC-005**: Thời gian cổng thêm vào mỗi yêu cầu (xác thực, kiểm tra thu hồi, giới hạn tần suất) không đáng kể với người dùng: ít nhất 95% yêu cầu thêm không quá 50 ms trên máy dev.
- **SC-006**: Một service mới thêm vào chỉ cần khai báo tên và đăng ký là gọi được qua cổng, không phải sửa mã của cổng (chỉ cấu hình route).
- **SC-007**: Sau khi xóa sạch dữ liệu và dựng lại, 6 database cùng 6 tài khoản riêng xuất hiện đúng 100% trong lần chạy đầu và quy trình lặp lại được.
- **SC-008**: Không có mật khẩu hay khóa bí mật thật nào xuất hiện trong kho mã khi rà soát.
- **SC-009**: 100% yêu cầu có nội dung vượt giới hạn của route bị từ chối; một tệp giấy tờ 10 MB tải lên route upload thành công qua cổng.
- **SC-010**: Trong bộ kiểm thử, 100% yêu cầu từ ngoài tới đường quản trị nội bộ bị từ chối, và 100% lượt gọi dồn dập tới route callback VNPay từ một địa chỉ không bị 429.
- **SC-011**: Một kết nối WebSocket có token hợp lệ bắt tay thành công; 100% kết nối thiếu token hoặc token không hợp lệ bị từ chối lúc bắt tay.

## Assumptions

- Môi trường phát triển là Windows với Docker Desktop; người dùng của tính năng này là nhà phát triển (một sinh viên) và các service về sau.
- Tính năng này không chứa nghiệp vụ nào của identity, restaurant, order, payment, flashsale, notification; các service đó chỉ có database sẵn sàng, chưa có mã.
- Token dùng chữ ký bất đối xứng (đã chốt ở Clarifications). Thuật toán cụ thể và cách phân phối khóa công khai chốt ở bước plan; tính năng này kiểm thử bằng cặp khóa dev tạo riêng và token tạo thủ công.
- Định dạng nội dung (claims) của token tối thiểu gồm: mã người dùng, danh sách vai trò, mã định danh token (`jti`), thời điểm cấp (`iat`) và hết hạn.
- Hành vi khi bộ nhớ đệm lỗi (503 cho route cần đăng nhập) đã được sinh viên chốt ở bước plan.
- `config-server` (mức Should) nằm ngoài phạm vi, làm cuối tuần 3 hoặc dời sau; cấu hình tạm thời đặt trong từng service.
- Zipkin và tracing phân tán (Should), Prometheus/Grafana (Could) và Nginx phục vụ frontend nằm ngoài phạm vi.
- Các route nghiệp vụ thật (đăng nhập, thực đơn, đơn hàng…) chưa tồn tại; việc kiểm thử cổng dùng service giả hoặc service mẫu.
- Dữ liệu cũ của container thử nghiệm `pg-csdl` được xóa trước khi dùng container trong Docker Compose (theo `docs/tien-do-thiet-ke-csdl.md` mục 6).
- Phụ thuộc: `database/postgres-init/00-create-databases.sql` đã có; Flyway migration của từng service do tính năng của service đó chạy, tính năng này không chạy migration.
