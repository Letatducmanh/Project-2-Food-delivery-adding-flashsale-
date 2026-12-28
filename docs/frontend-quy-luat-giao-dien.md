# Frontend: quy luật giao diện và sơ đồ trang – Đồ án 2

> **Cập nhật:** 2026-10-28; mục 1, 1.1, 1.2, 5.1, 5.2, 6, 9, 11.3 cập nhật 2026-11-19 theo kết quả tính năng `003-giao-dien-xac-thuc`; mục 5.1, 5.3, 9 cập nhật 2026-11-22 (tên thương hiệu **DishDy**, thành phần `Logo`). Dành cho Claude Code và sinh viên. Đọc file này **trước khi** làm bất cứ tính năng nào có giao diện (tính năng `003-giao-dien-xac-thuc` trở đi).
> Sinh viên không có kinh nghiệm frontend nên Claude Code làm phần lớn code giao diện; file này là hợp đồng về **trang nào, bố cục ra sao, trông thế nào, code theo quy ước nào**. Không tự bịa trang, màu, thư viện ngoài file này; muốn khác thì hỏi sinh viên.
> Nguồn: use case ở `docs/use-case-tong-hop.md`, kiến trúc ở `docs/ke-hoach-do-an-2.md`. Điểm còn đề xuất (chưa chốt) ghi rõ ở mục 9.

## 0. Quyết định đã chốt (2026-10-28)

| Hạng mục | Quyết định |
| --- | --- |
| Hình thức | **Một ứng dụng React duy nhất** (React + TypeScript + Vite), phân trang theo vai trò, phục vụ qua Nginx (đúng kế hoạch). **Chỉ làm web (chốt 2026-10-28, sinh viên quyết định): không làm app native, không làm PWA.** Giao diện vẫn **responsive**: khách xem được trên trình duyệt điện thoại lẫn máy tính |
| Phong cách | Gần **ShopeeFood**: tông cam đỏ, thẻ món và thẻ quán dày đặc thông tin, thanh tab dưới đáy trên điện thoại. Chỉ lấy *cảm giác*, **không** dùng logo, tên thương hiệu, hình ảnh hay chữ của ShopeeFood |
| Ưu tiên màn hình | **Khách hàng và khách vãng lai: trình duyệt điện thoại là chính** (thiết kế bố cục điện thoại trước, phóng to lên máy tính; đây vẫn là một website, không phải app). **Merchant và Admin: máy tính là chính** (có sidebar, bảng dữ liệu), vẫn xem được trên điện thoại ở mức đọc |
| Thư viện giao diện | **Tailwind CSS + shadcn/ui** (shadcn/ui là bộ thành phần xây trên Tailwind, chép mã vào dự án, không phải thư viện đóng gói). Icon: lucide-react |

> **Ghi chú tính năng 009 (đã duyệt 2026-12-08):** theo quyết định của sinh viên ngày 2026-12-07 và 2026-12-08, giao diện **chỉ làm cho web máy tính, cửa sổ khoảng 1280px**, kể cả phần khách xem quán và đặt hàng. Vì vậy, đến khi có quyết định khác:
> - bỏ qua yêu cầu responsive và duyệt ở bề rộng 390px tại mục 0 (dòng "Ưu tiên màn hình"), 3.1, 10 và 11;
> - không làm thanh tab dưới đáy, thanh giỏ nổi, nút dính đáy, vùng bấm 44px của bố cục điện thoại;
> - vẫn không làm app native, không làm PWA;
> - responsive làm sau nếu còn thời gian, và ghi vào phần hạn chế của báo cáo;
> - ảnh duyệt giao diện chỉ chụp ở khoảng 1280px.

## 1. Công nghệ và quy ước code frontend

**Bắt buộc dùng:** React + TypeScript (Vite), Tailwind CSS, shadcn/ui, Axios, React Query (TanStack Query), Nginx để phục vụ bản build.

**Đã đồng ý thêm:** React Router (định tuyến) và react-hook-form + zod (form và kiểm tra dữ liệu), sinh viên đồng ý 2026-11-18, đang dùng ở tính năng 003; lucide-react (icon), sinh viên đồng ý 2026-11-19: là bộ icon mặc định của shadcn/ui, đang dùng, không phải thư viện giao diện mới. **Chưa thêm:** thư viện STOMP cho WebSocket (đề xuất, cần sinh viên đồng ý khi làm tính năng thông báo). **Không thêm thư viện giao diện khác** (Material UI, Ant Design, Bootstrap…).

**Không đoán phiên bản và cách cấu hình**: Tailwind và shadcn/ui đổi cách cài đặt theo phiên bản. Tra tài liệu chính thức của đúng phiên bản đang dùng rồi ghi lại phiên bản vào repo.

### 1.1 Cấu trúc thư mục (theo thực tế tính năng 003, cập nhật 2026-11-19)

```text
frontend/
├── src/
│   ├── app/            # router, provider (React Query), guards/ (chặn trang), pages/ (không tìm thấy, không có quyền)
│   ├── components/ui/  # thành phần shadcn/ui (nút, thẻ, hộp thoại, bảng…)
│   ├── components/     # thành phần dùng chung của dự án (DishCard, PriceTag, StatusBadge…)
│   ├── dev/            # trang chỉ cho nhà phát triển (/dev/thanh-phan), không có trong bản build
│   ├── features/       # mỗi nghiệp vụ một thư mục: auth (đã có), restaurants, cart, orders, flash-sale, ...
│   │   └── <feature>/  # api/ (gọi API), hooks/, components/, pages/ (auth có thêm session/ giữ phiên đăng nhập)
│   ├── layouts/        # CustomerLayout, MerchantLayout, AdminLayout, AuthLayout
│   ├── lib/            # axios (http.ts), format tiền/ngày, status.ts (nhãn trạng thái), hằng số, biến môi trường
│   ├── mocks/          # dữ liệu mẫu có kiểu (quán, món) cho trang dev
│   ├── styles/         # theme.css: màu, font, bo góc (biến CSS), nguồn chuẩn giá trị thiết kế
│   └── test/           # tiện ích kiểm thử (adapter Axios giả, thiết lập Vitest)
```

