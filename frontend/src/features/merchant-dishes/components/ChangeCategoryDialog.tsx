import { useState } from "react"
import { changeDishCategory } from "@/features/merchant-dishes/api/merchantDishesApi"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { DishDialog, type DishDialogControl } from "@/features/merchant-dishes/components/DishDialog"
import { useDishChange } from "@/features/merchant-dishes/hooks/useDishChange"
import { CategorySelect } from "@/features/merchant-menu-categories/components/CategorySelect"
import { useMenuCategories } from "@/features/merchant-menu-categories/hooks/useMenuCategories"

const optionOf = (dish: MerchantDish) => (dish.categoryId === null ? "" : String(dish.categoryId))

export function ChangeCategoryDialog({ initial, ...control }: DishDialogControl & { initial: MerchantDish }) {
  const { data: categories, refetch } = useMenuCategories()
  const [fieldError, setFieldError] = useState<string | undefined>(undefined)
  const { dish, error, pending, submit } = useDishChange({
    initial,
    action: "category",
    onClose: control.onClose,
    onError: (failure) => {
      if (!failure.fieldErrors.categoryId) return
      // Danh mục vừa bị xóa ở nơi khác.
      setFieldError(failure.fieldErrors.categoryId)
      void refetch()
    },
  })
  const [value, setValue] = useState(() => optionOf(initial))

  function save() {
    setFieldError(undefined)
    const categoryId = value === "" ? null : Number(value)
    void submit((id, version) => changeDishCategory(id, { version, categoryId }))
  }

  return (
    <DishDialog
      {...control}
      title="Đổi danh mục"
      description={dish.name}
      pending={pending}
      saveDisabled={categories === undefined || value === optionOf(dish)}
      error={fieldError ? undefined : error}
      onSave={save}
    >
      <CategorySelect
        id="doi-danh-muc-mon"
        label="Danh mục"
        value={value}
        onValueChange={(next) => {
          setValue(next)
          setFieldError(undefined)
        }}
        disabled={pending}
        error={fieldError}
      />
    </DishDialog>
  )
}
