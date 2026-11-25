# Frontend: giao diện web Đồ án 2

Ứng dụng React (Vite + TypeScript + Tailwind CSS + shadcn/ui) cho hệ thống giao đồ ăn tích hợp Flash Sale. Tính năng hiện có: `003-giao-dien-xac-thuc` (nền móng giao diện, sau đó các trang đăng nhập, đăng ký). Phiên bản các gói: `docs/phien-ban-cong-nghe.md` mục 6.

## Chạy

```text
cd frontend
npm install
copy .env.example .env.local      # Windows; rồi chỉnh VITE_API_BASE_URL nếu cần
npm run dev                       # http://localhost:5173
npm test                          # test logic (Vitest)
npm run lint
npm run build                     # bản phát hành vào dist/
npm run preview
```

- Mở bằng **`http://localhost:5173`**, không dùng `127.0.0.1`: API Gateway chỉ cho phép CORS từ `http://localhost:5173`. Cổng 5173 được giữ cố định (`strictPort`).
- Trang dev `/dev/thanh-phan` (mọi thành phần ở mọi trạng thái) chỉ có ở `npm run dev`, **không** có trong bản build.
- `VITE_API_BASE_URL` mặc định `http://localhost:8080` (Gateway). `.env.local` không vào Git.

## Chụp ảnh kiểm tra giao diện

Dùng công cụ trình duyệt Playwright: chạy `npm run dev`, đổi cỡ cửa sổ 390×844 rồi 1280×800, mở trang và chụp toàn trang. Ảnh lưu ở `specs/003-giao-dien-xac-thuc/screenshots/` (trong thư mục kho mã). Quy trình đầy đủ: đầu `specs/003-giao-dien-xac-thuc/tasks.md`.

## Tài liệu

Kế hoạch, hợp đồng, cách kiểm từng user story: [`specs/003-giao-dien-xac-thuc/quickstart.md`](../specs/003-giao-dien-xac-thuc/quickstart.md). Quy luật giao diện: `docs/frontend-quy-luat-giao-dien.md`.
