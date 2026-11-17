# Sơ đồ tuần tự – Tài khoản và cổng vào (tính năng 001 và 002)

> **Tạo ngày 2026-11-10; cập nhật 2026-11-17** (sơ đồ 1, 3, 4 và mục "Cần đối chiếu", theo các quyết định phạm vi tính năng `002-tai-khoan` ghi ở `claude/tinh-nang-002-tai-khoan-dau-vao.md`). Nguồn: `claude/dac-ta-use-case-chi-tiet-p2.md` (UC06, UC08), `claude/tinh-nang-001-nen-tang-he-thong.md` (hành vi api-gateway đã code) và `claude/dac-ta-use-case-chi-tiet.md` (ĐC-04, ĐC-08). Vẽ từ **tài liệu, chưa đối chiếu với mã nguồn**; chỗ nào suy luận từ tài liệu thì ghi ở mục "Cần đối chiếu" cuối file.
> Định dạng Mermaid (`sequenceDiagram`): dán vào draw.io (Arrange → Insert → Advanced → Mermaid), mermaid.live hoặc GitHub. Bản hình PNG gửi kèm trong chat (Project chỉ lưu văn bản).
> Trạng thái: sơ đồ 5 mô tả phần đã code (001); sơ đồ 1–4 là thiết kế cho `002-tai-khoan` (chưa code; chưa có module `identity-service`, chưa chạy bước plan). Giai đoạn 1 của UC06 (tài khoản `ACTIVE` ngay, chưa xác thực email, theo quyết định 3A).

## Sơ đồ 1 – Đăng ký tài khoản khách hàng (UC06, giai đoạn 1)

```mermaid
sequenceDiagram
    autonumber
    actor K as Khách vãng lai
    participant FE as Frontend
    participant GW as api-gateway
    participant ID as identity-service
    participant DB as identity_db
    participant KF as Kafka (user-events)
    participant NT as notification-service

    K->>FE: Nhập họ tên, email, SĐT, mật khẩu
    FE->>GW: POST đăng ký (đường công khai)
    Note over FE,ID: Gateway không cần token. Đường này phải được thêm vào app.gateway.public-paths (002).<br/>Vẫn chịu rate limit theo IP và gắn X-Correlation-Id
    GW->>ID: Chuyển yêu cầu
    ID->>ID: Kiểm tra hợp lệ (Bean Validation)<br/>email chữ thường, mật khẩu đủ mạnh
    ID->>ID: Chỉ tạo vai trò CUSTOMER (không nhận ADMIN từ người gọi)
    ID->>DB: Kiểm tra email và SĐT chưa dùng
    alt Email hoặc SĐT đã được dùng
        ID-->>FE: Lỗi tại trường tương ứng, không tạo tài khoản
    else Hợp lệ
        ID->>ID: Băm mật khẩu BCrypt
        rect rgb(238, 243, 250)
            Note over ID,DB: Một giao dịch
            ID->>DB: INSERT users (status = ACTIVE)
            ID->>DB: INSERT user_roles (CUSTOMER)
            ID->>DB: INSERT outbox_events (UserRegistered, PENDING)
        end
        ID-->>FE: Đăng ký thành công (không trả token)
        FE-->>K: Chuyển sang trang đăng nhập (đăng nhập ở sơ đồ 2)
    end
    Note over ID,NT: Bất đồng bộ, không chặn phản hồi ở trên
    ID->>KF: Job outbox phát UserRegistered, đổi sang SENT
    KF->>NT: UserRegistered
    NT->>NT: Ghi processed_events, tạo user_contacts (email, họ tên)
```

## Sơ đồ 2 – Đăng nhập (UC08)

```mermaid
sequenceDiagram
    autonumber
    actor U as Người dùng
    participant FE as Frontend
    participant GW as api-gateway
    participant ID as identity-service
    participant DB as identity_db

    U->>FE: Nhập email, mật khẩu
    FE->>GW: POST đăng nhập (đường công khai)
    GW->>ID: Chuyển yêu cầu
    ID->>DB: Tìm users theo email (chữ thường)
    ID->>ID: So khớp mật khẩu với bản băm BCrypt
    alt Sai email hoặc mật khẩu
        ID-->>FE: "Email hoặc mật khẩu không đúng" (không lộ email có tồn tại)
    else Tài khoản bị khóa (status = LOCKED)
        ID-->>FE: "Tài khoản đã bị khóa"
    else Hợp lệ
        ID->>ID: Sinh access token JWT RS256<br/>claim sub, roles, jti, iat, exp (hạn 15 phút)
        ID->>ID: Sinh refresh token (hạn 7 ngày)
        ID->>DB: INSERT refresh_tokens (SHA-256 của token,<br/>user_agent, ip_address, expires_at)
        ID-->>FE: access token + refresh token
        FE->>FE: Lưu token (nơi lưu: ĐM-08)
        alt Vai trò Khách hàng
            FE-->>U: Trang chủ
        else Vai trò Chủ nhà hàng
            FE-->>U: Trang quản lý quán<br/>(chỉ trang trạng thái hồ sơ nếu quán chưa APPROVED)
        else Vai trò Quản trị viên
            FE-->>U: Trang quản trị
        end
    end
    Note over ID: Giai đoạn 2 (C01): từ chối thêm khi status = UNVERIFIED
```

