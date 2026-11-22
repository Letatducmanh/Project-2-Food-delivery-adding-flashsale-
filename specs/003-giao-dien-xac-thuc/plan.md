# Implementation Plan: Giao diện xác thực

**Branch**: `003-giao-dien-xac-thuc` | **Date**: 2026-11-18 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/003-giao-dien-xac-thuc/spec.md` (đã clarify ngày 2026-11-18)

## Summary

Dựng ứng dụng web React đầu tiên của hệ thống, ở thư mục `frontend/` (gốc kho mã, ngoài cây Maven). Tính năng gồm hai giai đoạn **có cổng duyệt giữa chúng**:

- **Giai đoạn A (nền móng):** theme (biến CSS một nơi), 8 thành phần cốt lõi + vài thành phần hỗ trợ trạng thái, trang dev `/dev/thanh-phan` (chỉ có ở bản dev). Xong thì **dừng**, chụp ảnh ở 390px và 1280px, đưa sinh viên duyệt. Chưa dựng trang xác thực.
- **Giai đoạn B (trang):** `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac`, đăng xuất, trang giữ chỗ theo vai trò (`/`, `/nha-hang/ho-so`, `/quan-tri/tong-quan`), chặn trang theo đăng nhập và vai trò, trang "không có quyền" và "không tìm thấy". Phiên: access token chỉ trong bộ nhớ; refresh token cùng bản chụp thông tin người dùng ở `localStorage`; làm mới **một lần duy nhất** khi nhiều yêu cầu cùng gặp `401 UNAUTHENTICATED`; khôi phục phiên lúc khởi động; đăng xuất đồng bộ giữa các tab.

Không đổi `identity-service`, `api-gateway` hay bất kỳ backend nào. Frontend chỉ gọi năm đường đã có ở `specs/002-tai-khoan/contracts/identity-api.md` qua Gateway (`/api/identity-service/auth/...`).

Phiên bản và cách cài đã được tra và **cài thử thật** ngoài repo (xem [research.md](research.md) D1, D2 và `docs/phien-ban-cong-nghe.md` mục 6). Sáu quyết định của sinh viên (P1–P6, đã duyệt 2026-11-18: kiểm thử, token thiết kế, nội dung `localStorage`, tên tạm, gói `shadcn`, màu `CANCELLED`) ghi ở mục "Quyết định của sinh viên" bên dưới.

## Technical Context

**Language/Version**: TypeScript 7.0.2 (mẫu `create-vite` 9.3.4 ghim `~7.0.2`); React 19.3.1; Node.js 24.19.0 / npm 11.17.0 trên máy dev (mọi `engines` thỏa, xem `docs/phien-ban-cong-nghe.md` mục 6).

**Primary Dependencies** (bản đã cài thử ngày 2026-11-18): Vite 8.3.8, `@vitejs/plugin-react` 6.3.0, Tailwind CSS 4.3.5 + `@tailwindcss/vite`, shadcn CLI 4.23.0 (kiểu `radix-nova`, gói `radix-ui` 1.8.1, `class-variance-authority`, `clsx`, `tailwind-merge`, `cn` 0.5.2, `tw-animate-css`), `lucide-react` 1.74.0, `react-router` 8.5.1 (data mode: `createBrowserRouter` từ `react-router`, `RouterProvider` từ `react-router/dom`), `react-hook-form` 7.92.0 + `@hookform/resolvers` 7.0.7 + `zod` 4.6.7, `axios` 1.21.1, `@tanstack/react-query` 5.108.0, `@fontsource/be-vietnam-pro` 5.3.0 (theo bảng token đã duyệt làm bản dựng đầu, P2). **Không** thêm STOMP, không thêm thư viện giao diện ngoài shadcn/ui.

**Storage**: Không có database. Trình duyệt: `localStorage` khóa `giaodoan.session.v1` (refresh token và bản chụp người dùng; xem data-model.md); access token chỉ trong biến bộ nhớ của module phiên.

**Testing**: **Đã chọn phương án A (P1, 2026-11-18):** Vitest 5.1.0 + jsdom 31.0.1 + Testing Library (`@testing-library/react` 16.3.3, `@testing-library/dom` 10.4.2, `@testing-library/user-event` 14.6.12); giả lập HTTP bằng **adapter Axios tự viết**; **không dùng MSW**. Xem research.md D7. Chỉ test logic (FR-031); không test giao diện, không đặt mục tiêu độ phủ.

**Target Platform**: Trình duyệt hiện đại, điện thoại trước (390px), máy tính sau (1280px). Dev server Vite cổng **5173** với `strictPort: true` (khớp `CORS_ALLOWED_ORIGINS` mặc định `http://localhost:5173` của Gateway; mở bằng `localhost`, không dùng `127.0.0.1`).

