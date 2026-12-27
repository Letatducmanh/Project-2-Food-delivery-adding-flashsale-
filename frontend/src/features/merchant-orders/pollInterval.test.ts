import { describe, expect, it } from "vitest"
import { merchantOrderPollInterval } from "@/features/merchant-orders/pollInterval"
import { detail } from "@/features/merchant-orders/testData"

describe("merchantOrderPollInterval", () => {
  it("chưa có dữ liệu: không hỏi lại", () => {
    expect(merchantOrderPollInterval(undefined)).toBe(false)
  })

  it.each(["PENDING_PAYMENT", "PENDING_CONFIRMATION", "CONFIRMED", "PREPARING", "DELIVERING"] as const)("%s: 5 giây", (status) => {
    expect(merchantOrderPollInterval(detail(1, status))).toBe(5000)
  })

  it.each([
    ["COMPLETED", "VNPAY", "PAID", false],
    ["CANCELLED", "VNPAY", "PAID", 5000],
    ["CANCELLED", "VNPAY", "REFUNDED", false],
    ["CANCELLED", "VNPAY", "UNPAID", false],
    ["CANCELLED", "COD", "UNPAID", false],
  ] as const)("%s %s %s → %s", (status, paymentMethod, paymentStatus, expected) => {
    expect(merchantOrderPollInterval(detail(1, status, { paymentMethod, paymentStatus }))).toBe(expected)
  })
})
