# Hướng dẫn dùng Spec Kit với Claude Code – Đồ án 2

> **Cập nhật:** 2026-10-28. Dựa trên trang hướng dẫn Spec Kit của GitHub và tài liệu cộng đồng đọc cùng ngày. Công cụ ra bản mới thường xuyên, nên hãy chạy `specify version` và đối chiếu với trang chính thức trước khi làm theo từng lệnh.

## 1. Claude Code biết phải làm gì từ đâu

Claude Code **không nhớ** gì giữa các phiên. Mọi thứ nó biết nằm trong các file mà nó đọc. Kiểm soát AI nghĩa là: viết điều bạn muốn vào đúng file, đúng tầng.

| Tầng | File | Vai trò | Khi nào Claude đọc |
| --- | --- | --- | --- |
| 1. Bản đồ và luật cấm | `CLAUDE.md` (gốc repo) | Chỉ đường tới tài liệu, vài luật không được vi phạm | Tự nạp mỗi phiên |
| 2. Nguyên tắc | `.specify/memory/constitution.md` | Nguyên tắc không thương lượng của dự án | `/speckit-plan` kiểm tra thiết kế có vi phạm không (Constitution Check) |
| 3. Quy trình | `.claude/skills/speckit-*/SKILL.md` | Từng bước specify, plan, tasks, implement… | Khi bạn gõ lệnh tương ứng |
| 4. Nguồn sự thật | `docs/*.md`, `database/*.sql` | Use case, quy tắc nghiệp vụ, thiết kế CSDL | Khi spec và plan trỏ tới |
| 5. Việc của từng tính năng | `specs/001-.../spec.md, plan.md, tasks.md` | Cái gì, làm thế nào, làm những việc gì | Khi chạy các bước của tính năng đó |

Spec Kit tự tạo tầng 2, 3 và 5. **Tầng 1 và tầng 4 bạn phải tự chuẩn bị** (file `CLAUDE.md` đi kèm). Trang hướng dẫn cho biết `specify init` không tạo `CLAUDE.md`.

## 2. Cài đặt (làm một lần)

Yêu cầu: Python 3.11+, `uv`, Git, cùng JDK 21, Docker Desktop, Node.js cho dự án.

```text
uv tool install specify-cli
specify version
```

Muốn ghim phiên bản (nên làm, vì lệnh còn thay đổi), cài từ một tag. Xem tag mới nhất ở trang Releases của `github/spec-kit`:

```text
uv tool install specify-cli --from git+https://github.com/github/spec-kit.git@<tag>
```

Tạo repo và khởi tạo:

```text
mkdir do-an-2 ; cd do-an-2 ; git init
mkdir docs
# chép vào docs/: ke-hoach-do-an-2.md, tien-do-thiet-ke-csdl.md, thiet-ke-csdl.md,
#                 use-case-tong-hop.md, quyet-dinh-con-treo.md
# chép thư mục database/ (đã có V1, V2, test) vào gốc repo; chép CLAUDE.md vào gốc repo
specify init --here --integration claude --script ps
```

Lưu ý:

- Dùng `--integration claude`. Trang hướng dẫn cho biết cờ `--ai` cũ đã bị bỏ từ bản 0.10.0, và nếu thiếu `--integration` ở chế độ không tương tác thì công cụ cài file cho Copilot.
- `--script ps` (PowerShell) là phỏng đoán cho máy Windows của bạn; ví dụ trong trang hướng dẫn dùng `--script sh`. Chạy `specify init --help` để xem giá trị hợp lệ.
- Sau đó chạy `specify integration status` để xem các file Spec Kit quản lý, rồi `git add` và commit.

## 3. Sau khi `specify init` có gì trong repo

- `.claude/skills/speckit-*/SKILL.md`: 10 skill (constitution, specify, clarify, plan, checklist, tasks, analyze, implement, converge, taskstoissues).
- `.specify/memory/constitution.md`: bản mẫu trống cho đến khi bạn chạy bước constitution.
- `.specify/templates/`, `.specify/scripts/`, `.specify/workflows/`, `.specify/integrations/`.
- Nên commit `.specify/`, `specs/` và các thư mục skill. Không commit file cục bộ như `.claude/settings.local.json`.

