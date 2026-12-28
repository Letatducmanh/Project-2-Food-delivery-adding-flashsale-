import { describe, expect, it } from "vitest"
import { nextStep } from "@/features/merchant-orders/nextStep"
import { ORDER_STATUSES } from "@/features/orders/api/types"

describe("nextStep: trạng thái → bước kế tiếp", () => {
  it.each([
    ["CONFIRMED", { label: "Bắt đầu chuẩn bị", action: "start-preparing" }],
    ["PREPARING", { label: "Giao hàng", action: "start-delivering" }],
    ["DELIVERING", { label: "Hoàn tất", action: "complete" }],
    ["PENDING_PAYMENT", null],
    ["PENDING_CONFIRMATION", null],
    ["COMPLETED", null],
    ["CANCELLED", null],
  ] as const)("%s", (status, expected) => {
    expect(nextStep(status)).toEqual(expected)
  })

  it("bảy trạng thái, không ném lỗi ở trạng thái nào", () => {
    expect(ORDER_STATUSES).toHaveLength(7)
    for (const status of ORDER_STATUSES) expect(() => nextStep(status)).not.toThrow()
  })
})