**Project Type**: Web (single-page app), một ứng dụng React duy nhất phân trang theo vai trò. Chưa đóng gói Docker/Nginx (ngoài phạm vi).

**Performance Goals**: Đăng nhập xong thấy trang đúng vai trò dưới 3 giây (SC-002, không tính thời gian nhập); khôi phục phiên khi tải lại không làm nháy form đăng nhập (SC-004).

**Constraints**: Một instance Axios, địa chỉ Gateway từ `VITE_API_BASE_URL`; không gọi thẳng service nào; không đổi backend (nếu cần thì dừng và hỏi); mọi chữ tiếng Việt; không tin đồng hồ máy khách; không tính tiền ở frontend; không thêm trang, màu, thư viện ngoài `docs/frontend-quy-luat-giao-dien.md`; không chế độ tối; không bí mật vào Git (`.env.local` bị bỏ qua, chỉ `.env.example` vào Git).

**Scale/Scope**: Một lát cắt nhỏ: 3 trang xác thực, 3 trang giữ chỗ theo khu, 2 trang trạng thái (không có quyền, không tìm thấy), 1 trang dev. Khoảng 8 thành phần cốt lõi + 4 hỗ trợ.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| # | Nguyên tắc | Đánh giá | Ghi chú |
|---|-----------|----------|---------|
| I | Ranh giới service và dữ liệu riêng | Đạt | Không đụng service nào, không database. Frontend chỉ gọi qua Gateway. |
| II | Sự kiện cho ghi, REST cho đọc | Đạt (không áp dụng) | Không có sự kiện Kafka ở frontend. Điều khoản "chỉ OpenFeign" nói về HTTP client phía service; frontend dùng Axios theo mục 1.2 của file quy luật giao diện. |
| III | Xác thực tập trung tại Gateway | Đạt | Frontend **không giải mã JWT**: không đọc claim, không tính hạn; vai trò lấy từ phản hồi đăng nhập (xem D3). Token gửi bằng `Authorization: Bearer`. Việc chặn trang ở giao diện chỉ để trải nghiệm. Bí mật không vào Git. |
| IV | Schema do Flyway quản lý | Đạt (không áp dụng) | Không có migration. |
| V | Spec-Driven, từng bước có duyệt | Đạt | Plan dừng để duyệt; không viết code trước `tasks.md`. Giai đoạn A có cổng duyệt ảnh trước giai đoạn B. Không làm UC09, UC10 hay Should/Could. |
| VI | Hỏi, không đoán | Đạt | Phiên bản tra npm registry, tài liệu chính thức và cài thử. Sáu điểm do sinh viên quyết (P1–P6) đã được duyệt 2026-11-18, không tự chốt. ĐM-08 phần 2 do sinh viên chốt (bộ nhớ + `localStorage`) và P3 mở rộng nội dung `localStorage` (đã duyệt). |

**Kết quả sau Phase 1:** không có vi phạm; không cần mục Complexity Tracking. Điểm đáng chú ý: `localStorage` chứa thêm bản chụp người dùng (xem D3) mở rộng quyết định ĐM-08 phần 2; đã được sinh viên duyệt (P3).

## Quyết định của sinh viên (đã duyệt 2026-11-18)

| # | Điểm | Quyết định | Chi tiết |
|---|------|------------|----------|
| P1 | Công cụ kiểm thử tự động (FR-031) | **Phương án A:** Vitest + Testing Library + jsdom; giả lập HTTP bằng adapter Axios tự viết; **không dùng MSW** | research.md D7 |
| P2 | Bảng token thiết kế giai đoạn A | **Duyệt bảng làm bản dựng đầu.** Sinh viên chỉnh sau khi xem ảnh chụp giai đoạn A; **mọi giá trị chỉ nằm ở `src/styles/theme.css`** nên chỉnh một nơi | [contracts/design-tokens.md](contracts/design-tokens.md) |
| P3 | `localStorage` lưu thêm bản chụp người dùng (id, email, họ tên, vai trò) cạnh refresh token | **Có** | research.md D3, data-model.md |
| P4 | Tên thương hiệu tạm hiển thị ở logo chữ | **`Giao Nhanh`**, hằng số `BRAND_NAME` ở một nơi | design-tokens.md mục 9 |
| P5 | Gói `shadcn` chuyển sang `devDependencies`; chấp nhận gói `cn` 0.5.2 | **Có.** Sau khi chuyển, chạy `npm audit` và ghi kết quả vào `docs/phien-ban-cong-nghe.md` | research.md D2 |
| P6 | Màu huy hiệu `CANCELLED` (tài liệu ghi "xám/đỏ") | **Xám** (tông `neutral`); đỏ dành cho lỗi, từ chối, thất bại | design-tokens.md mục 6 |