**Claude có tự chạy bước nào không?** Mặc định mọi skill có `disable-model-invocation: false`, nghĩa là Claude *có thể* tự bắt đầu một bước. Muốn buộc phải do bạn gõ lệnh thì đặt `true` trong từng `SKILL.md`; khi đó `specify integration status` sẽ báo file đã sửa và `specify integration upgrade --force` có thể ghi đè. Cách nhẹ hơn: giữ mặc định và dùng luật trong `CLAUDE.md` ("không tự chạy `/speckit-implement`").

## 4. Quy trình cho mỗi tính năng

| Bước | Lệnh | Kết quả | Việc của bạn ở bước này |
| --- | --- | --- | --- |
| 1 | `/speckit-constitution` (một lần) | `.specify/memory/constitution.md` | Dán bản nháp ở mục 6, đọc lại kết quả |
| 2 | `/speckit-specify` | `specs/001-.../spec.md` | Đọc kỹ. Spec nói **cái gì và vì sao**, không nói công nghệ |
| 3 | `/speckit-clarify` | Câu trả lời ghi vào `spec.md` | Trả lời các câu hỏi; mơ hồ nào còn thì chốt ở đây |
| 4 | `/speckit-plan` | `plan.md`, `research.md`, `data-model.md`, `contracts/`, `quickstart.md` | **Soi kỹ `data-model.md`**: phải khớp file SQL, không được tự thiết kế lại |
| 5 | `/speckit-checklist` (tùy chọn) | Danh sách kiểm tra yêu cầu | Dùng cho Saga và Flash Sale |
| 6 | `/speckit-tasks` | `tasks.md` | Xóa việc ngoài phạm vi trước khi cho chạy |
| 7 | `/speckit-analyze` (nên dùng) | Báo cáo chéo spec, plan, tasks, chỉ đọc | Sửa mâu thuẫn trước khi viết code |
| 8 | `/speckit-implement` | Code; việc xong đánh dấu `[X]` | Chạy từng nhóm task, commit sau mỗi nhóm |
| 9 | `/speckit-converge` | Thêm mục "Convergence" vào `tasks.md` hoặc không đổi | Lặp lại 8 và 9 đến khi báo "Converged" |

Hai lưu ý từ tài liệu cộng đồng: Spec Kit tạo **một thư mục cho mỗi tính năng** nên không tự gộp thành mô tả cả hệ thống (việc đó đã có trong `docs/`); và `converge` là phán đoán của mô hình, **không thay thế test**. Mỗi yêu cầu quan trọng vẫn cần một test thật sự thất bại khi hành vi sai.

## 5. Chia tính năng cho đồ án (đề xuất)

Mỗi tính năng nên nhỏ, nằm gọn trong một đến hai buổi làm việc. Tuần 3:

| Tính năng | Nội dung | Ghi chú |
| --- | --- | --- |
| `001-nen-tang-he-thong` | Repo Maven nhiều module, Docker Compose (PostgreSQL, Redis, Kafka KRaft, Kafka UI), `discovery-server`, `api-gateway` (xác thực JWT, header định danh, kiểm tra token đã thu hồi, giới hạn tần suất) | `config-server` làm cuối tuần hoặc dời sau (mục Should) |
| `002-tai-khoan` | `identity-service`: đăng ký khách hàng, đăng ký đối tác (chỉ phần tài khoản), đăng nhập, JWT, refresh token, đăng xuất thu hồi token, phân quyền | Cần chốt QĐ6, QĐ8, mục 3A trong `quyet-dinh-con-treo.md` |
| `003-giao-dien-xac-thuc` | React, Vite, Tailwind: trang đăng nhập và đăng ký | Nối với Gateway |

Tuần sau mỗi tuần một đến hai tính năng theo lịch 12 tuần. Mức độ dùng quy trình:

- **Dùng đủ** (có clarify, checklist, analyze) cho Saga (tuần 6) và Flash Sale (tuần 8, 9), nơi sai logic là mất điểm.
- **Rút gọn** (specify, plan, tasks, implement) cho phần CRUD đơn giản khi spec đã rõ.

