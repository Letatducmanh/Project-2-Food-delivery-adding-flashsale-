import { describe, expect, it } from "vitest"
import type { SessionStatus } from "@/features/merchant-flash-sale/api/types"
import {
  cancelTaskState,
  canReview,
  editorState,
  isEditSaved,
  isEditable,
  isSameSession,
  latestSessionStatus,
  reviewTaskState,
  withItem,
  withSession,
  type CancelTask,
  type ReviewTask,
} from "@/features/admin-flash-sale/sessionRules"
import { adminRegistration, adminSession } from "@/test/adminData"

const ME = 1
const OTHER = 9
const pageOf = <T,>(content: T[]) => ({ content, page: 0, size: 20, totalElements: content.length + 20, totalPages: 2 })

it.each<[SessionStatus, boolean]>([
  ["SCHEDULED", true],
  ["ACTIVE", false],
  ["ENDED", false],
  ["CANCELLED", false],
])("phiên %s sửa, hủy được: %s", (status, expected) => {
  expect(isEditable(status)).toBe(expected)
})

it("chỉ duyệt được đăng ký đang chờ của phiên sắp diễn ra", () => {
  expect(canReview("PENDING", "SCHEDULED")).toBe(true)
  for (const status of ["APPROVED", "REJECTED", "REMOVED"] as const) expect(canReview(status, "SCHEDULED")).toBe(false)
  for (const session of ["ACTIVE", "ENDED", "CANCELLED"] as const) expect(canReview("PENDING", session)).toBe(false)
})

it.each<[SessionStatus, SessionStatus | undefined, SessionStatus]>([
  ["SCHEDULED", undefined, "SCHEDULED"],
  ["SCHEDULED", "ACTIVE", "ACTIVE"],
  ["ACTIVE", "SCHEDULED", "ACTIVE"],
  ["ENDED", "ACTIVE", "ENDED"],
  ["SCHEDULED", "CANCELLED", "CANCELLED"],
])("phiên ghi %s, đăng ký ghi %s: trạng thái mới nhất là %s", (session, item, expected) => {
  expect(latestSessionStatus(session, item)).toBe(expected)
})

describe("cùng một phiên", () => {
  const draft = { name: " Tối 19h ", startAt: "2026-12-29T19:00:00+07:00", endAt: "2026-12-29T20:00:00+07:00" }
  const same = { name: "Tối 19h", startAt: "2026-12-29T12:00:00Z", endAt: "2026-12-29T13:00:00Z" }

  it("trùng tên, giờ bắt đầu, giờ kết thúc, dù ghi khác múi giờ", () => {
    expect(isSameSession(same, draft)).toBe(true)
  })

  it.each([{ name: "Tối 20h" }, { startAt: "2026-12-29T12:01:00Z" }, { endAt: "2026-12-29T13:01:00Z" }])("khác %j thì không phải", (change) => {
    expect(isSameSession({ ...same, ...change }, draft)).toBe(false)
  })

  it("đã lưu lần sửa: trùng nội dung và máy chủ đã tăng phiên bản", () => {
    const before = adminSession(7, { version: 2 })
    expect(isEditSaved(before, adminSession(7, { ...same, version: 3 }), draft)).toBe(true)
    expect(isEditSaved(before, adminSession(7, { ...same, version: 2 }), draft)).toBe(false)
    expect(isEditSaved(before, adminSession(7, { version: 3 }), draft)).toBe(false)
  })
})

describe("hộp tạo và sửa phiên khi có dữ liệu mới", () => {
  const sent = { name: "Phiên 7", startAt: "2026-12-28T18:00:00+07:00", endAt: "2026-12-28T19:00:00+07:00" }

  it("tạo: chưa gửi thì không kết luận; phiên trùng cả ba và sắp diễn ra là phiên vừa tạo", () => {
    expect(editorState(null, null, [adminSession(7)])).toBe("open")
    expect(editorState(null, sent, [adminSession(7)])).toBe("saved")
    expect(editorState(null, sent, [adminSession(7, { status: "CANCELLED" })])).toBe("open")
    expect(editorState(null, sent, [adminSession(7, { name: "Khác" })])).toBe("open")
  })

  it("sửa: máy chủ đã lưu đúng nội dung vừa gửi", () => {
    const before = adminSession(7, { name: "Tên cũ" })
    expect(editorState(before, sent, [adminSession(7, { version: 1 })])).toBe("saved")
    expect(editorState(before, sent, [before])).toBe("open")
    // Lưu xong rồi phiên mở ngay: vẫn là đã lưu.
    expect(editorState(before, sent, [adminSession(7, { version: 2, status: "ACTIVE" })])).toBe("saved")
  })

  it("sửa: phiên đã mở, bị hủy, hoặc không còn", () => {
    expect(editorState(adminSession(7), null, [adminSession(7, { status: "ACTIVE" })])).toBe("closed")
    expect(editorState(adminSession(7), null, [adminSession(7, { status: "CANCELLED" })])).toBe("closed")
    expect(editorState(adminSession(7), null, [])).toBe("closed")
  })
})

