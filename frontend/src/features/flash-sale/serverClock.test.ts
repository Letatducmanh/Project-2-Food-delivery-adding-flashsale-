import { describe, expect, it } from "vitest"
import { serverNowAt } from "@/features/flash-sale/serverClock"

describe("serverNowAt", () => {
  const clock = { serverTime: "2026-12-27T05:00:00Z", receivedAt: 1_000 }

  it("cộng thời gian đã trôi từ lúc nhận: dữ liệu đệm cũ 3 phút vẫn ra giờ đúng", () => {
    expect(serverNowAt(clock, 1_000 + 180_000)).toBe("2026-12-27T05:03:00.000Z")
  })

  it("vừa nhận xong thì đúng bằng giờ máy chủ gửi", () => {
    expect(serverNowAt(clock, 1_000)).toBe("2026-12-27T05:00:00.000Z")
  })

  it("mốc nhận lớn hơn hiện tại thì không lùi giờ máy chủ", () => {
    expect(serverNowAt(clock, 500)).toBe("2026-12-27T05:00:00.000Z")
  })

  it("giờ máy chủ sai dạng thì không có giờ, không rơi về giờ máy khách", () => {
    expect(serverNowAt({ serverTime: "khong-phai-gio", receivedAt: 0 }, 10)).toBeUndefined()
  })
})
