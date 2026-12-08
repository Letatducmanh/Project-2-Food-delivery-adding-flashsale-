# Nghiên cứu (Phase 0): Giao diện xác thực

Ngày: 2026-11-18. Mọi phiên bản dưới đây lấy từ npm registry (`npm view`), từ trang cài đặt chính thức, và từ **một lần cài thử thật** trong thư mục tạm ngoài repo (`create-vite` 9.3.4 mẫu `react-ts`, cài đủ gói, chạy `shadcn init` và `shadcn add`, `npm run build` đạt). Không có dấu `NEEDS CLARIFICATION` nào còn lại; các điểm do sinh viên quyết (P1–P6, đã duyệt 2026-11-18) được nêu ở D2, D3, D7, D8 và ở mục "Quyết định của sinh viên" của plan.md.

## D1. Bộ công cụ và phiên bản

**Quyết định:** dùng các bản dưới đây; ghi vào `docs/phien-ban-cong-nghe.md` mục 6 (đã ghi). Khi dựng `frontend/` thật, `package-lock.json` là nguồn chuẩn.

| Gói | Bản | Nguồn xác nhận |
|-----|-----|----------------|
| Vite | 8.3.8 | npm; `engines` Node ^20.19 hoặc ≥22.12; trang vite.dev/guide: cổng dev 5173, mẫu `react-ts` |
| `create-vite` | 9.3.4 | npm; mẫu sinh ra `typescript ~7.0.2`, `oxlint`, `@vitejs/plugin-react ^6` |
| React / React DOM | 19.3.1 | npm |
| TypeScript | 7.0.2 | npm `latest`; mẫu `create-vite` ghim `~7.0.2`; `tsc -b` đạt |
| `@vitejs/plugin-react` | 6.3.0 | npm; peer `vite ^8` |
| Tailwind CSS + `@tailwindcss/vite` | 4.3.5 | tailwindcss.com/docs/installation/using-vite; peer `vite ^5.2 … ^8` |
| `shadcn` (CLI) | 4.23.0 | ui.shadcn.com/docs/installation/vite; chạy thử `init` và `add` |
| `react-router` | 8.5.1 | reactrouter.com/start/data/installation (docs v8): `createBrowserRouter` từ `react-router`, `RouterProvider` từ `react-router/dom`; `engines` Node ≥22.22; gói `react-router-dom` (7.18.5) không dùng |
| `react-hook-form` | 7.92.0 | npm; peer React 16–19 |
| `@hookform/resolvers` | 7.0.7 | react-hook-form.com/get-started: `zodResolver` từ `@hookform/resolvers/zod`, hỗ trợ Zod 4 từ resolvers ≥3.10; cần `moduleResolution: bundler` (mẫu Vite đã có) |
| `zod` | 4.6.7 | npm |
| `axios` | 1.21.1 | npm |
| `@tanstack/react-query` | 5.108.0 | npm; peer React 18 hoặc 19 |
| `lucide-react` | 1.74.0 | npm |
| `radix-ui` | 1.8.1 | do shadcn kiểu `radix` cài |
| `@fontsource/be-vietnam-pro` | 5.3.0 | npm; có tệp `latin`, `latin-ext`, `vietnamese` cho 400/500/600/700 (xem D8) |

**Cách cài (đã chạy thử, theo thứ tự):**

1. `npm create vite@9.3.4 frontend -- --template react-ts` (chạy ở gốc kho mã).
2. `npm install tailwindcss @tailwindcss/vite` và `@import "tailwindcss";` ở CSS. Plugin `tailwindcss()` vào `vite.config.ts`. Không có `tailwind.config.js`.
3. Cấu hình bí danh `@/*`: `paths` ở `tsconfig.json` và `tsconfig.app.json` (**không cần `baseUrl`**, build TypeScript 7 đạt) và `resolve.alias` ở `vite.config.ts`. Làm **trước** `shadcn init`, vì `init` kiểm tra bí danh.
4. `npx shadcn@4.23.0 init -b radix -p nova -y --no-monorepo --no-pointer --no-rtl` (không có `-p` thì CLI hiện menu chọn kiểu và treo khi chạy không tương tác). Sinh `components.json`, `src/lib/utils.ts`, ghi đè CSS với biến theme. Sau đó `npx shadcn@4.23.0 add button input label badge card alert alert-dialog skeleton`.
5. `npm install react-router react-hook-form @hookform/resolvers zod axios @tanstack/react-query lucide-react @fontsource/be-vietnam-pro`.