## 6. Bản nháp cho bước `/speckit-constitution`

Dán đoạn sau làm đầu vào và yêu cầu Claude ghi vào constitution. Đọc lại kết quả vì Spec Kit sẽ tự đặt phiên bản và ngày thông qua.

```text
Soạn constitution cho dự án "Đồ án 2 – Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale"
theo các nguyên tắc sau, viết bằng tiếng Việt, mỗi nguyên tắc có lý do ngắn.

1. Nguồn sự thật. Phạm vi, use case, quy tắc nghiệp vụ nằm trong docs/. Cấu trúc bảng nằm trong
   database/<service>/V*.sql; SQL và tài liệu lệch nhau thì theo SQL. Gặp mâu thuẫn hoặc điểm liệt kê
   trong docs/quyet-dinh-con-treo.md thì dừng và hỏi sinh viên, không tự quyết.
2. Microservices. 9 service với tên cố định. Mỗi service một database riêng, không khóa ngoại và không
   truy vấn chéo database. Thay đổi trạng thái liên service chỉ qua sự kiện Kafka dùng Transactional
   Outbox và Idempotent Consumer; REST chỉ để đọc hoặc kiểm tra, chỉ dùng OpenFeign.
3. Định danh. Chỉ API Gateway giải mã JWT và kiểm tra token đã thu hồi; service phía sau tin cậy
   header X-User-Id, X-User-Roles và không mở cổng ra ngoài mạng Docker nội bộ.
4. Dữ liệu. Bảng do Flyway tạo, Hibernate chỉ validate. Không sửa migration đã chạy, thay đổi schema
   bằng migration mới. Tiền BIGINT (đồng), thời gian TIMESTAMPTZ lưu UTC, trạng thái VARCHAR + CHECK
   map enum dạng chuỗi. Quy tắc quan trọng được chặn ở cả service lẫn database.
5. Flash Sale. Không bán vượt số suất: Redis Lua trừ kho nguyên tử là lớp thứ nhất, ràng buộc
   database là lớp thứ hai. Mỗi khách một lượt giữ cho mỗi món, số suất mỗi lượt không vượt hạn mức
   của món. Mọi thay đổi tồn kho phải có test đồng thời và đối soát Redis với database.
6. Công nghệ cố định. Java 21, Spring Boot 4.x, Spring Cloud 2025.1.x, PostgreSQL 16, Redis, Kafka KRaft,
   React + TypeScript + Tailwind, Docker Compose. Không thêm công nghệ ngoài danh sách (không MongoDB,
   Elasticsearch, Debezium, ELK, Redlock, Kubernetes). Không đoán tên dependency hay phiên bản: tra
   start.spring.io hoặc tài liệu chính thức và ghi lại phiên bản đã dùng.
7. Kiểm thử. Mỗi use case nhóm Must có test; tính năng chạm tới tiền hoặc tồn kho có test tích hợp
   (Testcontainers). Một tính năng chỉ xong khi chạy được bằng docker compose.
8. Phạm vi. Làm hết nhóm Must trước. Không làm Should, Could, Won't nếu chưa được giao; không thêm
   chức năng ngoài spec.
9. Bảo mật. Không đưa mật khẩu hay khóa bí mật vào Git, dùng biến môi trường; đổi mật khẩu Admin mặc
   định và mật khẩu dev trước khi demo.
10. Quy trình. Mỗi tính năng đi qua specify, plan, tasks, implement, converge; dừng để sinh viên duyệt
    sau mỗi bước; không viết code ngoài tasks.md.
```

## 7. Bản nháp cho bước `/speckit-specify`

Theo thiết kế của Spec Kit, bước này mô tả **người dùng cần gì và vì sao**; công nghệ để bước plan. Vì tính năng 001 thiên về hạ tầng, hãy viết theo hướng "nhà phát triển cần gì".

**Tính năng 001:**

