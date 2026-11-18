import { BRAND_NAME } from "@/lib/constants"

// TẠM (giai đoạn A): React Router báo lỗi và để trang trắng nếu mảng route rỗng, nên cần đúng một route.
// Đây chỉ là khung chờ, không phải trang của tính năng; giai đoạn B (T048, T058) thay bằng router thật.
export function StageAPlaceholder() {
  return (
    <main className="mx-auto flex min-h-dvh max-w-sm flex-col justify-center gap-2 p-4">
      <h1 className="text-xl leading-7 font-semibold">{BRAND_NAME}</h1>
      <p className="text-sm leading-5 text-foreground-muted">Đang dựng giao diện. Chưa có trang nào ở bước này.</p>
    </main>
  )
}