**Phương án đã loại:**

- `react-router-dom`: vẫn có (7.18.5) nhưng v8 gộp vào `react-router`; dùng một gói mới.
- Tự viết CSS/theme không qua shadcn: trái mục 0 của file quy luật.
- Tailwind v3 với `tailwind.config.js`: shadcn 4.23.0 yêu cầu Tailwind v4 (`Validating Tailwind CSS. Found v4`).

## D2. Cấu hình shadcn/ui cụ thể

Điểm phát hiện khi cài thử, cần xử lý lúc dựng thật:

1. **Font Geist do `init` cài sẵn** (`@fontsource-variable/geist`) không phủ tiếng Việt đầy đủ: gỡ gói và dòng `@import`, thay bằng font đã duyệt (D8).
2. **Màu và bo góc mặc định của preset `nova` là xám trung tính**: ghi đè toàn bộ bằng token đã duyệt ở `contracts/design-tokens.md`, đặt trong `src/styles/theme.css` (một nơi). Bỏ khối `.dark` và `@custom-variant dark` (không làm chế độ tối).
3. **`shadcn` nằm ở `dependencies`** và kéo theo gói công cụ có lỗ hổng đã biết (`npm audit`: 6 mức cao, từ `picomatch`, `minimatch` qua `ts-morph`, `@dotenvx/dotenvx`). Gói chỉ cấp `shadcn/tailwind.css` lúc build. **Quyết định (P5, đã duyệt 2026-11-18):** chuyển sang `devDependencies`, chạy `npm audit` **sau khi chuyển** và ghi kết quả vào `docs/phien-ban-cong-nghe.md`; không dùng `npm audit fix --force` (đòi hạ Vite xuống 6).
4. **`src/lib/utils.ts` do shadcn 4.23.0 sinh ra `export { cn } from "cn"`** và thêm gói `cn` 0.5.2. Đã kiểm gói: maintainer `shadcn`, repo `github.com/shadcn-ui/cn`, mô tả "thay thế `clsx` + `tailwind-merge`". Chấp nhận như một phần của shadcn (P5); ghi phiên bản vào tài liệu.
5. `init` ghi `components.json` với `style: radix-nova`, `iconLibrary: lucide`, `rsc: false`: giữ nguyên.

## D3. Nơi lưu phiên và nội dung `localStorage` (P3, đã duyệt 2026-11-18)

**Bối cảnh đã chốt (sinh viên, 2026-11-18, ĐM-08 phần 2):** access token chỉ trong bộ nhớ; refresh token ở `localStorage`.

**Vấn đề phát hiện khi đối chiếu hợp đồng:** `POST /auth/refresh` chỉ trả `{ accessToken, tokenType, expiresIn }` (không trả người dùng, không trả vai trò) và **không có** API "tôi là ai" (UC10 hồ sơ nằm ngoài phạm vi). Sau khi tải lại trang, frontend chỉ còn refresh token nên **không biết tên và vai trò** để chọn khu vực và vẽ giao diện. Có ba cách:

| Phương án | Mô tả | Hệ quả |
|-----------|-------|--------|
| **A (đã chọn)** | Lưu thêm **bản chụp người dùng** `{ id, email, fullName, roles }` (lấy từ phản hồi đăng nhập) cạnh refresh token trong cùng một bản ghi `localStorage` | Đủ để khôi phục giao diện ngay; vai trò trong bản chụp có thể cũ tới lần đăng nhập sau (tối đa 7 ngày). Chỉ ảnh hưởng chặn trang ở giao diện; Gateway và service vẫn kiểm vai trò thật. Dữ liệu cá nhân (email, họ tên) nằm ở `localStorage` cùng nơi với refresh token (rủi ro đánh cắp như spec đã ghi nhận) |
| B | Giải mã payload JWT của access token mới để đọc `roles`; họ tên lấy ở đâu đó khác | Vai trò luôn mới, nhưng frontend phải đọc token (trái tinh thần nguyên tắc III), và vẫn thiếu họ tên: **không giải quyết** được vấn đề |
| C | Thêm API `GET /auth/me` ở identity-service | Đúng nhất, nhưng **đổi backend**, bị cấm ở tính năng này; nếu muốn thì phải dừng và hỏi |

