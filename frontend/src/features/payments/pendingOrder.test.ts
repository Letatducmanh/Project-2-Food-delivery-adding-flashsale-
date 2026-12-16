import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { PENDING_ORDER_KEY, readPendingOrder, rememberPendingOrder } from "@/features/payments/pendingOrder"

// D171, FR-516: mã đơn chờ kết quả, chỉ là chuỗi chữ số trong sessionStorage.

beforeEach(() => {
  sessionStorage.clear()
})

afterEach(() => {
  vi.restoreAllMocks()
  sessionStorage.clear()
})

describe("pendingOrder (D171)", () => {
  it("khóa đúng giaodoan.payment.pendingOrder.v1", () => {
    expect(PENDING_ORDER_KEY).toBe("giaodoan.payment.pendingOrder.v1")
  })

  it("ghi rồi đọc đúng", () => {
    rememberPendingOrder(1042)
    expect(readPendingOrder()).toBe(1042)
    expect(sessionStorage.getItem(PENDING_ORDER_KEY)).toBe("1042")
  })

  it("chưa ghi → null", () => {
    expect(readPendingOrder()).toBeNull()
  })

  it("ghi lần hai đè lần một", () => {
    rememberPendingOrder(1)
    rememberPendingOrder(2)
    expect(readPendingOrder()).toBe(2)
  })

  it("giá trị lưu chỉ gồm chữ số (FR-516) và là thứ duy nhất trong sessionStorage", () => {
    rememberPendingOrder(987654)
    expect(sessionStorage.getItem(PENDING_ORDER_KEY)).toMatch(/^[1-9]\d{0,15}$/)
    expect(sessionStorage.length).toBe(1)
    expect(localStorage.length).toBe(0)
  })

  it.each(["", "0", "-5", "12a", "1.5", " 7", "7 ", "abc", "0123", "12345678901234567", "1e3", "NaN", "{}"])(
    "giá trị hỏng %j → null",
    (raw) => {
      sessionStorage.setItem(PENDING_ORDER_KEY, raw)
      expect(readPendingOrder()).toBeNull()
    }
  )

  it("16 chữ số vẫn hợp lệ, 17 chữ số thì không", () => {
    sessionStorage.setItem(PENDING_ORDER_KEY, "1234567890123456")
    expect(readPendingOrder()).toBe(1234567890123456)
    sessionStorage.setItem(PENDING_ORDER_KEY, "12345678901234567")
    expect(readPendingOrder()).toBeNull()
  })

  it("không ghi mã đơn không hợp lệ (0, âm, không nguyên)", () => {
    rememberPendingOrder(0)
    rememberPendingOrder(-3)
    rememberPendingOrder(2.5)
    rememberPendingOrder(Number.NaN)
    expect(sessionStorage.length).toBe(0)
  })

  it("sessionStorage ném lỗi khi ghi: không văng ngoại lệ", () => {
    vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
      throw new DOMException("chặn", "SecurityError")
    })
    expect(() => rememberPendingOrder(5)).not.toThrow()
  })

  it("sessionStorage ném lỗi khi đọc: trả null, không văng ngoại lệ", () => {
    vi.spyOn(Storage.prototype, "getItem").mockImplementation(() => {
      throw new DOMException("chặn", "SecurityError")
    })
    expect(() => readPendingOrder()).not.toThrow()
    expect(readPendingOrder()).toBeNull()
  })
})
