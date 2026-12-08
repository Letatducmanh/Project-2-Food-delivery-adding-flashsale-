import { describe, expect, it } from "vitest"
import { EMPTY_CART, type CartLine, type CartView } from "@/features/cart/api/types"
import { cartReadiness } from "@/features/cart/cartReadiness"

function line(overrides: Partial<CartLine> = {}): CartLine {
  return {
    lineId: "l1",
    dishId: 1,
    name: "Cơm niêu cá kho tộ",
    imageUrl: null,
    note: null,
    quantity: 1,
    unitPrice: 65000,
    lineTotal: 65000,
    available: true,
    ...overrides,
  }
}

function cart(overrides: Partial<CartView> = {}): CartView {
  return {
    restaurant: { id: 185, name: "Cơm Niêu Hương Sen", acceptingOrders: true, deliveryFee: 15000 },
    items: [line()],
    lineCount: 1,
    subtotal: 65000,
    shippingFee: 15000,
    total: 80000,
    expiresAt: "2026-12-09T00:00:00Z",
    ...overrides,
  }
}

describe("cartReadiness (data-model.md mục 2)", () => {
  it("giỏ trống của server (restaurant null) → empty", () => {
    expect(cartReadiness(EMPTY_CART)).toBe("empty")
  })

  it("có quán nhưng không dòng nào → empty", () => {
    expect(cartReadiness(cart({ items: [], lineCount: 0 }))).toBe("empty")
  })

  it("restaurant null dù có dòng → empty (empty đứng đầu)", () => {
    expect(cartReadiness(cart({ restaurant: null }))).toBe("empty")
  })

  it("quán không nhận đơn → restaurantClosed", () => {
    const closed = cart({ restaurant: { id: 185, name: "Q", acceptingOrders: false, deliveryFee: 0 } })
    expect(cartReadiness(closed)).toBe("restaurantClosed")
  })

  it("quán nghỉ VÀ có món hết → restaurantClosed (ưu tiên hơn hasUnavailable)", () => {
    const both = cart({
      restaurant: { id: 185, name: "Q", acceptingOrders: false, deliveryFee: 0 },
      items: [line({ available: false, unitPrice: null, lineTotal: null })],
    })
    expect(cartReadiness(both)).toBe("restaurantClosed")
  })

  it("có một dòng hết món giữa các dòng còn bán → hasUnavailable", () => {
    const mixed = cart({
      items: [line(), line({ lineId: "l2", dishId: 2, available: false, unitPrice: null, lineTotal: null })],
      lineCount: 2,
    })
    expect(cartReadiness(mixed)).toBe("hasUnavailable")
  })

  it("mọi dòng còn bán, quán mở → ready", () => {
    expect(cartReadiness(cart())).toBe("ready")
  })

  it("không đọc số tiền: tổng 0 vẫn ready khi đủ điều kiện (giao diện không tự tính)", () => {
    expect(cartReadiness(cart({ subtotal: 0, shippingFee: 0, total: 0 }))).toBe("ready")
  })
})