**Quyết định (sinh viên duyệt 2026-11-18): A.** Khóa: `giaodoan.session.v1`; giá trị JSON `{ v: 1, refreshToken, user }`. Kiểm tra bằng schema khi đọc; sai cấu trúc hoặc JSON hỏng thì coi như chưa đăng nhập và xóa bản ghi. Vai trò trong bản chụp chỉ dùng để điều hướng và chặn trang ở giao diện.

## D4. Làm mới token một lần duy nhất và phân biệt 401

Thuật toán đầy đủ ở `contracts/api-client.md`. Điểm cốt lõi:

- Chỉ `401` với `code === "UNAUTHENTICATED"` (mã của Gateway) mới kích hoạt làm mới. `401 INVALID_CREDENTIALS` (đăng nhập sai) và `401 INVALID_REFRESH_TOKEN` (chính lệnh làm mới) **không bao giờ** kích hoạt làm mới (FR-010).
- Một biến `inflight` ở mô-đun phiên giữ lời hứa làm mới đang chạy; mọi yêu cầu gặp `401` trong lúc đó chờ chung lời hứa này (FR-019).
- Yêu cầu được thử lại tối đa **một** lần (cờ trên cấu hình yêu cầu). Nếu yêu cầu thử lại vẫn nhận `401 UNAUTHENTICATED` thì phiên coi như đã bị thu hồi: xóa phiên, báo hết hạn.
- Ba lệnh đăng nhập, đăng ký, làm mới mang cờ `skipAuthRefresh`: không gắn `Authorization`, không bao giờ thử làm mới, nên không có vòng lặp vô hạn khi lệnh làm mới bị từ chối.
- Không dùng đồng hồ máy khách để đoán token hết hạn (FR-021): chỉ phản ứng khi máy chủ trả `401`.

**Phương án đã loại:** làm mới chủ động theo hẹn giờ 14 phút (dựa vào đồng hồ máy khách và hỏng khi máy ngủ); giải mã `exp` trong JWT (frontend không đọc token, xem D3).

## D5. Khởi động, khôi phục phiên và chặn trang

Máy trạng thái của phiên (xem data-model.md): `restoring` → `authenticated` | `anonymous` | `restore-failed`.

- Lúc khởi động: đọc `localStorage`; không có bản ghi hợp lệ → `anonymous` ngay. Có → gọi làm mới (dùng chung `inflight`): thành công → `authenticated`; máy chủ khẳng định không hợp lệ (`401 INVALID_REFRESH_TOKEN`, `403 ACCOUNT_LOCKED`, `400`) → xóa phiên, `anonymous` kèm thông báo; lỗi mạng, `429`, `5xx` → `restore-failed` (**giữ** bản ghi, có nút "Thử lại").
- Trang cần đăng nhập và trang chỉ-cho-khách hiện `PageSkeleton` trong lúc `restoring`, nên không nháy form đăng nhập (FR-023).
- Ba lớp chặn: `RequireAuth` (chưa đăng nhập → `/dang-nhap`, nhớ trang đang dở), `RequireRole` (sai vai trò → hiện trang "không có quyền" **ngay tại đường dẫn đó**, không chuyển hướng, không thêm đường dẫn mới), `GuestOnly` (đã đăng nhập → khu mặc định). Chi tiết ở `contracts/ui-routes.md`.
- Quay lại sau đăng nhập dùng **trạng thái điều hướng** của Router (không dùng tham số URL) và luôn qua `isSafeInternalPath` + kiểm vai trò được phép (FR-024). Vì `history.state` còn sau khi tải lại, trang đăng nhập **đọc rồi xóa** phần thông báo/email điền sẵn khỏi trạng thái, chỉ giữ địa chỉ quay lại (khớp US3: tải lại thì thông báo mất).

