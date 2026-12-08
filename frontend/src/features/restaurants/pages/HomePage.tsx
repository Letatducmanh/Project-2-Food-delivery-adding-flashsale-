import { Construction } from "lucide-react"
import { EmptyState } from "@/components/EmptyState"

/**
 * `/ (trang chủ)`: trang giữ chỗ của Phase nền (tính năng 009, T018); trang thật làm ở Phase sau. Không gọi API.
 * Không có nút "Về trang chủ" vì đây đã là trang chủ (ảnh duyệt T022).
 */
export function HomePage() {
  return (
    <section className="flex flex-col gap-4">
      <h1 className="text-3xl leading-9 font-semibold">Quán trên DishDy</h1>
      <div className="rounded-card border border-border bg-surface">
        <EmptyState icon={Construction} title="Trang này sẽ có ở bước sau" />
      </div>
    </section>
  )
}
