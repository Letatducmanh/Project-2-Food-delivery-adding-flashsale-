import { describe, expect, it } from "vitest"
import { orderPollInterval } from "@/features/orders/pollInterval"

describe("orderPollInterval (D108, FR-034)", () => {
  it("trạng thái cuối và chưa có dữ liệu → false (không làm mới)", () => {
    expect(orderPollInterval("COMPLETED")).toBe(false)
    expect(orderPollInterval("CANCELLED")).toBe(false)
    expect(orderPollInterval(undefined)).toBe(false)
  })

  it("năm trạng thái còn lại → 5000 ms", () => {
    for (const status of ["PENDING_PAYMENT", "PENDING_CONFIRMATION", "CONFIRMED", "PREPARING", "DELIVERING"] as const) {
      expect(orderPollInterval(status)).toBe(5000)
    }
  })
})