### 1.2 Quy tắc code

- Mọi lời gọi API đi qua **một instance Axios** trỏ tới địa chỉ của API Gateway; không gọi thẳng service nào. Lỗi trả về theo định dạng chung của Gateway (đặc tả khi làm tính năng 001/002).
- Dữ liệu từ server lấy bằng **React Query** (không tự lưu vào `useState` rồi đồng bộ tay). Sau thao tác ghi thì làm mới đúng truy vấn liên quan.
- **Chặn trang theo vai trò** bằng một thành phần bảo vệ route: Guest vào trang cần đăng nhập thì chuyển sang đăng nhập rồi quay lại; sai vai trò thì hiện trang "không có quyền". Việc chặn ở frontend chỉ để trải nghiệm tốt; **bảo mật thật do Gateway và service**.
- Access token sống 15 phút, refresh token 7 ngày; frontend tự làm mới khi gặp 401 `UNAUTHENTICATED` (một lệnh làm mới dùng chung cho mọi yêu cầu đang chờ). **Cách lưu token đã chốt (ĐM-08, 2026-11-18):** access token chỉ giữ trong bộ nhớ; refresh token và bản chụp người dùng (id, email, họ tên, vai trò) lưu ở `localStorage`, khóa `giaodoan.session.v1`; không dùng cookie. Bản chụp người dùng chỉ để hiển thị nhanh, không là căn cứ bảo mật.
- **Không bao giờ** tin dữ liệu tính ở frontend cho việc tiền bạc: tổng tiền, giá, tồn kho, hạn mức đều lấy từ server; frontend chỉ hiển thị.
- Tất cả chữ trên giao diện bằng **tiếng Việt** (tên biến, file, route code bằng tiếng Anh; đường dẫn hiển thị cho người dùng xem mục 2).
- Mỗi trang xử lý đủ **4 trạng thái**: đang tải (khung xương/skeleton), rỗng (có hình minh họa và nút hành động), lỗi (thông báo và nút thử lại), thành công.
- Form: kiểm tra ở frontend để báo lỗi nhanh, nhưng **lỗi từ server luôn được hiển thị** (ví dụ "hết suất", "vượt hạn mức").

## 2. Sơ đồ trang theo vai trò

Đường dẫn là đề xuất để Claude Code dùng thống nhất. "UC" là use case phục vụ (xem `docs/use-case-tong-hop.md`).

### 2.1 Khách vãng lai và Khách hàng (điện thoại là chính)

Khung `CustomerLayout`.

| Đường dẫn | Trang | UC | Cần đăng nhập |
| --- | --- | --- | --- |
| `/` | Trang chủ: ô tìm kiếm, 12 loại hình quán, banner Flash Sale, danh sách quán | UC01, UC02, UC05 | Không |
| `/tim-kiem` | Kết quả tìm kiếm và bộ lọc (loại hình, khoảng giá, điểm đánh giá) | UC02 | Không |
| `/quan/:id` | Chi tiết quán: thông tin, thực đơn theo danh mục, tab đánh giá | UC03, UC04 | Không (thêm vào giỏ thì yêu cầu đăng nhập) |
| `/flash-sale` | Danh sách phiên Flash Sale đang và sắp diễn ra, đếm ngược | UC05, UC16 | Xem: Không; mua: Có |
| `/dang-nhap`, `/dang-ky` | Đăng nhập, đăng ký khách hàng | UC08, UC06 | Không |
| `/dang-ky-doi-tac` | Đăng ký đối tác nhà hàng (tuần 3 chỉ phần tài khoản) | UC07 | Không |
| `/quen-mat-khau` | Quên và đặt lại mật khẩu (Should) | UC09 | Không |
| `/gio-hang` | Giỏ hàng (một quán mỗi giỏ, ghi chú từng món) | UC13 | Có |
| `/thanh-toan` | Đặt hàng: chọn địa chỉ, COD hoặc VNPay, mã giảm giá (Could) | UC14, UC15, UC21 | Có |
| `/thanh-toan/ket-qua` | Kết quả thanh toán (trang hỏi payment-service, bỏ qua tham số `vnp_*`) | UC15 | Có |
| `/thanh-toan/cong-gia-lap` | Cổng thanh toán giả lập, chỉ dùng khi chạy chế độ Mock (tính năng 012) | UC15 | Có |
| `/don-hang` | Lịch sử đơn | UC19 | Có |
| `/don-hang/:id` | Chi tiết đơn, dòng thời gian trạng thái real-time, hủy đơn, viết đánh giá | UC18, UC19.1, UC17, UC20 | Có |
| `/thong-bao` | Danh sách thông báo | UC11 | Có |
| `/tai-khoan` | Hồ sơ, đổi mật khẩu | UC10 | Có |
| `/tai-khoan/dia-chi` | Địa chỉ giao hàng | UC12 | Có |

### 2.2 Chủ nhà hàng (máy tính là chính)

Khung `MerchantLayout` (thanh bên trái). Tiền tố `/nha-hang`. Merchant chưa được duyệt chỉ thấy trang trạng thái hồ sơ.

