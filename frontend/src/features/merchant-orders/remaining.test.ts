import { describe, expect, it } from "vitest"
import { isUrgent, remainingNow } from "@/features/merchant-orders/remaining"

describe("remainingNow: số giây còn lại lúc này, tính cả thời gian dữ liệu nằm trong bộ nhớ đệm", () => {
  it("vừa nhận: đúng số của máy chủ", () => {
    expect(remainingNow(300, 1_000, 1_000)).toBe(300)
  })

  it("dữ liệu đệm đã cũ 60 giây: trừ đúng 60", () => {
    expect(remainingNow(300, 1_000, 61_000)).toBe(240)
  })

  it("quá hạn khi còn nằm trong đệm: 0, không âm", () => {
    expect(remainingNow(30, 0, 60_000)).toBe(0)
  })

  it("mốc nhận nằm sau lúc tính (không thể có) không cộng thêm giờ", () => {
    expect(remainingNow(30, 5_000, 1_000)).toBe(30)
  })

  it("null (đơn không chờ xác nhận) → 0", () => {
    expect(remainingNow(null, 0, 0)).toBe(0)
  })
})

describe("isUrgent: từ 2 phút trở xuống", () => {
  it.each([
    [121, false],
    [120, true],
    [1, true],
    [0, true],
  ])("%i giây → %s", (seconds, expected) => {
    expect(isUrgent(seconds)).toBe(expected)
  })
})