## Sơ đồ 3 – Làm mới access token (UC08, luồng thay thế 8a)

```mermaid
sequenceDiagram
    autonumber
    participant FE as Frontend
    participant GW as api-gateway
    participant ID as identity-service
    participant DB as identity_db

    Note over FE: Access token hết hạn (15 phút)
    FE->>GW: POST làm mới token kèm refresh token
    Note over FE,ID: Access token cũ đã hết hạn nên đường này không đòi Authorization:<br/>đường công khai ở Gateway, phải thêm vào cấu hình (002)
    GW->>ID: Chuyển yêu cầu
    ID->>ID: Băm SHA-256 refresh token nhận được
    ID->>DB: Tìm refresh_tokens theo token_hash
    alt Không khớp, đã revoked_at, hoặc hết hạn
        ID-->>FE: Từ chối (401)
        FE->>FE: Xóa token, chuyển về trang đăng nhập
    else Khớp, chưa thu hồi, còn hạn
        ID->>DB: Kiểm tra người dùng không LOCKED
        alt Người dùng bị khóa
            ID-->>FE: Từ chối, buộc đăng nhập lại
        else Hợp lệ
            ID->>ID: Sinh access token mới (jti mới, iat mới, hạn 15 phút)
            ID-->>FE: Access token mới
            FE->>FE: Lưu token mới, gửi lại yêu cầu bị 401 trước đó
        end
    end
    Note over FE,DB: Không xoay vòng (chốt 2026-11-17): refresh token giữ nguyên tới khi hết hạn 7 ngày hoặc bị thu hồi
```

## Sơ đồ 4 – Đăng xuất và thu hồi token (UC08)

```mermaid
sequenceDiagram
    autonumber
    actor U as Người dùng
    participant FE as Frontend
    participant GW as api-gateway
    participant RD as Redis
    participant ID as identity-service
    participant DB as identity_db

    U->>FE: Bấm "Đăng xuất"
    FE->>GW: POST đăng xuất + access token + refresh token<br/>(cách truyền refresh token: chốt ở plan 002)
    GW->>GW: Kiểm tra chữ ký, exp, các claim bắt buộc
    GW->>RD: MGET auth:blacklist:{jti}, auth:user-revoked:{sub}
    alt Redis lỗi hoặc quá 500 ms
        GW-->>FE: 503 (đăng xuất thất bại, báo lỗi để thử lại)
    else Token còn hiệu lực
        GW->>ID: Chuyển yêu cầu + X-User-Id, X-User-Roles
        ID->>RD: SET auth:blacklist:{jti} với TTL = thời gian còn lại của access token
        ID->>DB: UPDATE refresh_tokens SET revoked_at<br/>WHERE token_hash = SHA-256(refresh token nhận được)
        ID-->>FE: Thành công
        FE->>FE: Xóa token
        FE-->>U: Về trang chủ (chế độ khách vãng lai)
    end

    Note over FE,RD: Sau đó, nếu ai đó dùng lại access token cũ
    FE->>GW: Yêu cầu bất kỳ + access token đã thu hồi
    GW->>RD: MGET auth:blacklist:{jti}, auth:user-revoked:{sub}
    RD-->>GW: auth:blacklist:{jti} tồn tại
    GW-->>FE: 401 UNAUTHENTICATED
    Note over RD: Key blacklist tự hết hạn cùng access token
```