| Đường dẫn | Trang | UC |
| --- | --- | --- |
| `/nha-hang/ho-so` | Trạng thái hồ sơ (chờ duyệt, bị từ chối kèm lý do, nộp lại) | UC07, UC22 |
| `/nha-hang/tong-quan` | Tổng quan và báo cáo kinh doanh (lọc theo khoảng thời gian) | UC28 |
| `/nha-hang/thong-tin` | Thông tin quán, giấy tờ cơ sở, loại hình, nút mở/tạm ngưng nhận đơn | UC22, UC23.1 |
| `/nha-hang/mon-an` | Danh mục và món ăn, trạng thái duyệt, còn/hết món, tải giấy tờ món | UC24, UC23.2 |
| `/nha-hang/don-hang` | Đơn đến, xác nhận hoặc từ chối, cập nhật chuẩn bị, đang giao, đã giao | UC25, UC26 |
| `/nha-hang/flash-sale` | Đăng ký món vào phiên: chọn phiên, giá sale, số suất, hạn mức mỗi khách; xem trạng thái duyệt hoặc bị gỡ | UC27 |
| `/nha-hang/danh-gia` | Xem và phản hồi đánh giá (Could) | UC29 |
| `/nha-hang/tai-khoan` | Hồ sơ cá nhân | UC10 |

### 2.3 Quản trị viên (máy tính là chính)

Khung `AdminLayout`. Tiền tố `/quan-tri`.

| Đường dẫn | Trang | UC |
| --- | --- | --- |
| `/quan-tri/nha-hang` | Hàng chờ: hồ sơ mới và giấy mới của quán đã duyệt | UC31 |
| `/quan-tri/nha-hang/:id` | Chi tiết hồ sơ: xem giấy tờ, duyệt hoặc từ chối từng giấy và cả hồ sơ, từ chối phải kèm lý do | UC31 |
| `/quan-tri/mon-an` | Món chờ duyệt; món theo quán, lọc theo trạng thái, gỡ món vi phạm | UC32 |
| `/quan-tri/mon-an/:id` | Chi tiết món: duyệt, từ chối, gỡ món | UC32 |
| `/quan-tri/flash-sale` | Danh sách phiên; tạo, sửa, hủy phiên | UC34 |
| `/quan-tri/flash-sale/:id` | Đăng ký của một phiên: duyệt, từ chối | UC35 |
| `/quan-tri/hoan-tien` | Lệnh hoàn tiền theo trạng thái; chạy lại lệnh chưa hoàn được | UC40.2 |

Không làm trang tổng quan, người dùng, loại hình quán, đánh giá, đơn hàng và tài khoản, vì ngoài phạm vi đã cắt hoặc backend chưa có.

Admin đăng nhập cùng trang `/dang-nhap`; sau khi đăng nhập hệ thống chuyển theo vai trò (khách → `/`, Merchant → `/nha-hang/don-hang`, Admin → `/quan-tri/nha-hang`).

## 3. Bố cục khung trang

### 3.1 CustomerLayout (mobile-first)

```text
ĐIỆN THOẠI (< 768px)                     MÁY TÍNH (≥ 1024px)
┌───────────────────────┐                ┌──────────────────────────────────────────┐
│ Thanh trên: địa chỉ,  │                │ Thanh trên: logo, ô tìm kiếm, giỏ, thông  │
│ ô tìm kiếm            │                │ báo, tài khoản                            │
├───────────────────────┤                ├──────────────────────────────────────────┤
│                       │                │      Nội dung giữa, rộng tối đa ~1152px   │
│   Nội dung cuộn dọc   │                │      (lưới 2–4 cột cho thẻ quán/món)      │
│                       │                │                                          │
├───────────────────────┤                └──────────────────────────────────────────┘
│ Tab dưới: Trang chủ ·  │
│ Flash Sale · Đơn hàng ·│     Tab dưới chỉ có ở điện thoại; ở máy tính các mục này
│ Thông báo · Tài khoản  │     chuyển lên thanh trên.
└───────────────────────┘
```

- Nút hành động chính của trang (ví dụ "Thêm vào giỏ", "Đặt hàng") dính ở đáy màn hình điện thoại, **vùng bấm tối thiểu 44×44px**.
- Giỏ hàng có thanh tóm tắt nổi phía trên tab dưới khi giỏ không rỗng (số món, tổng tiền).

### 3.2 MerchantLayout và AdminLayout (desktop-first)

```text
┌────────────┬────────────────────────────────────────────────────┐
│ Thanh bên  │ Thanh trên: tên trang, thông báo, tài khoản          │
│ (menu theo ├────────────────────────────────────────────────────┤
│ mục 2.2    │ Nội dung: bảng dữ liệu, bộ lọc ở trên, nút hành động │
│ hoặc 2.3)  │ ở góc phải; hộp thoại xác nhận cho thao tác nguy hiểm │
└────────────┴────────────────────────────────────────────────────┘
```

- Trên điện thoại, thanh bên thu thành nút menu; bảng chuyển sang dạng danh sách thẻ.
- Thao tác không hoàn tác được (từ chối, gỡ món, khóa tài khoản, hủy phiên) **luôn** có hộp thoại xác nhận và ô nhập lý do bắt buộc nếu nghiệp vụ yêu cầu lý do.

### 3.3 AuthLayout

Màn hình đơn giản, một cột ở giữa: logo, form, liên kết chuyển giữa đăng nhập và đăng ký.

## 4. Bố cục các trang quan trọng (mô tả bằng chữ)