## D6. Đăng xuất và đồng bộ tab

- Khi bấm "Đăng xuất": chụp refresh token và access token vào biến cục bộ, **xóa ngay** bản ghi `localStorage` và token bộ nhớ (trạng thái thành `anonymous`, các tab khác nhận sự kiện `storage` và cũng thành `anonymous`), rồi điều hướng theo spec US7 kịch bản 1: đang ở trang công khai (ví dụ `/`) thì ở lại `/` (chế độ khách); đang ở khu cần đăng nhập (`/nha-hang/*`, `/quan-tri/*`, kể cả trang "không có quyền") thì chuyển `/dang-nhap` **không kèm `from`**; sau đó gọi `POST /auth/logout` ở nền với token đã chụp (FR-025, US7 kịch bản 4 và 5, 6).
- Cờ `loggingOut` nằm trong trạng thái kho phiên (bật từ lúc bấm tới khi lệnh nền xong; tắt khi có đăng nhập mới). Khi cờ đang bật, `RequireAuth` chuyển `/dang-nhap` **không đặt `from`**, tránh việc xóa phiên làm `RequireAuth` ghi nhớ trang vừa rời (người đăng nhập kế tiếp trên máy dùng chung sẽ bị đưa về đó). `useLogout` cũng không đặt `from` khi tự điều hướng.
- Nếu lệnh đăng xuất nhận `401 UNAUTHENTICATED` (access token đã hết hạn): làm mới bằng refresh token đã chụp rồi thử lại **một lần**.
- Mọi kết quả khác ngoài `204` (mạng, `400 INVALID_REFRESH_TOKEN`, `503`, thử lại vẫn lỗi) → hiện thông báo "Bạn đã đăng xuất trên thiết bị này. Chưa xác nhận được với máy chủ; hãy đăng nhập lại rồi đăng xuất lần nữa khi có mạng" (US7 kịch bản 5). Thông báo nằm trong kho phiên, hiển thị ở khung trang hiện tại.
- Chống gửi trùng: chính cờ `loggingOut` (gọi `logout()` khi cờ đang bật thì bỏ qua); nút đăng xuất biến mất khi đã `anonymous` nên không bấm lại được.
- `storage` event chỉ kích hoạt ở **tab khác**; tab thực hiện đăng xuất tự cập nhật trực tiếp. Chỉ xử lý "bản ghi bị xóa" (đăng xuất, hết hạn ở tab khác): tab nhận sự kiện về `anonymous` và bật `loggingOut` tạm (tắt khi `GuestOnly` đã hiện trang đăng nhập, dự phòng 5 giây; tắt sớm hơn, ví dụ một macrotask, không đủ vì lần render thứ hai của `RequireAuth` đặt lại `from`) để `RequireAuth` chuyển `/dang-nhap` **không đặt `from`**; không phân biệt được đăng xuất với hết phiên ở tab khác nên **đánh đổi**: hết phiên phát hiện ở tab khác thì không quay lại trang đang dở (cập nhật sau khi triển khai ở lượt sửa 2026-11-18). Đăng nhập ở tab khác không tự đăng nhập tab này (ngoài phạm vi).
- Hạn chế đã biết: nếu người dùng đóng tab ngay lúc lệnh đăng xuất ở nền chưa chạy xong thì thu hồi ở máy chủ có thể không xảy ra; phiên ở máy vẫn đã xóa (nên chấp nhận, ghi ở quickstart).

## D7. Công cụ kiểm thử tự động (P1: sinh viên đã chọn phương án A, 2026-11-18)

Phạm vi test (FR-031), **chỉ logic**, không test giao diện, không đặt mục tiêu độ phủ: (1) kho phiên: giữ, khôi phục, xóa, tab khác xóa; (2) làm mới một lần khi N yêu cầu cùng `401`; (3) phân biệt `INVALID_CREDENTIALS` / `UNAUTHENTICATED` / `INVALID_REFRESH_TOKEN`, không lặp vô hạn khi lệnh làm mới bị từ chối, thử lại tối đa một lần; (4) logic chặn trang theo đăng nhập và vai trò, khu mặc định theo vai trò; (5) schema form (họ tên, email, số điện thoại chuẩn hóa, mật khẩu); (6) `isSafeInternalPath`; (7) khóa gửi trùng; (8) ánh xạ lỗi máy chủ sang ô trong form.

