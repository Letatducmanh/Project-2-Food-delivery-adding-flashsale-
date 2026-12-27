import { describe, expect, it } from "vitest"
import { orderHistory } from "@/features/merchant-orders/orderHistory"
import { detail, step } from "@/features/merchant-orders/testData"

// Giờ trong dữ liệu là UTC; hiển thị theo giờ Việt Nam (+7).
const rows = (order: Parameters<typeof orderHistory>[0]) => orderHistory(order).map(({ label, time, current }) => [label, time, current])

describe("orderHistory", () => {
  it("COD đang chờ xác nhận: 'Đặt đơn' rồi mốc hiện tại không ghi giờ", () => {
    expect(rows(detail(1, "PENDING_CONFIRMATION"))).toEqual([
      ["Đặt đơn", "11:52", false],
      ["Chờ quán xác nhận", null, true],
    ])
  })

  it("VNPay chờ thanh toán", () => {
    const order = detail(1, "PENDING_PAYMENT", {
      paymentMethod: "VNPAY",
      timeline: [step(null, "PENDING_PAYMENT", "2026-12-28T04:52:00Z")],
    })
    expect(rows(order)).toEqual([
      ["Đặt đơn", "11:52", false],
      ["Chờ thanh toán", null, true],
    ])
  })

  it("VNPay đã trả, chờ xác nhận: có mốc 'Đã thanh toán'", () => {
    const order = detail(1, "PENDING_CONFIRMATION", {
      paymentMethod: "VNPAY",
      timeline: [
        step(null, "PENDING_PAYMENT", "2026-12-28T04:52:00Z"),
        step("PENDING_PAYMENT", "PENDING_CONFIRMATION", "2026-12-28T04:53:00Z"),
      ],
    })
    expect(rows(order)).toEqual([
      ["Đặt đơn", "11:52", false],
      ["Đã thanh toán", "11:53", false],
      ["Chờ quán xác nhận", null, true],
    ])
  })

  it("COD hoàn tất: đủ các bước, không thêm mốc hiện tại", () => {
    const order = detail(1, "COMPLETED", {
      timeline: [
        step(null, "PENDING_CONFIRMATION", "2026-12-28T04:52:00Z"),
        step("PENDING_CONFIRMATION", "CONFIRMED", "2026-12-28T04:55:00Z"),
        step("CONFIRMED", "PREPARING", "2026-12-28T04:56:00Z"),
        step("PREPARING", "DELIVERING", "2026-12-28T05:15:00Z"),
        step("DELIVERING", "COMPLETED", "2026-12-28T05:40:00Z"),
      ],
    })
    expect(rows(order)).toEqual([
      ["Đặt đơn", "11:52", false],
      ["Quán đã xác nhận", "11:55", false],
      ["Đang chuẩn bị", "11:56", false],
      ["Đang giao", "12:15", false],
      ["Hoàn tất", "12:40", false],
    ])
  })

  it("đơn hủy: dòng cuối là 'Đã hủy', có cờ cancelled", () => {
    const order = detail(1, "CANCELLED", {
      timeline: [
        step(null, "PENDING_CONFIRMATION", "2026-12-28T04:52:00Z"),
        step("PENDING_CONFIRMATION", "CANCELLED", "2026-12-28T05:00:00Z"),
      ],
    })
    expect(rows(order)).toEqual([
      ["Đặt đơn", "11:52", false],
      ["Đã hủy", "12:00", false],
    ])
    expect(orderHistory(order).map((row) => row.cancelled)).toEqual([false, true])
  })

  it("khác ngày (giờ Việt Nam) với lúc đặt thì ghi cả ngày", () => {
    const order = detail(1, "CONFIRMED", {
      createdAt: "2026-12-28T16:58:00Z",
      timeline: [
        step(null, "PENDING_CONFIRMATION", "2026-12-28T16:58:00Z"),
        step("PENDING_CONFIRMATION", "CONFIRMED", "2026-12-28T17:02:00Z"),
      ],
    })
    expect(rows(order)).toEqual([
      ["Đặt đơn", "23:58", false],
      ["Quán đã xác nhận", "29/12/2026 00:02", false],
    ])
  })
})
