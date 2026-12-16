import { CircleAlert, CircleCheck, Info, SearchX, ShoppingCart, Trash2 } from "lucide-react"
import { useState, type ReactNode } from "react"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import { CountdownTimer } from "@/components/CountdownTimer"
import { DishCard } from "@/components/DishCard"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { FormField } from "@/components/FormField"
import { PageSkeleton } from "@/components/PageSkeleton"
import { Pagination } from "@/components/Pagination"
import { PasswordField } from "@/components/PasswordField"
import { PriceTag } from "@/components/PriceTag"
import { QuantityStepper } from "@/components/QuantityStepper"
import { RestaurantCard } from "@/components/RestaurantCard"
import { StatusBadge } from "@/components/StatusBadge"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { PaymentCountdown } from "@/features/payments/components/PaymentCountdown"
import { RefundCard } from "@/features/payments/components/RefundCard"
import { BRAND_NAME } from "@/lib/constants"
import { formatMoney } from "@/lib/format"
import { CANCEL_REASON_LABELS, STATUS_DOMAIN_TITLES, STATUS_MAP, type StatusDomain } from "@/lib/status"
import { mockDishes } from "@/mocks/dishes"
import { mockRestaurants } from "@/mocks/restaurants"
import sampleLogo from "@/assets/logo-xe-may.png"

// Trang chỉ dành cho nhà phát triển: chỉ nạp khi import.meta.env.DEV (xem app/router.tsx), không có trong bản build.

type ButtonVariant = "default" | "outline" | "ghost" | "destructive" | "link"

const VARIANTS: { variant: ButtonVariant; label: string; text: string; shortText: string; icon?: ReactNode }[] = [
  { variant: "default", label: "Chính", text: "Đặt hàng", shortText: "Duyệt" },
  { variant: "outline", label: "Phụ (viền)", text: "Đặt hàng", shortText: "Duyệt" },
  { variant: "ghost", label: "Chữ không viền", text: "Đặt hàng", shortText: "Duyệt" },
  {
    variant: "destructive",
    label: "Nguy hiểm (nền đỏ sẫm, kèm biểu tượng và nhãn cụ thể)",
    text: "Xóa món này",
    shortText: "Xóa",
    icon: <Trash2 aria-hidden="true" />,
  },
  { variant: "link", label: "Liên kết", text: "Đặt hàng", shortText: "Duyệt" },
]

// Hai trạng thái "di chuột" và "focus" ép bằng lớp để nhìn tĩnh được; thao tác thật vẫn dùng chuột/bàn phím.
const FORCE_HOVER: Record<ButtonVariant, string> = {
  default: "bg-action-hover",
  outline: "bg-background",
  ghost: "bg-muted",
  destructive: "bg-destructive-action-hover",
  link: "text-action-hover underline",
}
const FORCE_FOCUS = "outline-2 outline-offset-2 outline-ring"

// Giờ máy chủ cố định cho mẫu đếm ngược; hạn tính từ đó (không dùng giờ máy khách).
const SERVER_NOW = "2026-11-18T10:00:00Z"
const COUNTDOWN_CASES: { title: string; props: { expiresAt?: string; serverNow?: string; syncError?: boolean } }[] = [
  { title: "Chờ đồng bộ giờ máy chủ", props: { expiresAt: "2026-11-18T10:12:34Z" } },
  { title: "Đang chạy (12:34)", props: { expiresAt: "2026-11-18T10:12:34Z", serverNow: SERVER_NOW } },
  { title: "Đang chạy, từ 1 giờ (hh:mm:ss)", props: { expiresAt: "2026-11-18T11:25:10Z", serverNow: SERVER_NOW } },
  { title: "Sắp hết (≤ 60 giây)", props: { expiresAt: "2026-11-18T10:00:58Z", serverNow: SERVER_NOW } },
  { title: "Đã hết hạn", props: { expiresAt: "2026-11-18T09:59:00Z", serverNow: SERVER_NOW } },
  { title: "Lỗi đồng bộ giờ", props: { expiresAt: "2026-11-18T10:12:34Z", syncError: true } },
]

function Section({ id, title, note, children }: { id: string; title: string; note?: string; children: ReactNode }) {
  return (
    <section id={id} aria-labelledby={`${id}-title`} className="flex flex-col gap-4 border-t border-border pt-6">
      <div className="flex flex-col gap-1">
        <h2 id={`${id}-title`} className="text-xl leading-7 font-semibold">
          {title}
        </h2>
        {note ? <p className="text-sm leading-5 text-foreground-muted">{note}</p> : null}
      </div>
      {children}
    </section>
  )
}

