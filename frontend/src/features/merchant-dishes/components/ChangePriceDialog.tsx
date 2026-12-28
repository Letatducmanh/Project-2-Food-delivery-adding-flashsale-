import { useRef, useState } from "react"
import { MoneyField } from "@/components/MoneyField"
import { changeDishPrice } from "@/features/merchant-dishes/api/merchantDishesApi"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { DishDialog, type DishDialogControl } from "@/features/merchant-dishes/components/DishDialog"
import { dishPriceError } from "@/features/merchant-dishes/dishForm"
import { dishEffect } from "@/features/merchant-dishes/dishRules"
import { useDishChange } from "@/features/merchant-dishes/hooks/useDishChange"
import { formatInteger, formatMoney } from "@/lib/format"
import { parseMoneyInput } from "@/lib/moneyInput"

export function ChangePriceDialog({ initial, ...control }: DishDialogControl & { initial: MerchantDish }) {
  const { dish, error, pending, submit } = useDishChange({ initial, action: "price", onClose: control.onClose })
  const [value, setValue] = useState(() => formatInteger(initial.price))
  const [checked, setChecked] = useState(false)
  const input = useRef<HTMLInputElement>(null)
  const money = parseMoneyInput(value)
  const invalid = dishPriceError(value)

  function save() {
    setChecked(true)
    if (invalid || !money.ok) {
      input.current?.focus()
      return
    }
    void submit((id, version) => changeDishPrice(id, { version, price: money.amount }))
  }

  return (
    <DishDialog
      {...control}
      title="Đổi giá món"
      description={`${dish.name}. Giá hiện tại ${formatMoney(dish.price)}.`}
      pending={pending}
      saveDisabled={money.ok && money.amount === dish.price}
      error={error}
      onSave={save}
    >
      <MoneyField
        id="doi-gia-mon"
        label="Giá món (đồng)"
        value={value}
        onValueChange={setValue}
        onBlur={() => setChecked(true)}
        disabled={pending}
        error={checked ? invalid : undefined}
        note={dishEffect("price", dish.approvalStatus) === "review" ? "Lưu xong món sẽ quay về chờ duyệt." : "Giá mới có hiệu lực ngay."}
        ref={input}
      />
    </DishDialog>
  )
}