```text
Nền tảng hệ thống. Là nhà phát triển, tôi cần chạy toàn bộ hạ tầng của hệ thống bằng một lệnh
trên máy cá nhân để làm các tính năng sau. Là hệ thống, mọi yêu cầu từ ngoài chỉ đi qua một
cổng duy nhất, cổng này xác thực người dùng, từ chối token không hợp lệ hoặc đã bị thu hồi, giới
hạn tần suất, và chuyển danh tính người dùng cho các service phía sau.
Tham chiếu: docs/ke-hoach-do-an-2.md (mục 5, 6, quy ước viết code), docs/tien-do-thiet-ke-csdl.md
(mục 5, 6), docs/thiet-ke-csdl.md (mục 1, 5), database/postgres-init/00-create-databases.sql.
Ngoài phạm vi: nghiệp vụ của từng service; config-server làm sau.
```

**Tính năng 002:**

```text
Tài khoản và đăng nhập. Là khách vãng lai, tôi đăng ký tài khoản khách hàng hoặc tài khoản đối tác
nhà hàng (chỉ phần tài khoản; hồ sơ quán làm ở tính năng khác), đăng nhập, đăng xuất; đăng xuất hoặc
bị Admin khóa thì token đang dùng mất hiệu lực. Vai trò: khách hàng, chủ nhà hàng, quản trị viên.
Tham chiếu: docs/use-case-tong-hop.md (UC06, UC07 phần tài khoản, UC08, UC10), docs/thiet-ke-csdl.md
mục 3.1 và 5, database/identity-service/V1__init_schema.sql và V2__seed_roles_admin.sql, và các
quyết định trong docs/quyet-dinh-con-treo.md (QĐ6, QĐ8, mục 3A) theo đúng đáp án sinh viên đã chốt.
```

Nhớ điền đáp án đã chốt vào chỗ tham chiếu `quyet-dinh-con-treo.md` trước khi chạy, vì Claude được yêu cầu không tự chọn thay bạn.

## 8. Lưu ý về Spring Boot 4 (cho bước plan)

Trang hướng dẫn nâng cấp Spring Boot 4.0 cho biết các tên starter sau. Đây là các điểm đã kiểm chứng:

- Java tối thiểu 17; dự án dùng Java 21 nên đạt.
- Flyway cần `spring-boot-starter-flyway` thay vì chỉ khai báo `flyway-core`. Vẫn kiểm tra xem có cần thêm `flyway-database-postgresql` hay không khi dựng project.
- `spring-boot-starter-web` đổi thành `spring-boot-starter-webmvc`. Các starter khác: `-data-jpa`, `-data-redis`, `-kafka`, `-validation`, `-actuator`, `-zipkin`, `-security`.
- Jackson 3 là mặc định: groupId đổi từ `com.fasterxml.jackson` thành `tools.jackson` (riêng `jackson-annotations` giữ nguyên); `@JsonComponent` đổi thành `@JacksonComponent`; thay thế mapper tự cấu hình cần bean `JsonMapper`.
- Spring Cloud không do Spring Boot quản lý phiên bản; dùng bản 2025.1.x (tương thích Boot 4.0.x và 4.1.x theo thông báo phát hành).

**Chưa kiểm chứng, đừng để Claude đoán:** artifact của Spring Cloud Gateway và OpenFeign trong 2025.1.x, Resilience4j, springdoc, Testcontainers, MapStruct, Lombok, và phiên bản Hibernate đi kèm Boot 4. Bảng map kiểu cột ở mục 5.2 của `tien-do-thiet-ke-csdl.md` viết khi chưa chọn Boot 4, nên cần soát lại khi `ddl-auto=validate` báo lỗi.

## 9. Khi nào bỏ Spec Kit

Sau tuần 3, tự hỏi:

- Thời gian viết và duyệt spec, plan, tasks có vượt quá khoảng một phần ba thời gian làm việc không? (Con số này là gợi ý, không phải chuẩn.)
- Claude có liên tục đề nghị sửa thiết kế đã chốt (data model, stack) không?
- Có lỗi hiểu sai yêu cầu bị phát hiện muộn không, dù đã có spec?

Nếu hai câu đầu trả lời "có" và câu cuối "không", chuyển sang cách nhẹ: `CLAUDE.md` cùng `docs/`, yêu cầu Claude lập kế hoạch trước khi code và bạn duyệt kế hoạch đó. Vẫn giữ nguyên `constitution` như một file nguyên tắc.
