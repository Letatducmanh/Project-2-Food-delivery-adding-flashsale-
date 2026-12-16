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

  // 012: fixture `order()` KHÔNG đặt `paymentMethod`, nên mọi ca ở khối này là đường COD năm bước như 009.
  it("PENDING_PAYMENT (không phải VNPAY): không bước nào current; bước có mốc là done", () => {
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

// 012 (FR-535, D174): đơn VNPAY có bảy bước; điều kiện là `paymentMethod === "VNPAY"`.
const VNPAY_LABELS = [
  "Chờ thanh toán",
  "Đã thanh toán",
  "Chờ quán xác nhận",
  "Quán đã xác nhận",
  "Đang chuẩn bị",
  "Đang giao",
  "Hoàn tất",
]
const PAID_AT = "2026-12-08T03:01:00Z"
const toConfirm = (at: string) => ({ fromStatus: null, toStatus: "PENDING_CONFIRMATION" as const, actorType: "SYSTEM", note: null, at })

function vnpay(status: OrderStatus, overrides: Partial<OrderDetail> = {}): OrderDetail {
  return order(status, { paymentMethod: "VNPAY", ...overrides })
}

describe("orderSteps đơn VNPAY: bảy bước (012, FR-535)", () => {
  it("bảy bước đúng nhãn; PENDING_PAYMENT: bước 1 current có mốc createdAt, còn lại todo", () => {
    const { steps, cancel } = orderSteps(vnpay("PENDING_PAYMENT"))
    expect(steps.map((s) => s.label)).toEqual(VNPAY_LABELS)
    expect(steps.map((s) => s.state)).toEqual(["current", "todo", "todo", "todo", "todo", "todo", "todo"])
    expect(steps[0]?.at).toBe(T.createdAt)
    expect(cancel).toBeNull()
  })

  it("chỉ đúng khi paymentMethod = VNPAY: đơn COD có payment truyền vào vẫn năm bước", () => {
    const { steps } = orderSteps(order("PENDING_CONFIRMATION"), { paidAt: PAID_AT })
    expect(steps.map((s) => s.label)).toEqual(LABELS)
    const explicitCod = orderSteps(order("PENDING_CONFIRMATION", { paymentMethod: "COD" }), { paidAt: PAID_AT })
    expect(explicitCod.steps).toHaveLength(5)
  })

  it("PENDING_CONFIRMATION: 'Đã thanh toán' lấy paidAt của payment; 'Chờ quán xác nhận' lấy mốc timeline", () => {
    const { steps } = orderSteps(
      vnpay("PENDING_CONFIRMATION", { timeline: [toConfirm("2026-12-08T03:01:05Z")] }),
      { paidAt: PAID_AT }
    )
    expect(steps.map((s) => s.state)).toEqual(["done", "done", "current", "todo", "todo", "todo", "todo"])
    expect(steps[0]?.at).toBe(T.createdAt)
    expect(steps[1]?.at).toBe(PAID_AT)
    expect(steps[2]?.at).toBe("2026-12-08T03:01:05Z")
  })

  it("thiếu payment: 'Đã thanh toán' dùng mốc chuyển sang PENDING_CONFIRMATION của timeline", () => {
    const { steps } = orderSteps(vnpay("PENDING_CONFIRMATION", { timeline: [toConfirm(PAID_AT)] }))
    expect(steps[1]?.at).toBe(PAID_AT)
    expect(steps[1]?.state).toBe("done")
  })

  it("CONFIRMED đến COMPLETED: các bước trước done, bước hiện tại current", () => {
    const base = { timeline: [toConfirm(PAID_AT)] }
    expect(orderSteps(vnpay("CONFIRMED", base), { paidAt: PAID_AT }).steps.map((s) => s.state)).toEqual([
      "done", "done", "done", "current", "todo", "todo", "todo",
    ])
    expect(orderSteps(vnpay("DELIVERING", base), { paidAt: PAID_AT }).steps.map((s) => s.state)).toEqual([
      "done", "done", "done", "done", "done", "current", "todo",
    ])
    const completed = orderSteps(vnpay("COMPLETED", base), { paidAt: PAID_AT }).steps
    expect(completed.map((s) => s.state)).toEqual(["done", "done", "done", "done", "done", "done", "current"])
    expect(completed[6]?.at).toBe(T.completedAt)
  })

  it("đã qua bước thanh toán mà không có mốc nào: bước 'Đã thanh toán' vẫn done (mốc null)", () => {
    const { steps } = orderSteps(vnpay("PREPARING"))
    expect(steps[1]).toEqual({ label: "Đã thanh toán", at: null, state: "done" })
  })

  it("hủy khi chờ thanh toán (thất bại hoặc quá hạn): chỉ giữ 'Chờ thanh toán' rồi khối hủy", () => {
    const { steps, cancel } = orderSteps(
      vnpay("CANCELLED", { cancelReason: "PAYMENT_TIMEOUT", cancelledAt: "2026-12-08T03:11:00Z" })
    )
    expect(steps).toEqual([{ label: "Chờ thanh toán", at: T.createdAt, state: "done" }])
    expect(cancel?.reasonLabel).not.toBeNull()
    expect(cancel?.at).toBe("2026-12-08T03:11:00Z")
  })

  it("hủy sau khi đã trả (quán từ chối): giữ ba bước đã qua rồi khối hủy", () => {
    const { steps, cancel } = orderSteps(
      vnpay("CANCELLED", {
        cancelReason: "RESTAURANT_REJECTED",
        cancelledAt: "2026-12-08T03:03:00Z",
        timeline: [toConfirm(PAID_AT)],
      }),
      { paidAt: PAID_AT }
    )
    expect(steps.map((s) => s.label)).toEqual(["Chờ thanh toán", "Đã thanh toán", "Chờ quán xác nhận"])
    expect(steps.every((s) => s.state === "done")).toBe(true)
    expect(cancel?.at).toBe("2026-12-08T03:03:00Z")
  })

  it("thanh toán đến SAU khi đơn đã hủy (trả muộn): không tính là bước đã qua", () => {
    const { steps } = orderSteps(
      vnpay("CANCELLED", { cancelReason: "PAYMENT_TIMEOUT", cancelledAt: "2026-12-08T03:11:00Z" }),
      { paidAt: "2026-12-08T03:12:00Z" }
    )
    expect(steps.map((s) => s.label)).toEqual(["Chờ thanh toán"])
  })

  it("khách hủy lúc chờ thanh toán: lý do 'Bạn đã hủy đơn'", () => {
    const { cancel } = orderSteps(vnpay("CANCELLED", { cancelReason: "CUSTOMER_CANCELLED", cancelledAt: "2026-12-08T03:02:00Z" }))
    expect(cancel?.reasonLabel).toBe("Bạn đã hủy đơn")
  })
})
