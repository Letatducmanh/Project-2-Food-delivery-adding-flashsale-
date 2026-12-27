import { describe, expect, it } from "vitest"
import type { ReleaseReason } from "@/features/flash-sale/api/types"
import {
  isPaid,
  reservationPollInterval,
  reservationScreen,
  type OrderPart,
  type ScreenInput,
} from "@/features/flash-sale/reservationView"
import type { PaymentResponse, PaymentStatusView } from "@/features/payments/api/types"

const pay = (paymentStatus: PaymentStatusView["paymentStatus"], over: Partial<PaymentStatusView> = {}): PaymentResponse => ({
  orderId: 61,
  orderCode: "DH-0061",
  method: "VNPAY",
  amount: 105000,
  paymentStatus,
  paymentDeadline: null,
  paymentRemainingSeconds: paymentStatus === "PENDING" ? 280 : null,
  paidAt: null,
  refundedAt: null,
  latestTransaction: null,
  refund: null,
  ...over,
})
const preparing: PaymentResponse = { orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds: 1 }
const waiting: OrderPart = { status: "PENDING_PAYMENT", paymentStatus: "UNPAID" }
const paidOrder: OrderPart = { status: "PENDING_CONFIRMATION", paymentStatus: "PAID" }
const cancelled: OrderPart = { status: "CANCELLED", paymentStatus: "UNPAID" }

const base: ScreenInput = {
  reservation: { status: "RESERVED", releaseReason: null },
  orderFailed: false,
  holdExpired: false,
  payExpired: false,
  slow: false,
}
const ordered = { reservation: { status: "ORDERED", releaseReason: null } } as const
const released = (releaseReason: ReleaseReason | null) => ({ reservation: { status: "RELEASED", releaseReason } }) as const

describe("reservationScreen", () => {
  it.each<[string, Partial<ScreenInput>, unknown]>([
    ["RESERVED còn giờ", {}, { kind: "creating", slow: false }],
    ["RESERVED quá 20 giây", { slow: true }, { kind: "creating", slow: true }],
    ["RESERVED đã hết giờ", { holdExpired: true, slow: true }, { kind: "expiring" }],
    ["ORDERED đơn đang tải", { ...ordered }, { kind: "orderLoading" }],
    ["ORDERED đơn đang tải, đã qua hạn giữ: chưa biết đã trả chưa", { ...ordered, holdExpired: true }, { kind: "orderLoading" }],
    ["ORDERED đơn lỗi", { ...ordered, orderFailed: true }, { kind: "orderFailed" }],
    ["ORDERED chờ trả tiền", { ...ordered, order: waiting, payment: pay("PENDING") }, { kind: "ready" }],
    ["ORDERED chờ trả tiền, thanh toán đang chuẩn bị", { ...ordered, order: waiting, payment: preparing }, { kind: "ready" }],
    ["ORDERED làm mới lỗi mà có đơn cũ", { ...ordered, order: waiting, orderFailed: true }, { kind: "ready" }],
    ["ORDERED chờ trả tiền đã hết giờ", { ...ordered, order: waiting, payment: pay("PENDING"), payExpired: true }, { kind: "expiring" }],
    ["ORDERED payment PAID trước đơn", { ...ordered, order: waiting, payment: pay("PAID"), payExpired: true }, { kind: "paid" }],
    ["ORDERED đơn đã trả", { ...ordered, order: paidOrder }, { kind: "paid" }],
    ["COMPLETED", { reservation: { status: "COMPLETED", releaseReason: null } }, { kind: "paid" }],
    ["ORDERED đơn hủy, chưa biết thanh toán", { ...ordered, order: cancelled }, { kind: "cancelled", notCharged: false }],
    ["ORDERED đơn hủy sau khi trả", { ...ordered, order: cancelled, payment: pay("PAID", { paidAt: "x" }) }, { kind: "cancelled", notCharged: false }],
    ["ORDERED payment FAILED", { ...ordered, order: waiting, payment: pay("FAILED") }, { kind: "cancelled", notCharged: true }],
    ["ORDERED payment CANCELLED", { ...ordered, order: waiting, payment: pay("CANCELLED") }, { kind: "cancelled", notCharged: true }],
    ["RELEASED quá hạn", released("PAYMENT_TIMEOUT"), { kind: "released", reason: "PAYMENT_TIMEOUT", notCharged: false }],
    ["RELEASED quá hạn, thanh toán xác nhận chưa thu", { ...released("PAYMENT_TIMEOUT"), payment: pay("CANCELLED") }, { kind: "released", reason: "PAYMENT_TIMEOUT", notCharged: true }],
    ["RELEASED quá hạn, có tiền về muộn", { ...released("PAYMENT_TIMEOUT"), payment: pay("CANCELLED", { refund: { status: "PENDING", reason: "LATE_PAYMENT" } }) }, { kind: "released", reason: "PAYMENT_TIMEOUT", notCharged: false }],
    ["RELEASED đơn hủy", released("ORDER_CANCELLED"), { kind: "released", reason: "ORDER_CANCELLED", notCharged: false }],
    ["RELEASED không có đơn: chưa từng có gì để trừ tiền", released("ORDER_NOT_CREATED"), { kind: "released", reason: "ORDER_NOT_CREATED", notCharged: true }],
    ["RELEASED thiếu lý do", released(null), { kind: "released", reason: null, notCharged: false }],
  ])("%s", (_name, over, expected) => {
    expect(reservationScreen({ ...base, ...over })).toEqual(expected)
  })
})

describe("isPaid", () => {
  it("đã trả theo đơn hoặc theo payment; đơn hủy thì không", () => {
    expect(isPaid(paidOrder, undefined)).toBe(true)
    expect(isPaid(waiting, pay("PAID"))).toBe(true)
    expect(isPaid(waiting, pay("PENDING"))).toBe(false)
    expect(isPaid(undefined, undefined)).toBe(false)
    expect(isPaid({ status: "CANCELLED", paymentStatus: "PAID" }, pay("PAID"))).toBe(false)
  })
})

describe("reservationPollInterval", () => {
  const poll = { status: "RESERVED", notFound: false, slow: false, paid: false } as const
  it.each([
    ["đang tạo đơn", {}, 1500],
    ["đang tạo đơn quá 20 giây", { slow: true }, 5000],
    ["có đơn, chưa trả", { status: "ORDERED" }, 5000],
    ["có đơn, đã trả", { status: "ORDERED", paid: true }, false],
    ["đã trả suất", { status: "RELEASED" }, false],
    ["hoàn tất", { status: "COMPLETED" }, false],
    ["404", { status: undefined, notFound: true }, false],
    ["lần đầu lỗi tạm", { status: undefined }, 5000],
  ] as const)("%s", (_name, over, expected) => {
    expect(reservationPollInterval({ ...poll, ...over })).toBe(expected)
  })
})