**Trang chủ `/` (điện thoại):** từ trên xuống: thanh tìm kiếm → lưới 12 loại hình (hình tròn nhỏ, 4 cột, vuốt ngang được) → dải Flash Sale (thẻ ngang cuộn được, có đếm ngược) → danh sách quán dạng thẻ dọc (ảnh trái, tên, loại hình, điểm sao, phí giao). Bộ lọc nhanh dạng chip cuộn ngang.

**Chi tiết quán `/quan/:id`:** ảnh bìa và logo, tên, điểm sao, giờ mở cửa, phí giao, trạng thái mở/tạm ngưng. Dưới là thanh chuyển danh mục dính ở đầu màn hình khi cuộn; mỗi món là một hàng (ảnh vuông bên phải, tên, mô tả hai dòng, giá, nút "+" tròn màu chính). Món hết hoặc quán tạm ngưng thì làm mờ và khóa nút. Tab "Đánh giá" cạnh tab "Thực đơn".

**Giỏ hàng và thanh toán:** giỏ gom theo quán duy nhất; mỗi dòng có ảnh nhỏ, tên, ô ghi chú, nút tăng giảm số lượng. Thanh toán là một cột: địa chỉ giao → phương thức (COD, VNPay) → tóm tắt tiền (tạm tính, phí giao, giảm giá, **tổng**) → nút đặt hàng dính đáy. Khi server báo giá hoặc món đã đổi, hiện hộp thoại nói rõ thay đổi trước khi cho đặt.

**Chi tiết đơn `/don-hang/:id`:** đầu trang là trạng thái hiện tại thật rõ; dòng thời gian dọc các bước (cập nhật real-time qua WebSocket); thông tin quán, món, tiền; nút hủy chỉ hiện khi quán chưa xác nhận; đơn VNPay chưa trả hiện đếm ngược hạn thanh toán và nút thanh toán lại (nếu được chốt).

**Flash Sale `/flash-sale`:** mỗi phiên là một khối có tên, đếm ngược đến lúc mở hoặc đóng (**tính từ giờ server, không tin đồng hồ máy khách**). Trong khối là thẻ món: ảnh, tên, giá sale to màu đỏ, giá gốc gạch ngang, phần trăm giảm, thanh tiến độ "đã giữ x/y suất", nút "Mua ngay".
- Bấm "Mua ngay": chọn số lượng bằng nút tăng giảm, **tối đa bằng hạn mức mỗi khách** của món; nếu hạn mức là 1 thì không hiện bộ chọn số lượng.
- Sau khi giữ suất thành công: chuyển thẳng sang màn hình thanh toán VNPay có **đếm ngược thời hạn giữ chỗ (H)**; hết hạn thì báo suất đã được hoàn lại.
- Thông báo lỗi nói rõ lý do: phiên chưa mở hoặc đã đóng, hết suất, bạn đã giữ suất món này, vượt hạn mức, món đã bị gỡ khỏi phiên, bạn thao tác quá nhanh (giới hạn tần suất).
- **Không** cập nhật tồn kho theo kiểu lạc quan ở frontend; luôn lấy số từ server (làm mới định kỳ hoặc qua `/topic/flash-sale`).

**Admin duyệt (nhà hàng, món, đăng ký Flash Sale):** bảng hàng chờ ở trên, bấm một dòng mở khung chi tiết bên phải (thông tin, giấy tờ xem trực tiếp), có hai nút "Duyệt" và "Từ chối" (từ chối bắt buộc nhập lý do).

**Merchant xử lý đơn `/nha-hang/don-hang`:** các tab theo trạng thái (Chờ xác nhận, Đang chuẩn bị, Đang giao, Lịch sử); đơn chờ xác nhận có **đếm ngược theo Y phút** vì hết hạn sẽ tự hủy; mỗi dòng hiện món và **ghi chú của khách** thật nổi bật.

## 5. Quy luật thiết kế

### 5.1 Màu sắc

| Vai trò | Gợi ý | Dùng cho |
| --- | --- | --- |
| Màu chính | Cam đỏ (gần `#EE4D2D`) | Nút chính, liên kết, tab đang chọn, biểu tượng nhấn |
| Màu nhấn Flash Sale | Đỏ đậm hơn màu chính, kèm nền tối cho đếm ngược | Giá sale, đếm ngược, huy hiệu "Flash Sale" |
| Nền | Trắng và xám rất nhạt (`gray-50`) | Nền trang và thẻ |
| Chữ | Xám đậm gần đen (chữ chính), xám trung (chữ phụ) | Văn bản |
| Thành công / cảnh báo / lỗi | Xanh lá, vàng cam, đỏ | Trạng thái, thông báo |

- Khai báo màu **một lần** thành biến theme của Tailwind/shadcn (theo hướng dẫn của đúng phiên bản), cả giao diện chỉ dùng biến đó. **Cấm** viết mã màu tùy ý trong thành phần.
- **Nguồn chuẩn giá trị thiết kế:** `frontend/src/styles/theme.css` (màu, font, bo góc, khoảng cách); `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md` giải thích lý do, bảng tương phản và kích thước điều khiển. Bảng trên chỉ là gợi ý ban đầu; khác nhau thì theo `theme.css`. Nền nút chính dùng `action` `#D1361A` (chữ trắng trên đó 4,94:1); `#EE4D2D` chỉ dùng cho logo, biểu tượng, chữ lớn từ 24px và vòng focus (chữ trắng trên đó chỉ 3,66:1).
- **Logo và tên thương hiệu (đổi 2026-11-22):** tên là **DishDy** (hằng số `BRAND_NAME` ở `frontend/src/lib/constants.ts`; `<title>` ở `frontend/index.html` phải khớp). Logo gồm hình xe máy giao hàng (`frontend/src/assets/logo-xe-may.png`) và wordmark: "Dish" màu chữ chính, "Dy" màu cam `--color-logo` (`#DF5900`, token riêng ở `theme.css`). **Màu `#DF5900` chỉ dùng cho chữ "Dy" của wordmark**, không đổi màu thương hiệu `#EE4D2D` hay màu nút `#D1361A`. Chữ `#DF5900` trên nền trắng chỉ khoảng 3,8:1 nên chỉ dùng ở cỡ chữ **từ 24px trở lên**; chỗ nhỏ hơn 24px dùng toàn chữ màu tối, không dùng cam. Nguồn hình xe máy: xem `docs/tham-chieu/anh-nguon.md`.
- Chỉ một màu chính. Không dùng gradient nhiều màu, không dùng tím/xanh dương làm màu chủ đạo, không dùng bóng đổ nặng.

