import { TriangleAlert } from "lucide-react"
import { Button } from "@/components/ui/button"

/**
 * `errorElement` gốc: lỗi bất ngờ khi vẽ trang hiện thông báo tiếng Việt, không để cây giao diện trắng.
 * Cố ý không in chi tiết lỗi lên màn hình hay console (có thể chứa dữ liệu nhạy cảm).
 * Dùng thẻ `<a>` thường cho lối về `/` vì cây Router có thể đang hỏng.
 */
export function RouteErrorPage() {
  return (
    <main className="mx-auto flex min-h-dvh w-full max-w-105 flex-col items-start justify-center gap-3 p-4">
      <TriangleAlert className="size-6 text-destructive" aria-hidden="true" />
      <h1 className="text-xl leading-7 font-semibold">Đã xảy ra lỗi</h1>
      <p className="text-base leading-6 text-foreground-muted">
        Trang gặp sự cố ngoài ý muốn. Thử tải lại trang; nếu vẫn lỗi, quay về trang chủ.
      </p>
      <div className="mt-2 flex w-full flex-col gap-2 sm:flex-row">
        <Button size="lg" onClick={() => window.location.reload()}>
          Tải lại trang
        </Button>
        <Button asChild size="lg" variant="outline">
          <a href="/">Về trang chủ</a>
        </Button>
      </div>
    </main>
  )
}
