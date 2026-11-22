import { Link } from "react-router"
import { Button } from "@/components/ui/button"

/** "Không tìm thấy trang" với lối về `/`. Nằm trong khung của nhóm đường chứa nó (khách hàng ở đường `*`). */
export function NotFoundPage() {
  return (
    <section className="flex max-w-105 flex-col items-start gap-3 py-6">
      <p className="text-sm leading-5 font-medium text-foreground-muted">Lỗi 404</p>
      <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Không tìm thấy trang</h1>
      <p className="text-base leading-6 text-foreground-muted">
        Đường dẫn này không có hoặc đã được đổi. Kiểm tra lại địa chỉ, hoặc quay về trang chủ.
      </p>
      <Button asChild size="lg" className="mt-2">
        <Link to="/">Về trang chủ</Link>
      </Button>
    </section>
  )
}