## Giai đoạn A: nền móng và điểm dừng

1. Dựng khung `frontend/`, theme, 8 thành phần cốt lõi, trang dev.
2. Trang dev hiện **mọi thành phần ở mọi trạng thái** bằng dữ liệu mẫu có kiểu (bộ nhỏ 4–6 quán, vài món mỗi quán, đủ trường hợp biên; ảnh là khung ảnh trung tính). Bắt buộc có: **bảng đủ 24 nhãn trạng thái** ở mục 6 của file quy luật (7 đơn, 4 duyệt, 4 đăng ký Flash Sale, 4 phiên, 5 thanh toán) và **đủ trạng thái của đếm ngược** (chờ đồng bộ giờ máy chủ, đang chạy, sắp hết, đã hết hạn, lỗi đồng bộ; hai kiểu: viên tối Flash Sale và dòng chữ thường).
3. Trang dev **không có trong bản build phát hành**: đường dẫn chỉ đăng ký khi `import.meta.env.DEV`; bước kiểm bắt buộc là `npm run build` rồi tìm trong thư mục `dist/` không có đường dẫn `/dev/thanh-phan` và dữ liệu mẫu.
4. **DỪNG.** Chụp ảnh trang dev ở 390px và 1280px, đưa sinh viên duyệt. Chỉ sang giai đoạn B khi sinh viên duyệt.
5. Sau khi sinh viên duyệt (và có thể chỉnh token chỉ ở `theme.css`), **đồng bộ `contracts/design-tokens.md` với `theme.css`** để tài liệu không lỗi thời; sau đó `theme.css` là nguồn chuẩn của giá trị thiết kế, `design-tokens.md` giải thích lý do, bảng tương phản, kích thước điều khiển và tông trạng thái.

### Quy trình chụp ảnh

- Phiên làm việc này **có** công cụ trình duyệt Playwright (đã thử: đổi cỡ cửa sổ, mở trang, chụp). Ràng buộc đã gặp: ảnh chỉ lưu được **trong thư mục kho mã** (không lưu được vào thư mục tạm của phiên).
- Ảnh lưu ở `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/` (đặt tên `trang-dev-390.png`, `trang-dev-1280.png`; chụp toàn trang `fullPage`). Giai đoạn B lưu cạnh đó ở `giai-doan-b/`.
- Cách chụp: `npm run dev` (cổng 5173) → đổi cỡ cửa sổ 390×844 → mở trang → chụp → đổi 1280×800 → chụp. Claude **mở xem từng ảnh** trước khi báo cáo, ghi ít nhất 3 điểm chưa tốt tự tìm được (theo mục 11.3 bước 4) và sửa trước khi đưa sinh viên.
- Giới hạn của cách chụp: Chromium trên máy tính **không mô phỏng được safe-area** của điện thoại có tai thỏ/thanh cử chỉ, và không thay cho kiểm trên máy thật; phần này kiểm bằng đọc mã (`env(safe-area-inset-bottom)`) và nhờ sinh viên thử trên điện thoại thật nếu muốn.
- Nếu công cụ chụp không chạy được vào lúc làm: Claude nói rõ là không chụp được và nhờ sinh viên gửi ảnh; **không** nói giao diện "đã đẹp" hay "đúng thiết kế" khi chưa nhìn thấy ảnh chụp thật.
- Trước khi đưa sinh viên, thư mục `.playwright-mcp/` do công cụ tạo ra phải được thêm vào `.gitignore` (hoặc xóa), tránh đưa tệp tạm vào Git.

## Project Structure

### Documentation (this feature)