### 5.2 Chữ và khoảng cách

- Font hỗ trợ tiếng Việt đầy đủ dấu (đã chốt **Be Vietnam Pro**, cài bằng gói `@fontsource/be-vietnam-pro`, không nhúng link ngoài). Cỡ chữ nội dung tối thiểu 14px trên điện thoại.
- Dùng thang khoảng cách của Tailwind (bội số của 4px). Góc bo vừa phải (thẻ khoảng 12px, nút khoảng 8px), thống nhất toàn bộ.
- Thẻ có viền mảnh hoặc bóng rất nhẹ; ưu tiên khoảng trắng hơn đường kẻ.

### 5.3 Thành phần dùng lại (tạo một lần, mọi trang dùng chung)

`DishCard`, `RestaurantCard`, `PriceTag` (giá, giá gốc gạch ngang), `QuantityStepper`, `StatusBadge` (theo mục 6), `CountdownTimer`, `EmptyState`, `ErrorState`, `PageSkeleton`, `ConfirmDialog` (có ô lý do), `DataTable` (có phân trang, lọc), `ImageWithFallback`, `Logo` (`frontend/src/components/brand/Logo.tsx`).

**Cách dùng `Logo`:** mọi chỗ hiển thị thương hiệu (thanh đầu trang các khung, `AuthLayout`, trang không có quyền, khung khôi phục phiên) dùng thành phần này, **không tự viết tên hay logo ở nơi khác**. Là liên kết về trang chủ (`to` đổi được, ví dụ `/nha-hang/ho-so`) với tên truy cập "DishDy, về trang chủ". Ba cỡ: `lg` (chữ 24px, "Dy" màu cam; chỗ rộng rãi), `sm` (chữ 20px, toàn chữ tối), `auto` (`sm` dưới 640px, `lg` từ 640px; dùng cho thanh đầu trang vì điện thoại hẹp còn phải chứa nút bên phải). Hình xe máy là trang trí (alt rỗng, aria-hidden, có width/height).

### 5.4 Định dạng hiển thị

- **Tiền:** số nguyên đồng, hiển thị `45.000₫` (dùng `Intl.NumberFormat('vi-VN')`), không bao giờ hiện số thập phân.
- **Thời gian:** server trả UTC; hiển thị theo múi giờ `Asia/Ho_Chi_Minh`, dạng `dd/MM/yyyy HH:mm`; thời gian gần thì "5 phút trước".
- **Điểm đánh giá:** một chữ số thập phân và biểu tượng sao, kèm số lượt (`4,5 (120)`).

### 5.5 Hình ảnh, biểu tượng, trợ năng

- Ảnh món và quán luôn có `alt`, có ảnh thay thế khi lỗi, tải lười (lazy) ngoài màn hình đầu. Không dùng ảnh thương hiệu thật của bên thứ ba.
- Biểu tượng dùng bộ lucide-react; **không dùng emoji thay icon**.
- Mọi nút và ô nhập thao tác được bằng bàn phím, có nhãn; độ tương phản chữ đạt mức đọc rõ.

## 6. Trạng thái và nhãn tiếng Việt

Dùng thống nhất, không tự đặt nhãn khác. Giá trị bên trái đúng như trong cơ sở dữ liệu.

**Nguồn chuẩn trong code:** `frontend/src/lib/status.ts` giữ ánh xạ giá trị → nhãn và tông màu huy hiệu (bảng dưới chưa có cột tông; màu của từng tông nằm ở `frontend/src/styles/theme.css`). Khác nhau thì theo `status.ts`.

**Trạng thái đơn (`orders.status`)**

| Giá trị | Nhãn | Màu huy hiệu |
| --- | --- | --- |
| `PENDING_PAYMENT` | Chờ thanh toán | vàng cam |
| `PENDING_CONFIRMATION` | Chờ quán xác nhận | vàng cam |
| `CONFIRMED` | Quán đã xác nhận | xanh dương nhạt |
| `PREPARING` | Đang chuẩn bị | xanh dương nhạt |
| `DELIVERING` | Đang giao | xanh dương |
| `COMPLETED` | Hoàn tất | xanh lá |
| `CANCELLED` | Đã hủy | xám |

**Lý do hủy (`orders.cancel_reason`):** `CUSTOMER_CANCELLED` "Bạn đã hủy đơn"; `RESTAURANT_REJECTED` "Quán đã từ chối đơn"; `PAYMENT_FAILED` "Thanh toán thất bại"; `PAYMENT_TIMEOUT` "Quá hạn thanh toán"; `CONFIRMATION_TIMEOUT` "Quán không xác nhận kịp".

**Trạng thái duyệt (nhà hàng, món):** `PENDING` "Chờ duyệt"; `APPROVED` "Đã duyệt"; `REJECTED` "Bị từ chối"; `REMOVED` "Đã bị gỡ" (món: gỡ vì vi phạm).

