import type { ReactNode } from "react"
import { Link } from "react-router"
import { DishForm, type DishFormOutcome } from "@/features/merchant-dishes/components/DishForm"
import { DishPageHeader } from "@/features/merchant-dishes/components/DishPageHeader"
import { toCreateBody, type DishFormValues } from "@/features/merchant-dishes/dishForm"
import { useCreateDish } from "@/features/merchant-dishes/hooks/useCreateDish"
import { DISHES_PAGE_SIZE, useAllMerchantDishes } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import { merchantDishesPath } from "@/features/merchant-dishes/merchantDishesParams"
import { useMenuCategories } from "@/features/merchant-menu-categories/hooks/useMenuCategories"
import { RestaurantGate } from "@/features/merchant-restaurant/components/RestaurantGate"

/** `/nha-hang/mon-an/them` (017): thêm món rồi ở lại để thêm món tiếp theo. */
export function AddDishPage() {
  const header = <DishPageHeader title="Thêm món" backTo={merchantDishesPath()} />
  return (
    <RestaurantGate header={header}>
      <section className="flex flex-col gap-6">
        {header}
        <AddDishForm />
      </section>
    </RestaurantGate>
  )
}

function AddDishForm() {
  const create = useCreateDish()
  const { refetch: reloadCategories } = useMenuCategories()

  async function save(values: DishFormValues): Promise<DishFormOutcome> {
    const body = toCreateBody(values)
    const result = await create(body)
    switch (result.kind) {
      case "saved":
        return {
          kind: "saved",
          notice: {
            tone: "success",
            text: `Đã gửi ${body.name}. Chờ quản trị viên duyệt.`,
            action: <LastPageLink>Xem trong danh sách</LastPageLink>,
          },
        }
      case "unknown":
        return {
          kind: "blocked",
          notice: {
            tone: "error",
            text: "Chưa rõ món đã được lưu hay chưa. Xem danh sách món trước khi gửi lại để khỏi trùng.",
            action: <LastPageLink newTab>Xem danh sách món</LastPageLink>,
          },
        }
      case "failed":
        // Danh mục vừa bị xóa ở nơi khác.
        if (result.error.fieldErrors.categoryId) void reloadCategories()
        return { kind: "failed", error: result.error }
    }
  }

  return (
    <DishForm
      submitLabel="Gửi duyệt"
      cancelTo={merchantDishesPath()}
      reminder="Món sẽ ở trạng thái chờ duyệt. Trong lúc chờ, bạn chưa sửa được món."
      onSave={save}
    />
  )
}

/** Tới trang cuối của danh sách, nơi món mới nằm. `newTab`: để nội dung đang nhập không mất. */
function LastPageLink({ newTab = false, children }: { newTab?: boolean; children: ReactNode }) {
  const { data } = useAllMerchantDishes()
  return (
    <Link
      to={merchantDishesPath(Math.max(1, Math.ceil((data?.length ?? 0) / DISHES_PAGE_SIZE)))}
      target={newTab ? "_blank" : undefined}
      className="font-medium whitespace-nowrap"
    >
      {children}
      {newTab ? <span className="sr-only"> (mở thẻ mới)</span> : null}
    </Link>
  )
}
