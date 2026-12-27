import { describe, expect, it } from "vitest"
import {
  entryState,
  findItem,
  isUnclear,
  lockReason,
  maxQuantity,
  otherItems,
  reserveFailure,
} from "@/features/flash-sale/purchaseView"
import { active, item, scheduled } from "@/features/flash-sale/testData"
import { ApiError } from "@/lib/errors"

const ID = "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33"
const http = (status: number, code?: string, details?: Record<string, unknown>) =>
  new ApiError({ kind: "http", status, code, details, message: "x" })

describe("trạng thái khi vào trang mua", () => {
  it("tìm món trong mọi phiên", () => {
    expect(findItem([active(), scheduled()], 35)?.session.sessionId).toBe(8)
    expect(findItem([active()], 99)).toBeUndefined()
  })

  it.each([
    ["phiên mở, còn suất", [active()], 31, false, "open"],
    ["phiên mở, hết suất", [active({ items: [item({ remaining: 0 })] })], 31, false, "soldOut"],
    ["quá giờ kết thúc mà máy chủ chưa đóng", [active()], 31, true, "ended"],
    ["phiên chưa mở", [active(), scheduled()], 35, false, "upcoming"],
    ["không có món", [active()], 99, false, "notFound"],
    ["không có phiên nào", [], 31, false, "notFound"],
    ["không thấy món vì chưa đọc được số suất", [active({ itemsAvailable: false, items: [] })], 31, false, "notLoaded"],
  ] as const)("%s", (_name, sessions, id, expired, expected) => {
    expect(entryState([...sessions], id, expired)).toBe(expected)
  })
})

describe("khóa nút khi khách đang nhập", () => {
  const known = { session: active(), item: item() }
  it.each([
    ["vẫn còn suất", [active()], false, null],
    ["hết suất", [active({ items: [item({ remaining: 0 })] })], false, "soldOut"],
    ["quá giờ kết thúc", [active()], true, "ended"],
    ["phiên biến mất", [scheduled()], false, "ended"],
    ["phiên biến mất, phiên khác chưa đọc được", [active({ sessionId: 9, itemsAvailable: false, items: [] })], false, "ended"],
    ["chưa đọc được số suất", [active({ itemsAvailable: false, items: [] })], false, "notLoaded"],
    ["món bị gỡ khỏi phiên", [active({ items: [item({ itemId: 32 })] })], false, "withdrawn"],
  ] as const)("%s", (_name, sessions, expired, expected) => {
    expect(lockReason([...sessions], known, expired)).toBe(expected)
  })
})

describe("số lượng và gợi ý", () => {
  it("tối đa là số nhỏ hơn giữa mức mỗi khách và số suất còn", () => {
    expect(maxQuantity(item({ maxPerCustomer: 2, remaining: 87 }))).toBe(2)
    expect(maxQuantity(item({ maxPerCustomer: 2, remaining: 1 }))).toBe(1)
    expect(maxQuantity(item({ maxPerCustomer: 2, remaining: 0 }))).toBe(2)
  })

  it("gợi ý tối đa hai món khác còn suất cùng phiên", () => {
    const items = [item(), item({ itemId: 1, remaining: 0 }), item({ itemId: 2 }), item({ itemId: 3 }), item({ itemId: 4 })]
    expect(otherItems(active({ items }), 31).map((i) => i.itemId)).toEqual([2, 3])
    expect(otherItems(active(), 31)).toEqual([])
    expect(otherItems(scheduled(), 31)).toEqual([])
  })
})

describe("kết quả gửi", () => {
  it("không rõ kết quả: mất mạng, hết giờ chờ, 5xx", () => {
    expect(isUnclear(new ApiError({ kind: "network", message: "x" }))).toBe(true)
    expect(isUnclear(new ApiError({ kind: "timeout", message: "x" }))).toBe(true)
    expect(isUnclear(http(503, "RESERVATION_UNAVAILABLE"))).toBe(true)
    expect(isUnclear(http(429))).toBe(false)
    expect(isUnclear(http(409, "SOLD_OUT"))).toBe(false)
  })

  it.each([
    ["có mã, lần trước không rõ", { reservationId: ID, expiresAt: "x" }, true, { kind: "recovered", reservationId: ID }],
    ["có mã, lần trước rõ", { reservationId: ID }, false, { kind: "already", reservationId: ID }],
    ["không mã, lần trước không rõ", undefined, true, { kind: "already" }],
    ["mã sai dạng", { reservationId: "../x" }, true, { kind: "already" }],
  ])("ALREADY_RESERVED %s", (_name, details, unclear, expected) => {
    expect(reserveFailure(http(409, "ALREADY_RESERVED", details), unclear)).toEqual(expected)
  })

  it("các mã khác", () => {
    expect(reserveFailure(http(409, "SOLD_OUT"), false)).toEqual({ kind: "soldOut" })
    for (const [code, reason] of [["SESSION_ENDED", "ended"], ["ITEM_WITHDRAWN", "withdrawn"], ["ITEM_NOT_FOUND", "notFound"]]) {
      expect(reserveFailure(http(409, code), false)).toEqual({ kind: "closed", reason })
    }
    for (const code of ["SESSION_NOT_STARTED", "LIMIT_EXCEEDED", "PURCHASE_BUSY", "LA"]) {
      expect(reserveFailure(http(409, code), false)).toEqual({ kind: "failed" })
    }
  })
})