| | Phương án A | Phương án B |
|---|---|---|
| Công cụ | Vitest 5.1.0 + jsdom 31.0.1 + Testing Library (`@testing-library/react` 16.3.3, `@testing-library/dom` 10.4.2, `@testing-library/user-event` 14.6.12) | Như A **cộng** MSW 3.0.6 |
| Giả lập máy chủ | Adapter Axios tự viết (một hàm trả phản hồi theo kịch bản), không thêm gói | Dựng `setupServer` của MSW: yêu cầu thật đi qua Axios, MSW trả phản hồi |
| Hệ quả tốt | Ít gói nhất (5 gói dev); nhanh; hiểu hết mã test | Test thấy đúng đường dẫn, header, thân yêu cầu như thật (kể cả `Authorization`, số lần gọi `/auth/refresh`); gần với hành vi thật hơn; dùng lại được khi các tính năng sau có thêm API |
| Hệ quả xấu | Giả lập tay có thể lệch hành vi thật của Axios (cờ thử lại, phiên bản cấu hình) mà test vẫn xanh | Thêm một gói và một khái niệm mới (cú pháp handler); MSW 3 yêu cầu Node ≥22.12 (máy dev 24.19.0 thỏa) |
| Tương thích đã kiểm | Vitest 5.1.0 `peer vite ^6.4 … ^8`, Node ^22.12 hoặc ^24 | MSW 3.0.6 `engines` Node ≥22.12 |

**Quyết định (sinh viên, 2026-11-18): phương án A.** Vitest + jsdom + Testing Library; giả lập HTTP bằng adapter Axios tự viết; **không dùng MSW** (phương án B bị loại, không cài `msw`). Lệnh chạy: `npm test` (Vitest). Phạm vi test giữ nguyên danh sách (1)–(8) ở trên; không test giao diện, không đặt mục tiêu độ phủ.

## D8. Nền móng giao diện (P2, P4)

Chi tiết và bảng token ở `contracts/design-tokens.md` (P2: sinh viên duyệt làm bản dựng đầu, chỉnh sau khi xem ảnh chụp giai đoạn A; P4: tên tạm `Giao Nhanh`). Tóm tắt các điểm đáng chú ý:

- Font: **Be Vietnam Pro** qua gói `@fontsource/be-vietnam-pro` (tự lưu, không nhúng link ngoài), nạp tập `vietnamese` và `latin` (+ `latin-ext` nếu cần) ở trọng lượng 400, 500, 600, 700. Phương án thay: Inter bản biến thiên `@fontsource-variable/inter` 5.3.0 (có tập tiếng Việt).
- Chữ trắng trên `#EE4D2D` chỉ đạt **3,66:1** (đã tính theo công thức WCAG), không đạt 4,5:1 cho chữ nhỏ. Xử lý: tách màu thương hiệu `#EE4D2D` (dùng cho icon, thanh nhấn, chữ lớn ≥24px, vòng focus) khỏi màu hành động `#D1361A` (nền nút, liên kết; trắng trên nó **4,94:1**).
- Trang dev là một trang riêng trong `src/dev/`, không import từ trang thật.

## D9. Đếm ngược không tin đồng hồ máy khách

`CountdownTimer` nhận `expiresAt` (ISO UTC) và `serverNow` (ISO UTC) từ phản hồi máy chủ; lúc nhận, ghi `performance.now()` làm mốc, và tính thời gian còn lại bằng `expiresAt − (serverNow + (performance.now() − mốc))`. `performance.now()` là đồng hồ đơn điệu, không bị người dùng chỉnh giờ máy làm sai. Thiếu `serverNow` thì hiện trạng thái "chưa đồng bộ giờ máy chủ" (`--:--`), **không** rơi về `Date.now()`. Trạng thái: chờ đồng bộ, đang chạy, sắp hết (≤ 60 giây), đã hết hạn, lỗi đồng bộ. Ở tính năng này đếm ngược chỉ xuất hiện ở trang dev.