**Trạng thái đăng ký Flash Sale (`flash_sale_items.status`):** `PENDING` "Chờ duyệt"; `APPROVED` "Được bán"; `REJECTED` "Bị từ chối"; `REMOVED` "Đã gỡ khỏi phiên". Phiên (`flash_sale_sessions.status`): `SCHEDULED` "Sắp diễn ra"; `ACTIVE` "Đang diễn ra"; `ENDED` "Đã kết thúc"; `CANCELLED` "Đã hủy".

**Thanh toán (`payments.status`):** `PENDING` "Chờ thanh toán"; `PAID` "Đã thanh toán"; `FAILED` "Thất bại"; `CANCELLED` "Đã hủy"; `REFUNDED` "Đã hoàn tiền".

**Hoàn tiền (`refunds.status`, thêm ở tính năng 012):** `PENDING` "Đang hoàn tiền" (thông tin nhạt); `SUCCESS` "Đã hoàn tiền" (thông tin nhạt); `FAILED` "Chưa hoàn được" (lỗi). Nhãn và tông nằm ở domain `refund` của `frontend/src/lib/status.ts`.

**Mở cửa của quán (`restaurants.operating_status`, thêm ở tính năng 009):** `OPEN` "Đang mở" (xanh lá); `PAUSED` "Tạm nghỉ" (xám). Quán tạm nghỉ vẫn xem được thực đơn nhưng nút "Thêm" bị khóa.

**Thanh toán của đơn (`orders.payment_status`, thêm ở tính năng 009):** `UNPAID` "Chưa thanh toán" (vàng cam); `PAID` "Đã thanh toán" (xanh lá); `REFUNDED` "Đã hoàn tiền" (xanh dương nhạt). Đơn COD **không** hiện nhãn này (chỉ hiện phương thức), vì tiền thu khi giao nên "Chưa thanh toán" gây hiểu nhầm (specs/009-giao-dien-dat-hang-cod/data-model.md, `orderPayment`).

**Phương thức thanh toán (`orders.payment_method`, thêm ở tính năng 009):** `COD` "Thanh toán khi nhận hàng (COD)"; `VNPAY` "VNPay". Hiện bằng chữ thường, không phải huy hiệu (`PAYMENT_METHOD_LABELS` trong `status.ts`). Giao diện khách chọn COD hoặc VNPay (012).

## 7. Thời gian thực

- Thông báo cá nhân qua WebSocket (STOMP) tới `/user/{id}/queue/notifications`; thông báo mở phiên Flash Sale chung qua `/topic/flash-sale`. Kết nối **một lần** cho cả ứng dụng sau khi đăng nhập, tự nối lại khi mất mạng.
- Khi nhận sự kiện đổi trạng thái đơn, làm mới truy vấn React Query của đơn đó thay vì tự sửa dữ liệu cục bộ.
- Chuông thông báo hiện số chưa đọc (lấy từ server).

## 8. Không làm app và PWA

Đồ án chỉ có website (một ứng dụng React phục vụ qua Nginx). Không làm app native (React Native, Flutter), không làm PWA, không làm chế độ offline. Nếu sau này cần bản app thì đó là hướng phát triển, không nằm trong 12 tuần. Phần phụ thuộc điện thoại duy nhất cần làm là giao diện **responsive** (mục 3).

## 9. Điểm chưa chốt (hỏi sinh viên, không tự quyết)

Đã chốt khỏi mục này (2026-11-18 đến 2026-11-19): nơi lưu token (mục 1.2), React Router, react-hook-form + zod và lucide-react (mục 1). Thư viện STOMP chưa thêm (mục 1).

1. **Thanh toán lại đơn VNPay chưa trả** từ trang chi tiết đơn (xem mục 7 của `use-case-tong-hop.md`).
2. **Biểu tượng thương hiệu chính thức:** tên đã chốt **DishDy** và đã có logo (hình xe máy + wordmark, mục 5.1, 5.3). Favicon hiện là **bản tạm** (`frontend/public/favicon.svg`: ô cam `#EE4D2D` với biểu tượng Soup của lucide-react); chờ sinh viên cung cấp biểu tượng chính thức.
3. **Nguồn ảnh món và ảnh quán** cho dữ liệu mẫu (mục 11.1): sinh viên tự chụp hoặc lấy ảnh miễn phí bản quyền; chưa có bộ ảnh nào.
4. **Ảnh tham chiếu** (mục 11.2): sinh viên tự chụp màn hình và bỏ vào `docs/tham-chieu/`; chưa có.

## 10. Luật dành cho AI khi làm giao diện

- Chỉ làm trang có trong mục 2, đúng đường dẫn và đúng khung trang. Muốn thêm hoặc đổi trang thì hỏi trước.
- Dùng đúng màu, font, thành phần ở mục 5; nhãn tiếng Việt ở mục 6.
- Không dùng thư viện giao diện ngoài shadcn/ui; không viết CSS tùy ý khi Tailwind làm được; không chép bố cục, hình ảnh, logo hay chữ của ShopeeFood hay ứng dụng khác.
- Không để giao diện trông "mẫu chung": không nền gradient tím, không thẻ lơ lửng bóng đổ đậm, không emoji làm icon, không văn bản giả kiểu "Lorem ipsum".
- Mọi trang đều có đủ 4 trạng thái (mục 1.2) và dùng được bằng ngón tay cái trên điện thoại.
- Mỗi tính năng giao diện xong phải **chạy được và được kiểm tra bằng mắt ở hai kích thước**: điện thoại (khoảng 390px rộng) và máy tính (khoảng 1280px rộng). Báo cho sinh viên cách mở xem.
- Không tin giờ máy khách, không tính tiền ở frontend (mục 1.2).
- **Đọc và làm theo mục 11 (chống giao diện kiểu AI)**: dữ liệu mẫu thật, ảnh tham chiếu, quy trình chụp màn hình, tiêu chí kiểm bằng mắt.

