import { describe, expect, it } from "vitest"
import type { OrderDetail, OrderStatus } from "@/features/orders/api/types"
import { orderSteps } from "@/features/orders/orderSteps"

const T = {
  createdAt: "2026-12-08T03:00:00Z",
  confirmedAt: "2026-12-08T03:02:00Z",
  preparingAt: "2026-12-08T03:05:00Z",
  deliveringAt: "2026-12-08T03:20:00Z",
  completedAt: "2026-12-08T03:40:00Z",
}

function order(status: OrderStatus, overrides: Partial<OrderDetail> = {}): OrderDetail {
  const reached = {
    PENDING_PAYMENT: 0,
    PENDING_CONFIRMATION: 1,
    CONFIRMED: 2,
    PREPARING: 3,
    DELIVERING: 4,
    COMPLETED: 5,
    CANCELLED: 1,
  }[status]
  return {
    status,
    createdAt: T.createdAt,
    confirmedAt: reached >= 2 ? T.confirmedAt : null,
    preparingAt: reached >= 3 ? T.preparingAt : null,
    deliveringAt: reached >= 4 ? T.deliveringAt : null,
    completedAt: reached >= 5 ? T.completedAt : null,
    cancelReason: null,
    cancelNote: null,
    cancelledAt: null,
    timeline: [],
    ...overrides,
  } as OrderDetail
}

const LABELS = ["Chờ quán xác nhận", "Quán đã xác nhận", "Đang chuẩn bị", "Đang giao", "Hoàn tất"]

describe("orderSteps (D120, FR-031)", () => {
  it("năm bước, nhãn từ STATUS_MAP.order theo thứ tự", () => {
    const { steps, cancel } = orderSteps(order("PENDING_CONFIRMATION"))
    expect(steps.map((step) => step.label)).toEqual(LABELS)
    expect(cancel).toBeNull()
  })

  it("PENDING_CONFIRMATION: bước 1 current có mốc createdAt, còn lại todo", () => {
    const { steps } = orderSteps(order("PENDING_CONFIRMATION"))
    expect(steps.map((step) => step.state)).toEqual(["current", "todo", "todo", "todo", "todo"])
    expect(steps[0]?.at).toBe(T.createdAt)
    expect(steps[1]?.at).toBeNull()
  })

  it("CONFIRMED, PREPARING, DELIVERING: các bước trước done, bước hiện tại current", () => {
    expect(orderSteps(order("CONFIRMED")).steps.map((s) => s.state)).toEqual(["done", "current", "todo", "todo", "todo"])
    expect(orderSteps(order("PREPARING")).steps.map((s) => s.state)).toEqual(["done", "done", "current", "todo", "todo"])
    const delivering = orderSteps(order("DELIVERING")).steps
    expect(delivering.map((s) => s.state)).toEqual(["done", "done", "done", "current", "todo"])
    expect(delivering.map((s) => s.at)).toEqual([T.createdAt, T.confirmedAt, T.preparingAt, T.deliveringAt, null])
  })

  it("COMPLETED: bước 5 là current (trạng thái cuối), có đủ mốc", () => {
    const { steps } = orderSteps(order("COMPLETED"))
    expect(steps.map((s) => s.state)).toEqual(["done", "done", "done", "done", "current"])
    expect(steps[4]?.at).toBe(T.completedAt)
  })

  it("PENDING_PAYMENT: không bước nào current; bước có mốc là done", () => {
    const { steps } = orderSteps(order("PENDING_PAYMENT"))
    expect(steps.some((s) => s.state === "current")).toBe(false)
    expect(steps[0]?.state).toBe("done")
  })

  it("hủy ở bước 1 (khách hủy): chỉ giữ bước có mốc, kèm khối hủy", () => {
    const { steps, cancel } = orderSteps(
      order("CANCELLED", { cancelReason: "CUSTOMER_CANCELLED", cancelNote: "Đặt nhầm món", cancelledAt: "2026-12-08T03:01:00Z" })
    )
    expect(steps).toEqual([{ label: "Chờ quán xác nhận", at: T.createdAt, state: "done" }])
    expect(cancel).toEqual({ reasonLabel: "Bạn đã hủy đơn", note: "Đặt nhầm món", at: "2026-12-08T03:01:00Z" })
  })

  it("hủy ở bước 2 (quán đã xác nhận rồi từ chối): hai bước done", () => {
    const { steps, cancel } = orderSteps(
      order("CANCELLED", {
        confirmedAt: T.confirmedAt,
        cancelReason: "RESTAURANT_REJECTED",
        cancelNote: null,
        cancelledAt: "2026-12-08T03:03:00Z",
      })
    )
    expect(steps.map((s) => s.label)).toEqual(["Chờ quán xác nhận", "Quán đã xác nhận"])
    expect(steps.every((s) => s.state === "done")).toBe(true)
    expect(cancel).toEqual({ reasonLabel: "Quán đã từ chối đơn", note: null, at: "2026-12-08T03:03:00Z" })
  })

  it("lý do lạ: hiện nguyên chuỗi; thiếu lý do → null", () => {
    const odd = orderSteps(order("CANCELLED", { cancelReason: "SOMETHING_NEW" as never, cancelledAt: T.confirmedAt }))
    expect(odd.cancel?.reasonLabel).toBe("SOMETHING_NEW")
    const none = orderSteps(order("CANCELLED", { cancelledAt: T.confirmedAt }))
    expect(none.cancel?.reasonLabel).toBeNull()
  })

  it("thiếu trường thời điểm: lấy mốc từ timeline (dự phòng)", () => {
    const { steps } = orderSteps(
      order("CONFIRMED", {
        confirmedAt: null,
        timeline: [{ fromStatus: "PENDING_CONFIRMATION", toStatus: "CONFIRMED", actorType: "RESTAURANT", note: null, at: T.confirmedAt }],
      })
    )
    expect(steps[1]?.at).toBe(T.confirmedAt)
  })
})