## D10. Trang dev không vào bản phát hành

Đường `/dev/thanh-phan` chỉ thêm vào bảng route khi `import.meta.env.DEV` là `true`; trang nạp bằng `import()` động ngay trong nhánh đó, nên Vite thay `DEV` bằng `false` ở `build` và loại nhánh chết. Kiểm: sau `npm run build`, tìm trong `dist/` chuỗi `thanh-phan` và tên một quán mẫu: phải **không có**.

## D11. Đối chiếu spec với hợp đồng identity-api

Không có chỗ nào **mâu thuẫn** buộc đổi backend. Các chỗ lệch hoặc cần nói rõ:

| # | Spec nói | Hợp đồng (`identity-api.md`, mã nguồn `RegistrationValidator`, `LoginRequest`) | Cách xử lý |
|---|----------|------------------------------------------------------------------------|------------|
| 1 | FR-007: họ tên ≤100, email ≤255 | Khớp: `fullName` ≤100 sau khi cắt khoảng trắng; `email` ≤255 | Giữ. Frontend cắt khoảng trắng hai đầu họ tên và email, rồi mới đếm độ dài |
| 2 | FR-005: đăng nhập kiểm email đúng định dạng | Đăng nhập chỉ đòi `email` và `password` không rỗng, `email` ≤255; **không** kiểm định dạng | Frontend kiểm chặt hơn máy chủ: chỉ chặn email vốn không thể tồn tại (đăng ký đã ép định dạng). Dùng đúng biểu thức của máy chủ `[^@\s]+@[^@\s.]+(\.[^@\s.]+)+` để không lệch; **không** dùng `z.email()` (quy tắc khác). Email của Admin có sẵn `admin@giaodoan.local` thỏa biểu thức |
| 3 | FR-007: mật khẩu 8–64 ký tự ASCII in được, không dấu cách, ≥1 chữ cái và ≥1 chữ số | Khớp (`!`…`~`) | Giữ; thông báo dùng đúng câu quy tắc của máy chủ |
| 4 | FR-007: số điện thoại bỏ khoảng trắng và dấu chấm rồi `0` + 9 chữ số | Khớp; máy chủ lưu 10 chữ số liền | Frontend chuẩn hóa trước rồi gửi dạng 10 chữ số |
| 5 | FR-018/FR-020: làm mới phiên khôi phục người dùng | Hợp đồng làm mới **không trả người dùng** và không có API "tôi là ai" | Lưu bản chụp người dùng ở `localStorage` (D3, P3, sinh viên đã duyệt 2026-11-18). Không phải mâu thuẫn, nhưng mở rộng nội dung `localStorage` so với "chỉ refresh token" mà sinh viên chốt trước đó |
| 6 | FR-020 (US5 kịch bản 5): một thông báo chung khi phiên hết hạn, kể cả tài khoản bị khóa | Làm mới trả `401 INVALID_REFRESH_TOKEN` (không tồn tại, hết hạn, hoặc thu hồi: **không phân biệt**, cùng thông điệp) hoặc `403 ACCOUNT_LOCKED`, hoặc `400 VALIDATION_ERROR` (thiếu `refreshToken`) | Cả ba mã → xóa phiên. Hai thông báo: `ACCOUNT_LOCKED` → "Tài khoản đã bị khóa"; hai mã còn lại → "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại". Spec đã được cập nhật cho khớp (US5 kịch bản 5, FR-020; sinh viên duyệt 2026-11-18) |
| 7 | US7: đăng xuất khi access token đã hết hạn | `/auth/logout` **không công khai**; Gateway trả `401 UNAUTHENTICATED` nếu token hết hạn hoặc đã bị thu hồi | Làm mới rồi thử lại một lần (D6). Token đã bị thu hồi thì làm mới cũng thất bại → phiên đã xóa ở máy, báo "chưa xác nhận" |
| 8 | Edge case: quá nhiều yêu cầu | Gateway trả `429 TOO_MANY_REQUESTS` (JSON bốn trường); `Retry-After` **không** nằm trong danh sách header CORS lộ ra | Hiển thị câu cố định "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"; không đọc `Retry-After` |
| 9 | Quy ước lỗi theo trường | `errors[].field` dùng đúng `fullName`, `email`, `phone`, `password` | Ánh xạ thẳng vào ô cùng tên; trường lạ → thông báo chung đầu form |
| 10 | CORS | Gateway cho phép nguồn `http://localhost:5173`, header `Authorization`, `Content-Type`, `X-Correlation-Id` (tính năng 009 thêm `Idempotency-Key`, xem specs/009-giao-dien-dat-hang-cod/research.md D127); preflight không bao giờ 401 | Dev server cổng 5173 `strictPort: true`; mở bằng `localhost` (không `127.0.0.1`). Muốn thử trên điện thoại thật qua mạng LAN thì phải thêm nguồn gốc vào `CORS_ALLOWED_ORIGINS` (cấu hình, không đổi mã) |
| 11 | Thời gian | Hợp đồng dùng giây (`expiresIn`), không chuỗi ngày | Frontend không dùng `expiresIn` để quyết định gì (D4) |

