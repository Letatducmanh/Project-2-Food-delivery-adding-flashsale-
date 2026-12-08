import { Construction } from "lucide-react"
import { Link } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { Button } from "@/components/ui/button"

/** `/don-hang/:id`: trang giữ chỗ của Phase nền (tính năng 009, T018); trang thật làm ở Phase sau. Không gọi API. */
export function OrderDetailPage() {
  return (
    <section className="flex flex-col gap-4">
      <h1 className="text-3xl leading-9 font-semibold">Chi tiết đơn</h1>
      <div className="rounded-card border border-border bg-surface">
        <EmptyState
          icon={Construction}
          title="Trang này sẽ có ở bước sau"
          action={
            <Button asChild variant="outline">
              <Link to="/">Về trang chủ</Link>
            </Button>
          }
        />
      </div>
    </section>
  )
}