```text
specs/003-giao-dien-xac-thuc/
├── plan.md                       # File này
├── research.md                   # Phase 0: phiên bản, quyết định kỹ thuật, phương án đã loại
├── data-model.md                 # Phase 1: phiên đăng nhập, người dùng, trạng thái khôi phục, lược đồ form
├── quickstart.md                 # Phase 1: chạy và kiểm chứng từng user story
├── contracts/
│   ├── api-client.md             # Cách frontend gọi API identity, bảng mã lỗi, thuật toán làm mới
│   ├── ui-routes.md              # Đường dẫn, khung trang, chặn trang, quay lại sau đăng nhập
│   └── design-tokens.md          # Token thiết kế giai đoạn A (đã duyệt làm bản dựng đầu)
├── checklists/requirements.md
├── screenshots/                  # Ảnh chụp 390px và 1280px (giai-doan-a/, giai-doan-b/)
└── tasks.md                      # Do /speckit-tasks tạo, KHÔNG tạo ở bước plan
```

### Source Code (repository root)

Theo mục 1.1 của `docs/frontend-quy-luat-giao-dien.md`; chỉ tạo những thư mục tính năng này dùng.

```text
frontend/
├── package.json, package-lock.json, index.html
├── vite.config.ts                # plugin react + tailwind, alias @, strictPort 5173
├── tsconfig.json, tsconfig.app.json, tsconfig.node.json
├── components.json               # cấu hình shadcn (radix-nova)
├── .env.example                  # VITE_API_BASE_URL=http://localhost:8080 (không bí mật)
├── README.md                     # cách chạy, kiểm thử, chụp ảnh
├── public/
└── src/
    ├── main.tsx
    ├── app/
    │   ├── router.tsx            # createBrowserRouter: errorElement gốc, nhóm route theo vai trò, đường dev chỉ khi DEV
    │   ├── providers.tsx         # QueryClientProvider; khôi phục phiên được gọi một lần lúc khởi động (không có thành phần SessionBootstrap riêng)
    │   ├── guards/               # decideAccess (hàm thuần), RequireAuth, RequireRole, GuestOnly
    │   └── pages/                # ForbiddenPage, NotFoundPage, RouteErrorPage (errorElement gốc)
    ├── layouts/                  # AuthLayout; CustomerLayout (thanh trên tối giản); MerchantLayout, AdminLayout (khung tối giản, chưa có thanh bên)
    ├── components/
    │   ├── ui/                   # chép từ shadcn: button, input, label, badge, card, alert, alert-dialog, skeleton
    │   └── …                     # DishCard, RestaurantCard, PriceTag, StatusBadge, CountdownTimer, ConfirmDialog, FormField, PasswordField, PageSkeleton, ErrorState, ImageWithFallback
    ├── features/
    │   └── auth/
    │       ├── api/              # authApi (register, login, refresh, logout)
    │       ├── session/          # sessionStore (bộ nhớ + localStorage + đồng bộ tab), refresh một lần
    │       ├── hooks/            # useSession, useLogin, useRegister, useLogout
    │       ├── components/       # LoginForm, RegisterForm
    │       ├── schemas.ts        # zod: đăng nhập, đăng ký (khớp quy tắc máy chủ)
    │       ├── roles.ts          # thứ tự ưu tiên vai trò, trang chủ theo vai trò (không vai trò nào biết → `/`), đường được phép, đích sau đăng xuất
    │       ├── redirect.ts       # chỉ nhận đường dẫn nội bộ
    │       └── pages/            # LoginPage, RegisterCustomerPage, RegisterPartnerPage, HomePage (khách), MerchantProfilePlaceholder, AdminOverviewPlaceholder
    ├── dev/                      # DevComponentsPage (chỉ nạp khi DEV)
    ├── mocks/                    # dữ liệu mẫu có kiểu cho trang dev
    ├── lib/                      # http.ts (Axios), env.ts, errors.ts, format.ts (tiền, thời gian), status.ts (24 nhãn), utils.ts (cn)
    ├── styles/                   # theme.css: biến màu, font, bo góc (một nơi)
    └── test/                     # cấu hình test, adapter Axios giả lập tự viết (P1, phương án A)
```

Thay đổi ngoài `frontend/`: thêm vào `.gitignore` gốc các mục `frontend/node_modules/`, `frontend/dist/`, `frontend/.env.local`, `.playwright-mcp/`; `CLAUDE.md` (lệnh frontend, tham chiếu thiết kế, phạm vi quy tắc OpenFeign; xem bảng dưới). **Không** sửa `pom.xml`, Dockerfile hay Compose.