## D12. Form: react-hook-form + zod

- Schema đặt ở `features/auth/schemas.ts`, mỗi quy tắc một thông báo tiếng Việt cụ thể; `zodResolver` từ `@hookform/resolvers/zod`.
- Kiểm khi rời ô (`mode: "onTouched"`), sau đó kiểm lại mỗi lần gõ cho ô đã chạm.
- Lỗi máy chủ theo trường: `setError(field, { message })` rồi `setFocus` ô lỗi đầu tiên. Đăng nhập sai: `resetField("password")` + `setFocus("password")` + khung báo lỗi chung `role="alert"` (đúng chốt của sinh viên). Đăng ký lỗi: giữ mọi ô, chỉ xóa mật khẩu.
- Khóa gửi: `useMutation().isPending` và `formState.isSubmitting` đều khóa nút; nút hiện dấu hiệu đang xử lý.
- Thuộc tính trình duyệt: đăng nhập `autoComplete="username"` / `"current-password"`; đăng ký `name`, `email`, `tel`, `new-password`; `inputMode` đúng; nhãn `<label>` gắn `htmlFor`; ô mật khẩu có nút hiện/ẩn (`aria-pressed`, `aria-label`).
- API `setError`, `setFocus`, `resetField` là API chuẩn của react-hook-form (trang `get-started` không liệt kê; sẽ đối chiếu `react-hook-form.com/docs/useform` khi viết mã và ghi lại nếu khác).

## D13. Cấu trúc khung trang

`AuthLayout`: một cột giữa (tối đa ~420px), logo chữ, khối form viền mảnh (không bóng đậm), liên kết chuyển trang; 100dvh. `CustomerLayout`, `MerchantLayout`, `AdminLayout` chỉ là khung **tối giản** (thanh trên + nội dung) cho trang giữ chỗ ở tính năng này; thanh tab dưới, thanh bên được các tính năng sau thêm. Khu `/nha-hang/*` và `/quan-tri/*` không có trang nào khác ngoài trang giữ chỗ đã chốt; đường dẫn khác dưới hai tiền tố này hiện "không tìm thấy" sau khi qua chặn vai trò.

## D14. Dữ liệu mẫu cho trang dev

Bộ nhỏ có kiểu ở `src/mocks/` (4–6 quán, vài món mỗi quán) phủ: tên dài, quán tạm ngưng, món hết, món đang giảm giá, quán chưa có đánh giá, quán 1 và 2 loại hình. Tên quán/món tự đặt, không thương hiệu thật; ảnh là khung ảnh trung tính thống nhất (biểu tượng chén đĩa). Dữ liệu có thể mở rộng lên 12 quán ở tính năng trang chủ. Claude đưa bộ dữ liệu này cho sinh viên xem cùng ảnh chụp giai đoạn A (mục 11.1: "đưa sinh viên duyệt trước khi dựng trang").
