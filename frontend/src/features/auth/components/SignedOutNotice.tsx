import { Link } from "react-router"
import { Button } from "@/components/ui/button"

/** Khối thay cho nội dung khi chưa có người dùng (`user == null`): không truy cập thuộc tính của `null`, không vỡ trang. */
export function SignedOutNotice() {
  return (
    <section className="flex max-w-105 flex-col items-start gap-3 py-2">
      <h1 className="text-xl leading-7 font-semibold">Bạn chưa đăng nhập</h1>
      <p className="text-base leading-6 text-foreground-muted">Đăng nhập để xem trang này.</p>
      <Button asChild size="lg">
        <Link to="/dang-nhap">Đăng nhập</Link>
      </Button>
    </section>
  )
}