## 11. Chống giao diện kiểu AI

Mục này thêm vào ngày 2026-10-28. Các luật ở mục 5 và 10 chỉ ngăn được lỗi dễ thấy; giao diện trông "thật" hay "rác AI" phần lớn do **dữ liệu, quy trình làm và con mắt người duyệt**. Các con số kích thước dưới đây là **đề xuất khởi đầu**, sinh viên có thể chỉnh theo ảnh tham chiếu.

### 11.1 Dữ liệu mẫu thật (bắt buộc)

Giao diện đầy "Món 1, Món 2", giá `100`, ảnh xám, tên dài 3 ký tự sẽ luôn trông rác. Mọi trang phải được dựng và kiểm tra với dữ liệu giống thật:

- **Quán:** tối thiểu 12 quán, phủ đủ 12 loại hình. Tên quán tự đặt, nghe như quán thật nhưng **không dùng tên thương hiệu có thật** (không KFC, Highlands, Phúc Long…). Có địa chỉ, phí giao (0 đến 25.000₫), điểm sao (3,8 đến 4,9) và số lượt đánh giá khác nhau.
- **Món:** mỗi quán 8–12 món, chia 2–4 danh mục (Món chính, Món thêm, Đồ uống…). Tên món tiếng Việt thật (bún bò Huế, cơm tấm sườn bì chả, trà sữa trân châu đường đen…), mô tả một dòng ngắn, giá là bội số của 1.000₫ trong khoảng 15.000₫–150.000₫.
- **Trường hợp biên phải có trong dữ liệu mẫu:** tên món rất dài; quán tạm ngưng; món hết; món đang giảm giá; quán chưa có đánh giá nào; quán có 1 loại hình và quán có 2 loại hình; đơn ở **đủ 7 trạng thái** và có đơn bị hủy với từng lý do; phiên Flash Sale sắp diễn ra, đang diễn ra và đã kết thúc; suất Flash Sale còn nhiều, sắp hết, hết hẳn, món đã bị gỡ khỏi phiên.
- **Ảnh:** dùng ảnh thật của món. Sinh viên tự chụp, hoặc dùng ảnh miễn phí bản quyền (ví dụ Unsplash, Pexels) và ghi nguồn vào `docs/tham-chieu/anh-nguon.md`. **Tải về lưu trong dự án, không nhúng link ảnh của trang khác**, không lấy ảnh từ ShopeeFood, GrabFood hay trang quán thật. Chưa có ảnh thì dùng khung ảnh trung tính thống nhất (một màu nền nhạt và biểu tượng chén đĩa), **không** dùng ảnh ngẫu nhiên không liên quan.
- **Cách tạo:** khi backend chưa có, đặt dữ liệu mẫu có kiểu (TypeScript) trong `frontend/src/mocks/` và để các trang đọc qua cùng lớp API như thật (dễ thay bằng API sau). Khi backend đã có, dữ liệu mẫu nạp vào database bằng script riêng cho môi trường dev, **không** nằm trong migration `V1`, `V2`.
- Claude Code tạo dữ liệu mẫu và đưa cho sinh viên duyệt trước khi dựng trang.

### 11.2 Ảnh tham chiếu

- Sinh viên chụp màn hình vài trang của ứng dụng mà mình thích (ShopeeFood hoặc app tương tự) và đặt vào `docs/tham-chieu/`, đặt tên có số thứ tự và loại màn hình, ví dụ `01-trang-chu-dien-thoai.png`, `02-chi-tiet-quan-dien-thoai.png`, `03-gio-hang-dien-thoai.png`, `04-flash-sale-dien-thoai.png`, `05-trang-chu-may-tinh.png`.
- Trước khi làm một trang, Claude Code **xem ảnh tham chiếu tương ứng** và viết vào `docs/tham-chieu/ghi-chu.md` những gì rút ra, **bằng chữ**: mật độ thẻ, cỡ chữ tương đối của tên, giá và chữ phụ, vị trí nút chính, cách chia nhóm. Sinh viên đọc và sửa ghi chú trước khi Claude làm.
- Ảnh tham chiếu chỉ để hiểu **bố cục và cảm giác**. Không chép hình ảnh, logo, chữ, biểu tượng hay mã của ứng dụng đó (mục 10).

### 11.3 Quy trình làm giao diện

**Giai đoạn A: nền móng (làm trước, sinh viên duyệt rồi mới sang B).**
1. Khai báo màu, font, bo góc, khoảng cách thành biến theme (đã dựng ở `frontend/src/styles/theme.css`, nguồn chuẩn; ánh xạ nhãn trạng thái ở `frontend/src/lib/status.ts`).
2. Dựng 6–8 thành phần cốt lõi: nút, thẻ món, thẻ quán, giá (`PriceTag`), huy hiệu trạng thái, ô nhập, hộp thoại xác nhận, đếm ngược.
3. Dựng một trang chỉ dành cho nhà phát triển (ví dụ `/dev/thanh-phan`, **không** có ở bản demo) hiển thị mọi thành phần ở mọi trạng thái bằng dữ liệu mẫu thật.
4. Chụp màn hình trang này ở 390px và 1280px rộng, đưa sinh viên xem.