describe("việc hủy phiên", () => {
  const task: CancelTask = { session: adminSession(7) }

  it("còn sắp diễn ra thì còn hủy được", () => {
    expect(cancelTaskState(task, [adminSession(7, { version: 4 })], undefined)).toBe("open")
  })

  it("đã hủy đúng với lý do vừa gửi: chính mình làm; lý do khác hoặc chưa gửi: nơi khác làm", () => {
    const cancelled = [adminSession(7, { status: "CANCELLED", cancelReason: "Trùng sự kiện" })]
    expect(cancelTaskState(task, cancelled, "Trùng sự kiện")).toBe("done")
    expect(cancelTaskState(task, cancelled, "Lý do khác")).toBe("changed")
    expect(cancelTaskState(task, cancelled, undefined)).toBe("changed")
  })

  it("phiên đã mở, hoặc không còn trong danh sách", () => {
    expect(cancelTaskState(task, [adminSession(7, { status: "ACTIVE" })], "x")).toBe("changed")
    expect(cancelTaskState(task, [adminSession(8)], "x")).toBe("changed")
  })
})

describe("việc duyệt đăng ký", () => {
  const approve: ReviewTask = { kind: "approve", item: adminRegistration(31) }
  const reject: ReviewTask = { kind: "reject", item: adminRegistration(31) }

  it("còn chờ và phiên chưa mở", () => {
    expect(reviewTaskState(approve, [adminRegistration(31)], ME)).toBe("open")
  })

  it("chính mình đã duyệt; vẫn đúng khi phiên vừa mở ngay sau đó", () => {
    expect(reviewTaskState(approve, [adminRegistration(31, { status: "APPROVED", reviewedBy: ME })], ME)).toBe("done")
    expect(reviewTaskState(approve, [adminRegistration(31, { status: "APPROVED", reviewedBy: ME, sessionStatus: "ACTIVE" })], ME)).toBe("done")
    expect(reviewTaskState(reject, [adminRegistration(31, { status: "REJECTED", reviewedBy: ME })], ME)).toBe("done")
  })

  it("quản trị viên khác đã xử lý, kết quả ngược lại, phiên đã mở, không còn đăng ký", () => {
    expect(reviewTaskState(approve, [adminRegistration(31, { status: "APPROVED", reviewedBy: OTHER })], ME)).toBe("changed")
    expect(reviewTaskState(approve, [adminRegistration(31, { status: "REJECTED", reviewedBy: ME })], ME)).toBe("changed")
    expect(reviewTaskState(approve, [adminRegistration(31, { sessionStatus: "ACTIVE" })], ME)).toBe("changed")
    expect(reviewTaskState(approve, [], ME)).toBe("changed")
  })
})

describe("danh sách sau một thao tác", () => {
  it("phiên vừa hủy: đang xem tất cả thì đổi tại chỗ, đang lọc thì rời danh sách", () => {
    const page = pageOf([adminSession(7), adminSession(8)])
    const cancelled = adminSession(7, { status: "CANCELLED" })
    expect(withSession(page, null, cancelled).content.map((row) => row.status)).toEqual(["CANCELLED", "SCHEDULED"])
    const filtered = withSession(page, "SCHEDULED", cancelled)
    expect(filtered.content.map((row) => row.id)).toEqual([8])
    expect([filtered.totalElements, filtered.totalPages]).toEqual([21, 2])
    expect(withSession(page, null, adminSession(9))).toBe(page)
  })

  it("đăng ký vừa duyệt: lọc 'Chờ duyệt' thì rời danh sách, lọc đúng trạng thái mới thì ở lại", () => {
    const page = pageOf([adminRegistration(31), adminRegistration(32)])
    const approved = adminRegistration(31, { status: "APPROVED" })
    expect(withItem(page, "PENDING", approved).content.map((row) => row.id)).toEqual([32])
    expect(withItem(page, null, approved).content[0].status).toBe("APPROVED")
    expect(withItem(page, "APPROVED", approved).content).toHaveLength(2)
  })
})
