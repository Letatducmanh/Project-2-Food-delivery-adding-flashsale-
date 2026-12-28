import { describe, expect, it } from "vitest"
import type { FlashSaleSession } from "@/features/flash-sale/api/types"
import type { RegistrationStatus, SessionStatus } from "@/features/merchant-flash-sale/api/types"
import { registrationNotes, sessionDirectory } from "@/features/merchant-flash-sale/registrationView"
import { registration, session } from "@/features/merchant-flash-sale/testData"

const CANCELLED = "Phiên đã hủy nên món không được bán."
const NEVER_REVIEWED = "Phiên đã mở khi chưa duyệt nên món không được bán."
const REASON = "Lý do: Mức giảm quá thấp"

describe("registrationNotes: dòng nhỏ dưới trạng thái", () => {
  it.each<[RegistrationStatus, SessionStatus, string[]]>([
    ["PENDING", "SCHEDULED", []],
    ["PENDING", "ACTIVE", [NEVER_REVIEWED]],
    ["PENDING", "ENDED", [NEVER_REVIEWED]],
    ["PENDING", "CANCELLED", [CANCELLED]],
    ["APPROVED", "SCHEDULED", []],
    ["APPROVED", "ACTIVE", []],
    ["APPROVED", "ENDED", []],
    ["APPROVED", "CANCELLED", [CANCELLED]],
    ["REJECTED", "SCHEDULED", [REASON]],
    ["REJECTED", "ACTIVE", [REASON]],
    ["REJECTED", "ENDED", [REASON]],
    ["REJECTED", "CANCELLED", [REASON, CANCELLED]],
    ["REMOVED", "SCHEDULED", [REASON]],
    ["REMOVED", "ACTIVE", [REASON]],
    ["REMOVED", "ENDED", [REASON]],
    ["REMOVED", "CANCELLED", [REASON, CANCELLED]],
  ])("%s, phiên %s", (status, sessionStatus, expected) => {
    const reviewNote = status === "REJECTED" || status === "REMOVED" ? "Mức giảm quá thấp" : null
    expect(registrationNotes({ status, sessionStatus, reviewNote })).toEqual(expected)
  })

  it("bị từ chối mà máy chủ không trả lý do: không hiện 'Lý do: null'", () => {
    expect(registrationNotes(registration(1, { status: "REJECTED", reviewNote: null }))).toEqual([])
  })
})

describe("sessionDirectory: ghép tên phiên từ hai nguồn", () => {
  const open: FlashSaleSession = {
    sessionId: 5,
    name: "Flash Sale trưa 12h",
    startAt: "2026-12-28T05:00:00Z",
    endAt: "2026-12-28T06:00:00Z",
    status: "ACTIVE",
    itemsAvailable: true,
    items: [],
  }

  it("phiên sắp mở từ API chủ quán, phiên đang mở từ API công khai", () => {
    const directory = sessionDirectory([session(7, { name: "Flash Sale tối 18h" })], [open])
    expect(directory.get(7)?.name).toBe("Flash Sale tối 18h")
    expect(directory.get(5)).toMatchObject({ name: "Flash Sale trưa 12h", startAt: "2026-12-28T05:00:00Z", endAt: "2026-12-28T06:00:00Z" })
    expect(directory.get(99)).toBeUndefined()
  })

  it("một hoặc cả hai nguồn chưa có: dùng phần còn lại", () => {
    expect([...sessionDirectory(undefined, [open]).keys()]).toEqual([5])
    expect([...sessionDirectory([session(7)], undefined).keys()]).toEqual([7])
    expect(sessionDirectory(undefined, undefined).size).toBe(0)
  })
})