**Giai đoạn B: từng trang.** Mỗi trang đi qua đủ các bước:
1. Đọc mục liên quan của file này và ảnh tham chiếu, viết ghi chú (mục 11.2).
2. Dựng trang bằng thành phần của giai đoạn A, với dữ liệu mẫu thật.
3. Chạy giao diện lên và **chụp màn hình ở hai kích thước** (khoảng 390px và khoảng 1280px rộng), cả 4 trạng thái nếu làm được.
4. So với ảnh tham chiếu và checklist mục 11.4. Tự liệt kê **ít nhất 3 điểm chưa tốt** và sửa chúng, rồi chụp lại.
5. Báo sinh viên: ảnh chụp, những gì đã sửa, những gì còn nghi ngờ.

**Nếu Claude Code không có công cụ chụp màn hình trình duyệt**, phải nói rõ với sinh viên và nhờ sinh viên gửi ảnh chụp. **Cấm** tuyên bố "giao diện đã đẹp" hay "đúng thiết kế" khi chưa nhìn thấy ảnh chụp thật.

### 11.4 Tiêu chí kiểm bằng mắt

Mỗi trang phải qua checklist này (cả ở điện thoại và máy tính).

**Thứ tự thị giác**
- Mỗi màn hình có **đúng một** hành động chính nổi bật nhất (nút màu chính). Các nút còn lại là nút phụ (viền hoặc chữ).
- Mắt tìm được thông tin quan trọng nhất trong 2 giây: ở thẻ món là tên và giá; ở thẻ quán là tên, điểm sao, phí giao; ở Flash Sale là giá sale và đếm ngược.

**Mật độ** (đề xuất)
- Màn đầu của danh sách quán trên điện thoại (390px) thấy được ít nhất **2 thẻ quán đầy đủ**.
- Hàng món trên điện thoại: ảnh vuông khoảng 80–96px, cao cả hàng khoảng 96–120px. Không để thẻ phình to chỉ vì khoảng trắng thừa.
- Tên món tối đa 2 dòng rồi cắt bằng "…". Mô tả tối đa 2 dòng.

**Chữ và giá**
- Cỡ chữ có thứ bậc rõ: tên > giá phụ > mô tả. Giá sale lớn và đậm hơn một cấp so với giá gốc; giá gốc nhỏ, xám, gạch ngang.
- Chữ phụ không nhỏ hơn **12px**; chữ nội dung không nhỏ hơn **14px**.
- Chữ trắng trên nền màu chính (cam đỏ) có thể thiếu tương phản ở cỡ nhỏ. Kiểm tra bằng công cụ đo độ tương phản; nếu chữ nhỏ không đạt thì dùng sắc cam đỏ **đậm hơn** làm nền nút hoặc dùng chữ lớn, đậm.

**Khoảng trắng và căn lề**
- Đệm trong thẻ khoảng 12–16px; khoảng giữa các thẻ khoảng 8–12px; **mọi thẻ cùng loại dùng cùng một cặp số**.
- Mọi nội dung của một trang thẳng hàng theo cùng lề trái (trừ khi có chủ đích). Không có khoảng trắng to bất thường giữa hai khối.

**Màu**
- Màu chính chỉ chiếm phần nhỏ diện tích (khoảng dưới 10%), dành cho hành động và điểm nhấn; nền chủ yếu là trắng và xám nhạt.
- Cùng một loại trạng thái luôn cùng một màu ở mọi trang (theo bảng mục 6).

**Nhất quán**
- Cùng loại thành phần cùng kích thước, cùng bo góc, cùng khoảng cách ở mọi trang. Không có trang nào "tự chế" nút hay thẻ riêng.

**Dấu hiệu "rác AI" phải tránh**
- Hàng 3 thẻ thống kê giống hệt nhau (số to, icon trong vòng tròn) đặt ở đầu mọi trang quản trị.
- Tiêu đề gradient, nền mờ kính (glassmorphism), bóng phát sáng.
- Mọi thứ căn giữa, mọi khối là thẻ bo tròn lớn có bóng, thẻ lồng trong thẻ.
- Icon nằm trong ô tròn nền nhạt cho **mọi** mục; lưới 3 cột bằng nhau cho mọi nội dung.
- Văn phong quảng cáo ("Trải nghiệm ẩm thực tuyệt vời", "Khám phá hương vị"), dấu chấm than thừa, câu chữ dài dòng.
- Trang quản trị có thể gọn và đặc như công cụ làm việc (bảng, bộ lọc, hành động) thay vì trang trí.

**Chữ trên giao diện (microcopy)**
- Ngắn, đời thường, đúng giọng ứng dụng giao đồ ăn: "Thêm vào giỏ", "Đặt hàng", "Quán đang nghỉ", "Hết món", "Còn 12 suất". Thông báo lỗi nói rõ chuyện gì xảy ra và làm gì tiếp, không nói chung chung ("Đã có lỗi xảy ra").

**Trạng thái đủ bộ**
- Mỗi trang đã thử với dữ liệu biên ở mục 11.1: tên dài, hết món, quán nghỉ, không có đánh giá, danh sách rỗng, lỗi mạng, đang tải.

### 11.5 Phản hồi của sinh viên

- Khi thấy chỗ chưa ổn, sinh viên gửi **ảnh chụp kèm một câu mô tả** (ví dụ "khoảng cách giữa các thẻ quá rộng", "giá nhỏ quá, khó thấy"). Claude Code sửa **mọi chỗ cùng loại** trong dự án, không chỉ chỗ được chỉ.
- Lỗi giao diện nào bị nhắc **từ lần thứ hai** thì Claude Code đề xuất thêm một dòng vào mục 11.4 để lần sau không lặp lại; sinh viên duyệt rồi mới thêm.