## Sơ đồ 5 – api-gateway xử lý một yêu cầu (đã code ở tính năng 001)

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant GW as api-gateway
    participant RD as Redis
    participant EU as discovery-server (Eureka)
    participant SV as Service đích

    C->>GW: Yêu cầu /api/ten-service/...
    GW->>GW: Gắn X-Correlation-Id (sinh mới nếu thiếu hoặc sai), xử lý CORS
    GW->>GW: Phân loại đường: bị chặn, công khai hoặc cần đăng nhập
    opt Đường cần đăng nhập
        GW->>GW: Kiểm tra chữ ký RS256 và các claim sub, jti, iat, exp<br/>(lệch đồng hồ cho exp tối đa 60 giây)
        GW->>RD: MGET auth:blacklist:{jti}, auth:user-revoked:{sub}
        RD-->>GW: Kết quả (hoặc lỗi, quá 500 ms)
        GW->>RD: RequestRateLimiter (Lua), khóa user:{sub} + mã route
        RD-->>GW: Còn token hay không
    end
    Note over C,SV: Mỗi nhánh lỗi dưới đây dừng ngay tại bước tương ứng ở trên,<br/>các bước phía sau không chạy
    alt Đường bị chặn
        GW-->>C: 403 FORBIDDEN
    else Token thiếu, sai chữ ký, hết hạn hoặc thiếu claim
        GW-->>C: 401 UNAUTHENTICATED
    else Redis lỗi hoặc quá 500 ms (route công khai vẫn chạy bình thường)
        GW-->>C: 503
    else Đã thu hồi (blacklist tồn tại, iat ≤ T, hoặc T không phải số)
        GW-->>C: 401 UNAUTHENTICATED
    else Vượt 10 req/s, burst 20
        GW-->>C: 429
    else Cho qua (đường công khai bỏ qua Authorization và không xác thực)
        GW->>GW: Xóa X-User-Id, X-User-Roles do client gửi,<br/>gắn lại từ token, xóa Authorization
        opt Content-Length vượt giới hạn route (1 MB, 10 MB cho upload)
            GW-->>C: 413
        end
        GW->>EU: Tra địa chỉ service theo tên
        alt Không có route hoặc service
            GW-->>C: 404 nếu đã xác thực, 401 nếu chưa
        else Có service
            GW->>SV: Chuyển yêu cầu (StripPrefix=2) + X-User-Id, X-User-Roles
            SV-->>GW: Phản hồi
            GW-->>C: Phản hồi (lỗi kết nối 502, quá hạn 504)
        end
    end
    Note over GW,SV: Service phía sau không giải mã JWT, chỉ đọc header
```

## Cần đối chiếu với mã / chốt khi làm 002

**Đã chốt hoặc đã biết thêm ngày 2026-11-17** (từ `claude/tinh-nang-002-tai-khoan-dau-vao.md`, có đọc mã `api-gateway` trên máy sinh viên, nhưng chỉ phần cấu hình đường công khai):

- **Sơ đồ 1 và 3:** đăng ký, đăng nhập và làm mới token **chưa** là đường công khai: `app.gateway.public-paths` trong `api-gateway/src/main/resources/application.yml` hiện chỉ có hai đường VNPay tạm, nên 002 phải thêm ba đường này (đăng xuất thì không, vì cần token). Sơ đồ đã ghi như vậy.
- **Sơ đồ 3:** refresh token **không xoay vòng** (đã chốt). Sơ đồ đã sửa.
- **Sơ đồ 1:** đăng ký **không trả token**; frontend gọi đăng nhập sau đó (đã chốt, phần 1 của ĐM-08). Đăng ký chỉ tạo `CUSTOMER` (hoặc `MERCHANT` ở UC07), không nhận `ADMIN` từ người gọi.
- **Sơ đồ 4:** claim JWT (`sub`, `roles`, `jti`, `iat`, `exp`) và bảng `refresh_tokens` không có liên kết với `jti`, nên đăng xuất phải mang thêm refresh token để tra theo hash. Sơ đồ đã vẽ theo hướng này; **cách truyền cụ thể (body, header hay cookie) chờ bước plan của 002**, và tài liệu 002 dặn sửa lại sơ đồ 4 sau khi plan xong nếu plan chọn khác.

**Còn chờ đối chiếu**

- **Sơ đồ 4:** thứ tự ghi Redis rồi mới cập nhật `refresh_tokens` theo thứ tự bước 10 của UC08; đặc tả không nói hai việc có cùng giao dịch hay không. Khi Redis lỗi, đăng xuất trả 503 từ Gateway (do đường đăng xuất cần đăng nhập), khớp E1 của UC08.
- **Sơ đồ 5:** các nhánh lỗi lấy từ nhật ký 001 (mục 3, 4). **Thứ tự tương đối giữa kiểm tra kích thước (`RequestSize`), rate limit và gắn header trong mã chưa được kiểm tra lại**; bản vẽ chỉ dựa vào mô tả. Hai điều chắc chắn theo nhật ký: yêu cầu bị 401 ở bước xác thực không đi qua bộ đếm rate limit, và CORS cùng mã truy vết chạy trước xác thực.
- **Sơ đồ 1:** notification-service chưa tồn tại nên nhánh `UserRegistered` chưa có người nhận trong giai đoạn này; nếu cần cắt phạm vi, 002 giữ việc ghi `outbox_events` trong giao dịch và dời job phát sang sau (Transactional Outbox xếp Should).
- **Sơ đồ 2:** ở 002 chưa có UC30 nên chưa có tài khoản bị khóa thật; nhánh `LOCKED` kiểm thử bằng dữ liệu đặt tay. Chi tiết điều hướng theo vai trò là việc của frontend (tính năng 003).
- **ĐM liên quan:** ĐM-08 (còn lại: nơi lưu token ở frontend, chốt ở 003). ĐM-07 và ĐM-11 chưa cần chốt ở 002 (UC30, UC09, UC10 không nằm trong 002).