**Structure Decision**: Một ứng dụng độc lập `frontend/` ở gốc kho mã, ngoài các module Maven (không thêm `<module>`). Tên thư mục theo đúng mục 1.1; chỉ có `features/auth`.

## Tài liệu cần sửa cho khớp ĐM-08 phần 2

Sinh viên đã chốt (2026-11-18): access token trong bộ nhớ, refresh token ở `localStorage`. **Chưa sửa các tệp dưới đây cho tới khi sinh viên duyệt plan** (đặc biệt `docs/frontend-quy-luat-giao-dien.md`, theo yêu cầu). Tệp duy nhất đã sửa ở bước plan là `docs/phien-ban-cong-nghe.md` (ghi phiên bản, theo yêu cầu).

| Tệp | Chỗ cần sửa | Nội dung sửa |
|-----|-------------|--------------|
| `docs/dac-ta-use-case-chi-tiet.md` | Dòng 3 (ngày cập nhật); dòng 70 (bảng ĐM, hàng ĐM-08) | Ghi ĐM-08 **đã chốt hoàn toàn**: phần 2 = access token trong bộ nhớ, refresh token và bản chụp người dùng ở `localStorage` (nếu P3 được duyệt); chuyển hàng sang mục đã chốt |
| `docs/dac-ta-use-case-chi-tiet-p2.md` | Dòng 55 (UC07 bước 5) và dòng 122 (UC08 bước 6) | Thay "nơi lưu: ĐM-08 / chốt ở tính năng 003" bằng nơi lưu đã chốt |
| `docs/frontend-quy-luat-giao-dien.md` | Mục 1 dòng 20 (đề xuất thêm thư viện); mục 1.2 dòng 44 (cách lưu token "chưa chốt"); mục 9 điểm 1 (nơi lưu token), điểm 2 (thư viện), điểm 4 (tên tạm nếu P4 duyệt); **mục 5 (màu, chữ), mục 6 (nhãn trạng thái) và mục 11.3 bước 1 (thêm tham chiếu nguồn chuẩn)** | Ghi: React Router, react-hook-form, zod đã được đồng ý 2026-11-18, STOMP chưa; nơi lưu token đã chốt; xóa các điểm đã chốt khỏi mục 9; ghi tên thương hiệu tạm. Thêm tham chiếu: `frontend/src/styles/theme.css` là nguồn chuẩn **giá trị** thiết kế; `frontend/src/lib/status.ts` là nguồn chuẩn **ánh xạ nhãn và tông màu** (mục 6 hiện chưa có cột tông); `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md` giải thích lý do, bảng tương phản, kích thước điều khiển. **Chỉ sửa khi sinh viên đồng ý rõ ràng** |
| `docs/so-do-tuan-tu-tai-khoan-va-gateway.md` | Dòng 71 (sơ đồ: "Lưu token (nơi lưu: ĐM-08)") và dòng 228 ("ĐM-08 (còn lại: nơi lưu token ở frontend, chốt ở 003)") | Ghi nơi lưu token đã chốt; ĐM-08 đã chốt hoàn toàn (làm cùng task T100) |
| `docs/ke-hoach-do-an-2.md` | Mục 2 (công nghệ frontend), bảng tiến độ tuần 3 | Thêm React Router, react-hook-form, zod; ghi trạng thái 003 |
| `docs/tien-do-thiet-ke-csdl.md` | Thêm mục mới (sau mục 11) và đầu tệp; **dòng 414 (mục 11.4 "Việc kế tiếp") nhắc ĐM-08 như việc còn lại** → ghi đã chốt | Theo `CLAUDE.md`: đã xong gì, quyết định mới, hạn chế đã biết của 003 (làm khi hoàn tất tính năng) |
| `CLAUDE.md` | Mục "Đọc trước…" điểm 4b; mục "Quy tắc kỹ thuật không thương lượng" (dòng OpenFeign); mục "Lệnh thường dùng" | 4b: thêm một dòng trỏ tới nguồn chuẩn thiết kế (`frontend/src/styles/theme.css`, `frontend/src/lib/status.ts`, `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md`). Dòng "Chỉ dùng OpenFeign, không dùng RestTemplate/WebClient": ghi rõ **áp dụng cho backend**; frontend dùng Axios theo `docs/frontend-quy-luat-giao-dien.md` mục 1.2. Lệnh thường dùng: thêm lệnh frontend (`npm run dev`, `npm test`, `npm run build`, `npm run lint`) khi tính năng xong |

## Complexity Tracking

Không có vi phạm cần biện minh.