function Sample({ label, children, className }: { label: string; children: ReactNode; className?: string }) {
  return (
    <div className={className ?? "flex flex-col items-start gap-2"}>
      <p className="text-sm leading-5 font-medium text-foreground-muted">{label}</p>
      {children}
    </div>
  )
}

type DialogKind = null | "plain" | "reason" | "pending" | "error"

export default function DevComponentsPage() {
  const [dialog, setDialog] = useState<DialogKind>(null)
  const [countdownKey, setCountdownKey] = useState(0)
  const [quantity, setQuantity] = useState(2)
  const [page, setPage] = useState(5)
  const restaurantById = Object.fromEntries(mockRestaurants.map((r) => [r.id, r]))

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-8 px-4 py-6 sm:px-6">
      <header className="flex flex-col gap-1">
        <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Thành phần giao diện: {BRAND_NAME}</h1>
        <p className="text-sm leading-5 text-foreground-muted">
          Trang chỉ có ở bản phát triển (npm run dev), không có trong bản build. Dữ liệu mẫu tự đặt, không dùng thương hiệu thật.
        </p>
      </header>

      <Section
        id="nut"
        title="Nút"
        note="Cao 44px (mặc định), 48px (lg, nút chính dính đáy), 36px (sm, chỉ khu chủ nhà hàng/quản trị trên máy tính). Di chuột và focus được ép bằng lớp để xem tĩnh."
      >
        {VARIANTS.map(({ variant, label, text, shortText, icon }) => (
          <div key={variant} className="flex flex-col gap-3 rounded-card border border-border bg-surface p-3">
            <p className="text-sm leading-5 font-semibold">{label}</p>
            <div className="grid grid-cols-2 items-end gap-3 sm:grid-cols-5">
              <Sample label="Bình thường">
                <Button variant={variant}>
                  {icon}
                  {text}
                </Button>
              </Sample>
              <Sample label="Di chuột">
                <Button variant={variant} className={FORCE_HOVER[variant]}>
                  {icon}
                  {text}
                </Button>
              </Sample>
              <Sample label="Focus bàn phím">
                <Button variant={variant} className={FORCE_FOCUS}>
                  {icon}
                  {text}
                </Button>
              </Sample>
              <Sample label="Đang xử lý">
                <Button variant={variant} loading>
                  {icon}
                  {text}
                </Button>
              </Sample>
              <Sample label="Khóa">
                <Button variant={variant} disabled>
                  {icon}
                  {text}
                </Button>
              </Sample>
            </div>
            <div className="grid grid-cols-3 items-end gap-3">
              <Sample label="sm 36px">
                <Button variant={variant} size="sm">
                  {icon}
                  {shortText}
                </Button>
              </Sample>
              <Sample label="mặc định 44px">
                <Button variant={variant}>
                  {icon}
                  {shortText}
                </Button>
              </Sample>
              <Sample label="lg 48px">
                <Button variant={variant} size="lg">
                  {icon}
                  {shortText}
                </Button>
              </Sample>
            </div>
          </div>
        ))}
      </Section>

      <Section id="o-nhap" title="Ô nhập và ô mật khẩu" note="Cao 44px, chữ 16px; lỗi hiện dưới đúng ô.">
        <div className="grid gap-4 md:grid-cols-2">
          <FormField id="dev-trong" label="Email" placeholder="ten@vi-du.com" />
          <FormField id="dev-goi-y" label="Số điện thoại" placeholder="0901234567" hint="Gồm 10 chữ số, bắt đầu bằng 0" />
          <FormField id="dev-da-nhap" label="Họ và tên" defaultValue="Nguyễn Thị Minh Anh" />
          <FormField id="dev-focus" label="Ô đang focus (ép)" defaultValue="Đang nhập…" className={FORCE_FOCUS} />
          <FormField
            id="dev-loi"
            label="Email"
            defaultValue="minhanh@vi-du"
            error="Email không đúng định dạng"
          />
          <FormField id="dev-khoa" label="Họ và tên" defaultValue="Không sửa được" disabled />
          <PasswordField
            id="dev-mat-khau"
            label="Mật khẩu"
            defaultValue="Matkhau123"
            hint="Dài 8–64 ký tự, có ít nhất một chữ cái và một chữ số"
          />
          <PasswordField
            id="dev-mat-khau-loi"
            label="Mật khẩu"
            defaultValue="abc"
            error="Mật khẩu dài 8–64 ký tự, có ít nhất một chữ cái và một chữ số"
          />
        </div>
      </Section>

      <Section id="gia" title="Giá" note="Số nguyên đồng, định dạng 45.000₫. Phần trăm giảm chỉ để hiển thị.">
        <div className="grid gap-4 sm:grid-cols-2">
          <Sample label="Giá thường, cỡ lớn">
            <PriceTag amount={45000} />
          </Sample>
          <Sample label="Giá thường, cỡ nhỏ">
            <PriceTag amount={45000} size="sm" />
          </Sample>
          <Sample label="Đang giảm giá, cỡ lớn">
            <PriceTag amount={49000} originalAmount={65000} />
          </Sample>
          <Sample label="Đang giảm giá, cỡ nhỏ">
            <PriceTag amount={49000} originalAmount={65000} size="sm" />
          </Sample>
          <Sample label="Giá lớn">
            <PriceTag amount={1250000} />
          </Sample>
        </div>
      </Section>

      <Section
        id="nhan-trang-thai"
        title="Huy hiệu trạng thái (24 nhãn)"
        note="Cùng loại trạng thái luôn cùng tông ở mọi trang. Đủ 7 + 4 + 4 + 4 + 5 = 24 nhãn."
      >
        {(Object.keys(STATUS_MAP) as StatusDomain[]).map((domain) => (
          <div key={domain} className="flex flex-col gap-2 rounded-card border border-border bg-surface p-3">
            <p className="text-sm leading-5 font-semibold">
              {STATUS_DOMAIN_TITLES[domain]} ({Object.keys(STATUS_MAP[domain]).length})
            </p>
            <ul className="grid gap-x-8 gap-y-2 md:grid-cols-2 xl:grid-cols-3">
              {Object.keys(STATUS_MAP[domain]).map((value) => (
                <li key={value} className="flex items-center justify-between gap-2">
                  <StatusBadge domain={domain} value={value} />
                  <code className="truncate text-xs leading-4 text-foreground-muted">{value}</code>
                </li>
              ))}
            </ul>
          </div>
        ))}
        <div className="flex flex-col gap-2 rounded-card border border-border bg-surface p-3">
          <p className="text-sm leading-5 font-semibold">Lý do hủy đơn (chữ thường, không phải huy hiệu) (5)</p>
          <ul className="flex flex-col gap-1 text-sm leading-5">
            {Object.entries(CANCEL_REASON_LABELS).map(([value, label]) => (
              <li key={value}>
                {label} <code className="text-xs leading-4 text-foreground-muted">{value}</code>
              </li>
            ))}
          </ul>
        </div>
        <Sample label="Giá trị lạ: hiện nguyên chuỗi, tông trung tính">
          <StatusBadge domain="order" value="UNKNOWN_STATE" />
        </Sample>
      </Section>

      <Section id="the-mon" title="Thẻ món" note="Ảnh vuông 88px bên phải, tên tối đa 2 dòng, mô tả tối đa 2 dòng.">
        <div className="grid gap-2 md:grid-cols-2">
          {mockDishes.map((dish) => (
            <Sample
              key={dish.id}
              className="flex flex-col gap-1"
              label={
                dish.soldOut
                  ? "Hết món"
                  : dish.originalPrice
                    ? "Đang giảm giá"
                    : dish.name.length > 40
                      ? "Tên và mô tả rất dài"
                      : "Thường"
              }
            >
              <DishCard
                name={dish.name}
                description={dish.description}
                price={dish.price}
                originalPrice={dish.originalPrice}
                soldOut={dish.soldOut}
              />
            </Sample>
          ))}
        </div>
      </Section>

      <Section id="the-quan" title="Thẻ quán" note="Ảnh vuông 88px bên trái; ở 390px thấy ít nhất 2 thẻ đầy đủ.">
        <div className="grid gap-2 md:grid-cols-2">
          {mockRestaurants.map((r) => (
            <Sample
              key={r.id}
              className="flex flex-col gap-1"
              label={
                !restaurantById[r.id].open
                  ? "Quán tạm ngưng"
                  : r.rating === null
                    ? "Chưa có đánh giá"
                    : r.deliveryFee === 0
                      ? "Miễn phí giao, tên rất dài, 2 loại hình"
                      : r.categories.length > 1
                        ? "2 loại hình"
                        : "Thường"
              }
            >
              <RestaurantCard
                name={r.name}
                categories={r.categories}
                rating={r.rating}
                deliveryFee={r.deliveryFee}
                closed={!r.open}
              />
            </Sample>
          ))}
        </div>
      </Section>

      <Section
        id="the-quan-luoi"
        title="Thẻ quán dạng lưới (tile, 009)"
        note="Khung trên 16:9 nền xám nhạt, logo 72px ở giữa (chỉ khi quán có logo); quán tạm nghỉ vẫn bấm được."
      >
        <div className="grid grid-cols-4 gap-4">
          <Sample className="flex flex-col gap-1" label="Đang mở, có logo">
            <RestaurantCard
              variant="tile"
              name="Cơm Niêu Hương Sen"
              categories={["Cơm", "Món Việt"]}
              rating={null}
              deliveryFee={15000}
              operatingStatus="OPEN"
              imageUrl={sampleLogo}
            />
          </Sample>
          <Sample className="flex flex-col gap-1" label="Đang mở, không logo, có đánh giá">
            <RestaurantCard
              variant="tile"
              name="Bánh Mì Cô Hai Lúa"
              categories={["Bánh mì & xôi"]}
              rating={{ score: 4.6, count: 128 }}
              deliveryFee={0}
              operatingStatus="OPEN"
            />
          </Sample>
          <Sample className="flex flex-col gap-1" label="Tạm nghỉ">
            <RestaurantCard
              variant="tile"
              name="Tiệm Bánh Hạt Dẻ"
              categories={["Tráng miệng"]}
              rating={null}
              deliveryFee={20000}
              operatingStatus="PAUSED"
            />
          </Sample>
          <Sample className="flex flex-col gap-1" label="Tên rất dài (tối đa 2 dòng)">
            <RestaurantCard
              variant="tile"
              name="Cơm Tấm Sườn Nướng Than Hồng Đặc Biệt Chị Bảy Sài Gòn Chi Nhánh Võ Văn Tần"
              categories={["Cơm", "Món Việt"]}
              rating={{ score: 4.5, count: 1240 }}
              deliveryFee={25000}
              operatingStatus="OPEN"
            />
          </Sample>
        </div>
      </Section>

      <Section id="so-luong" title="Bộ tăng giảm số lượng (009)" note="1–99; nút giảm khóa ở 1, nút tăng khóa ở 99.">
        <div className="flex flex-wrap items-start gap-6">
          <Sample label="Bấm thử">
            <QuantityStepper value={quantity} onChange={setQuantity} />
          </Sample>
          <Sample label="Ở 1 (giảm khóa)">
            <QuantityStepper value={1} onChange={() => undefined} />
          </Sample>
          <Sample label="Ở 50">
            <QuantityStepper value={50} onChange={() => undefined} />
          </Sample>
          <Sample label="Ở 99 (tăng khóa)">
            <QuantityStepper value={99} onChange={() => undefined} />
          </Sample>
          <Sample label="Đang gửi (khóa cả hai)">
            <QuantityStepper value={2} onChange={() => undefined} disabled />
          </Sample>
          <Sample label="Cỡ nhỏ (khung giỏ)">
            <QuantityStepper value={3} onChange={() => undefined} size="sm" />
          </Sample>
        </div>
      </Section>

      <Section id="phan-trang" title="Phân trang (009)" note="Nút số trang và mũi tên; tối đa 7 ô có dấu …; chỉ một trang thì không hiện.">
        <div className="flex flex-col gap-4">
          <Sample label={`Bấm thử (trang ${page}/12)`}>
            <Pagination page={page} totalPages={12} onPageChange={setPage} />
          </Sample>
          <Sample label="Trang đầu (mũi tên trước khóa)">
            <Pagination page={1} totalPages={2} onPageChange={() => undefined} />
          </Sample>
          <Sample label="Trang giữa">
            <Pagination page={6} totalPages={12} onPageChange={() => undefined} />
          </Sample>
          <Sample label="Trang cuối (mũi tên sau khóa)">
            <Pagination page={12} totalPages={12} onPageChange={() => undefined} />
          </Sample>
          <Sample label="Chỉ một trang: không hiện gì">
            <div className="h-10 w-full rounded-control border border-dashed border-border">
              <Pagination page={1} totalPages={1} onPageChange={() => undefined} />
            </div>
          </Sample>
        </div>
      </Section>

      <Section id="trang-rong" title="Trạng thái rỗng (009)">
        <div className="grid grid-cols-2 gap-4">
          <div className="rounded-card border border-border bg-surface">
            <EmptyState
              icon={ShoppingCart}
              title="Giỏ hàng trống"
              description="Chọn một quán và bấm “Thêm” để bắt đầu đặt món."
              action={<Button>Xem quán</Button>}
            />
          </div>
          <div className="rounded-card border border-border bg-surface">
            <EmptyState
              icon={SearchX}
              title="Không tìm thấy quán nào cho “zzzz”"
              description="Thử đổi từ khóa hoặc bỏ bớt bộ lọc."
            />
          </div>
        </div>
      </Section>

      <Section id="hop-thoai" title="Hộp thoại xác nhận" note="Bấm từng nút để mở. Dùng cho thao tác không hoàn tác.">
        <div className="flex flex-wrap gap-3">
          <Button variant="outline" onClick={() => setDialog("plain")}>
            Không lý do
          </Button>
          <Button variant="outline" onClick={() => setDialog("reason")}>
            Có lý do bắt buộc
          </Button>
          <Button variant="outline" onClick={() => setDialog("pending")}>
            Đang gửi
          </Button>
          <Button variant="outline" onClick={() => setDialog("error")}>
            Có lỗi từ máy chủ
          </Button>
        </div>
        <ConfirmDialog
          open={dialog === "plain"}
          onOpenChange={(open) => setDialog(open ? "plain" : null)}
          title="Gỡ món khỏi thực đơn?"
          description="Món sẽ không còn hiện cho khách. Bạn có thể thêm lại sau."
          confirmLabel="Gỡ món khỏi thực đơn"
          destructive
          onConfirm={() => setDialog(null)}
        />
        <ConfirmDialog
          open={dialog === "reason"}
          onOpenChange={(open) => setDialog(open ? "reason" : null)}
          title="Từ chối nhà hàng này?"
          description="Chủ nhà hàng sẽ nhận được lý do bạn nhập."
          confirmLabel="Từ chối nhà hàng này"
          reasonRequired
          destructive
          onConfirm={() => setDialog(null)}
        />
        <ConfirmDialog
          open={dialog === "pending"}
          onOpenChange={(open) => setDialog(open ? "pending" : null)}
          title="Khóa tài khoản?"
          description="Người dùng sẽ không đăng nhập được cho tới khi bạn mở khóa."
          confirmLabel="Khóa tài khoản"
          destructive
          pending
          onConfirm={() => undefined}
        />
        <ConfirmDialog
          open={dialog === "error"}
          onOpenChange={(open) => setDialog(open ? "error" : null)}
          title="Hủy phiên Flash Sale?"
          description="Các món đã đăng ký sẽ bị gỡ khỏi phiên."
          confirmLabel="Hủy phiên Flash Sale"
          destructive
          error="Phiên này đã bắt đầu nên không hủy được. Hãy chờ phiên kết thúc."
          onConfirm={() => setDialog(null)}
        />
      </Section>

      <Section
        id="dem-nguoc"
        title="Đếm ngược"
        note="Tính từ giờ máy chủ (không tin đồng hồ máy khách). Hai kiểu: viên tối Flash Sale và dòng chữ thường."
      >
        <div>
          <Button variant="outline" size="sm" onClick={() => setCountdownKey((k) => k + 1)}>
            Chạy lại đếm ngược
          </Button>
        </div>
        <div className="grid gap-4 md:grid-cols-2">
          {COUNTDOWN_CASES.map(({ title, props }) => (
            <div key={`${title}-${countdownKey}`} className="flex flex-col gap-3 rounded-card border border-border bg-surface p-3">
              <p className="text-sm leading-5 font-semibold">{title}</p>
              <CountdownTimer variant="flash" label="Kết thúc sau" {...props} />
              <CountdownTimer variant="inline" label="Hạn thanh toán còn" {...props} />
            </div>
          ))}
        </div>
      </Section>

      <Section id="trang-thai-trang" title="Thông báo, khung xương, trạng thái lỗi">
        <div className="grid gap-4 md:grid-cols-2">
          <Alert>
            <Info aria-hidden="true" />
            <AlertTitle>Thông tin</AlertTitle>
            <AlertDescription>Trang chủ sẽ có ở bước sau.</AlertDescription>
          </Alert>
          <Alert variant="success">
            <CircleCheck aria-hidden="true" />
            <AlertTitle>Thành công</AlertTitle>
            <AlertDescription>Tạo tài khoản thành công, mời bạn đăng nhập.</AlertDescription>
          </Alert>
          <Alert variant="destructive">
            <CircleAlert aria-hidden="true" />
            <AlertTitle>Lỗi</AlertTitle>
            <AlertDescription>Email hoặc mật khẩu không đúng.</AlertDescription>
          </Alert>
        </div>
        <div className="grid gap-4 md:grid-cols-2">
          <Sample label="PageSkeleton (đang tải)">
            <div className="w-full rounded-card border border-border bg-surface">
              <PageSkeleton />
            </div>
          </Sample>
          <Sample label="ErrorState (lỗi, thử lại)">
            <div className="w-full rounded-card border border-border bg-surface">
              <ErrorState
                message="Không kết nối được tới hệ thống. Kiểm tra mạng rồi thử lại."
                traceId="a1b2c3d4"
                onRetry={() => undefined}
              />
            </div>
          </Sample>
        </div>
      </Section>

      <Section id="nut-dinh-day" title="Nút dính đáy" note="Lớp sticky-bottom-bar: chừa vùng an toàn của điện thoại (env(safe-area-inset-bottom)); Chromium máy tính không mô phỏng được.">
        <div className="relative h-56 overflow-auto rounded-card border border-border bg-background">
          <div className="flex h-96 flex-col gap-2 p-3 text-sm leading-5 text-foreground-muted">
            <p>Nội dung cuộn trong khung này.</p>
            <p>Thanh bên dưới luôn dính ở đáy khung.</p>
          </div>
          <div className="sticky-bottom-bar">
            <Button size="lg" className="w-full">
              Đặt hàng · {formatMoney(129000)}
            </Button>
          </div>
        </div>
      </Section>

      <Section
        id="thanh-toan-hoan-tien"
        title="Thanh toán VNPay và hoàn tiền (012)"
        note="Đếm ngược hạn thanh toán (số giây do server tính), huy hiệu hoàn tiền và khối Hoàn tiền ở chi tiết đơn. Số tiền mẫu là amount của server."
      >
        <div className="flex flex-wrap items-start gap-6">
          <Sample label="Đếm ngược, biến thể inline (hàng danh sách, trang Mock)">
            <PaymentCountdown remainingSeconds={540} variant="inline" />
          </Sample>
          <Sample label="Đếm ngược, biến thể block (chi tiết đơn)">
            <PaymentCountdown remainingSeconds={540} variant="block" className="w-64" />
          </Sample>
          <Sample label="Đã hết hạn, inline">
            <PaymentCountdown remainingSeconds={0} variant="inline" />
          </Sample>
          <Sample label="Đã hết hạn, block">
            <PaymentCountdown remainingSeconds={0} variant="block" className="w-64" />
          </Sample>
        </div>
        <Sample label="Huy hiệu hoàn tiền (refund; nhãn và tông ở lib/status.ts)" className="flex flex-wrap items-center gap-3">
          <StatusBadge domain="refund" value="PENDING" />
          <StatusBadge domain="refund" value="SUCCESS" />
          <StatusBadge domain="refund" value="FAILED" />
        </Sample>
        <div className="grid grid-cols-2 items-start gap-4">
          <Sample label="Đang hoàn tiền" className="flex flex-col items-stretch gap-2">
            <RefundCard view={{ kind: "pending", amount: 129000, lateExplanation: false }} orderCode="DH-2612160061" />
          </Sample>
          <Sample label="Đã hoàn tiền" className="flex flex-col items-stretch gap-2">
            <RefundCard view={{ kind: "success", amount: 129000, lateExplanation: false }} orderCode="DH-2612160061" />
          </Sample>
          <Sample label="Chưa hoàn được (chỉ chữ, không liên kết)" className="flex flex-col items-stretch gap-2">
            <RefundCard view={{ kind: "failed", amount: 129000, lateExplanation: false }} orderCode="DH-2612160061" />
          </Sample>
          <Sample label="Thanh toán đến muộn, đang hoàn" className="flex flex-col items-stretch gap-2">
            <RefundCard view={{ kind: "pending", amount: 129000, lateExplanation: true }} orderCode="DH-2612160061" />
          </Sample>
          <Sample label="Thanh toán đến muộn, đã hoàn" className="flex flex-col items-stretch gap-2">
            <RefundCard view={{ kind: "success", amount: 129000, lateExplanation: true }} orderCode="DH-2612160061" />
          </Sample>
          <Sample label="Lỗi tải thông tin hoàn tiền" className="flex flex-col items-stretch gap-2">
            <RefundCard view={{ kind: "none", amount: 0, lateExplanation: false }} orderCode="DH-2612160061" loadError />
          </Sample>
        </div>
      </Section>
    </div>
  )
}
