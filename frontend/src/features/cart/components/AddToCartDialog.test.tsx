import { render, screen } from "@testing-library/react"
import { describe, expect, it, vi } from "vitest"
import { AddToCartDialog } from "@/features/cart/components/AddToCartDialog"
import { blocksAddToCart } from "@/features/cart/hooks/useAddToCart"
import type { MenuDish } from "@/features/restaurants/api/types"
import { ApiError } from "@/lib/errors"

const dish = { id: 640, name: "Phở bò tái nạm", description: null, price: 55000, available: true } as unknown as MenuDish

function renderDialog(blocked: boolean) {
  return render(
    <AddToCartDialog
      dish={dish}
      onOpenChange={vi.fn()}
      onSubmit={vi.fn()}
      pending={false}
      error={blocked ? "Món này vừa hết, bạn chọn món khác nhé" : null}
      blocked={blocked}
    />
  )
}

function submitButton() {
  return screen.getByRole("button", { name: "Thêm vào giỏ" }) as HTMLButtonElement
}

function apiError(code: string) {
  return new ApiError({ kind: "http", status: 409, code, message: code, fieldErrors: {} })
}

describe("AddToCartDialog: khóa nút sau lỗi món hết / quán nghỉ", () => {
  it("blocked → nút 'Thêm vào giỏ' bị khóa, câu lỗi vẫn hiện", () => {
    renderDialog(true)
    expect(submitButton().disabled).toBe(true)
    expect(screen.getByText("Món này vừa hết, bạn chọn món khác nhé")).toBeTruthy()
  })

  it("không blocked → nút bấm được", () => {
    renderDialog(false)
    expect(submitButton().disabled).toBe(false)
  })
})

describe("blocksAddToCart", () => {
  it("DISH_UNAVAILABLE và RESTAURANT_NOT_ACCEPTING_ORDERS khóa nút", () => {
    expect(blocksAddToCart(apiError("DISH_UNAVAILABLE"))).toBe(true)
    expect(blocksAddToCart(apiError("RESTAURANT_NOT_ACCEPTING_ORDERS"))).toBe(true)
  })

  it("lỗi khác (mạng, 503, CART_FULL, mã lạ) không khóa", () => {
    expect(blocksAddToCart(apiError("CART_FULL"))).toBe(false)
    expect(blocksAddToCart(apiError("CART_STORE_UNAVAILABLE"))).toBe(false)
    expect(blocksAddToCart(new ApiError({ kind: "network", message: "x", fieldErrors: {} }))).toBe(false)
    expect(blocksAddToCart("không phải ApiError")).toBe(false)
  })
})
