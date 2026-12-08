import type { ReactNode } from "react"
import { UtensilsCrossed } from "lucide-react"
import { DishCard } from "@/components/DishCard"
import { EmptyState } from "@/components/EmptyState"
import type { MenuDish } from "@/features/restaurants/api/types"
import { dishImageUrl } from "@/lib/imageUrls"

/** Một mục thực đơn đã sắp (trang quán dựng từ `Menu.categories`, nhóm "Món khác" đứng cuối). */
export interface MenuSection {
  /** `id` của phần tử trên trang, dùng chung với `CategoryNav` để cuộn và đánh dấu. */
  domId: string
  title: string
  dishes: MenuDish[]
}

export interface MenuSectionsProps {
  sections: readonly MenuSection[]
  /** Nút hành động của từng món (do trang quyết); món hết không hiện nút (DishCard `soldOut`). */
  renderAction: (dish: MenuDish) => ReactNode
}

/**
 * Thực đơn theo danh mục (ảnh 03; D116, D125, FR-017, FR-018; US1 kịch bản 13–15, 17).
 * Món hết: ảnh xám, "Hết món", không nút. Không có mục nào → "Quán chưa có món nào".
 */
export function MenuSections({ sections, renderAction }: MenuSectionsProps) {
  if (sections.length === 0) {
    return (
      <div className="rounded-card border border-border bg-surface">
        <EmptyState icon={UtensilsCrossed} title="Quán chưa có món nào" description="Quán chưa đăng món để bán." />
      </div>
    )
  }
  return (
    <div className="flex flex-col gap-8">
      {sections.map((section) => (
        <section key={section.domId} id={section.domId} aria-labelledby={`${section.domId}-tieu-de`} className="scroll-mt-4">
          <h2 id={`${section.domId}-tieu-de`} className="mb-3 text-xl leading-7 font-semibold">
            {section.title}
          </h2>
          <ul className="flex flex-col gap-2">
            {section.dishes.map((dish) => (
              <li key={dish.id}>
                <DishCard
                  name={dish.name}
                  description={dish.description ?? undefined}
                  price={dish.price}
                  imageUrl={dishImageUrl(dish.id)}
                  soldOut={!dish.available}
                  action={renderAction(dish)}
                />
              </li>
            ))}
          </ul>
        </section>
      ))}
    </div>
  )
}
