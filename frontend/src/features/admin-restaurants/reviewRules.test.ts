import { describe, expect, it } from "vitest"
import type { PendingDocumentsItem } from "@/features/admin-restaurants/api/types"
import {
  canReviewDocument,
  needsConfirm,
  profileDecision,
  taskState,
  withoutDocument,
  type ReviewTask,
} from "@/features/admin-restaurants/reviewRules"
import type { ApprovalStatus, DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { documentView, restaurantView } from "@/features/merchant-restaurant/testData"

const ADMIN = 1
const license = (status: DocumentView["status"], extra: Partial<DocumentView> = {}) => documentView(11, { status, ...extra })
const safety = (status: DocumentView["status"], extra: Partial<DocumentView> = {}) =>
  documentView(12, { docType: "FOOD_SAFETY_CERTIFICATE", status, ...extra })
const restaurant = (approvalStatus: ApprovalStatus, documents: DocumentView[], extra: Partial<RestaurantView> = {}) =>
  restaurantView({ approvalStatus, documents, ...extra })

describe("canReviewDocument", () => {
  it.each([
    ["PENDING", "PENDING", true],
    ["APPROVED", "PENDING", true],
    ["REJECTED", "PENDING", false],
    ["PENDING", "APPROVED", false],
    ["PENDING", "REJECTED", false],
    ["APPROVED", "APPROVED", false],
    ["APPROVED", "SUPERSEDED", false],
  ] as const)("hồ sơ %s, giấy %s → %s", (profile, document, expected) => {
    expect(canReviewDocument(profile, document)).toBe(expected)
  })
})

describe("profileDecision", () => {
  it.each([
    ["PENDING", [license("APPROVED"), safety("APPROVED")], "ready"],
    ["PENDING", [license("APPROVED"), safety("PENDING")], "waiting"],
    ["PENDING", [license("PENDING"), safety("PENDING")], "waiting"],
    ["PENDING", [license("APPROVED")], "waiting"],
    ["PENDING", [], "waiting"],
    ["PENDING", [license("REJECTED"), safety("PENDING")], "rejected-document"],
    ["PENDING", [license("APPROVED"), safety("REJECTED")], "rejected-document"],
    ["APPROVED", [license("APPROVED"), safety("APPROVED")], "approved"],
    ["APPROVED", [license("APPROVED"), safety("REJECTED")], "approved"],
    ["REJECTED", [license("REJECTED"), safety("APPROVED")], "rejected"],
  ] as const)("%s (%#) → %s", (status, documents, expected) => {
    expect(profileDecision(restaurant(status, [...documents]))).toBe(expected)
  })

  it("giấy đã duyệt là giấy hiện hành dù có giấy mới hơn bị từ chối", () => {
    const newer = documentView(13, { status: "REJECTED", uploadedAt: "2026-12-01T00:00:00Z" })
    expect(profileDecision(restaurant("PENDING", [newer, license("APPROVED"), safety("APPROVED")]))).toBe("ready")
  })
})

describe("needsConfirm: chỉ duyệt giấy của hồ sơ đang chờ là không hỏi", () => {
  it.each([
    ["approve-document", "PENDING", false],
    ["approve-document", "APPROVED", true],
    ["reject-document", "PENDING", true],
    ["reject-document", "APPROVED", true],
    ["approve-profile", "PENDING", true],
    ["reject-profile", "PENDING", true],
  ] as const)("%s, hồ sơ %s → %s", (kind, status, expected) => {
    expect(needsConfirm(kind, status)).toBe(expected)
  })
})

describe("taskState", () => {
  const base = { restaurantId: 144, restaurantName: "Quán" }
  const approve: ReviewTask = { ...base, kind: "approve-document", document: license("PENDING") }
  const reject: ReviewTask = { ...base, kind: "reject-document", document: license("PENDING") }
  const approveAll: ReviewTask = { ...base, kind: "approve-profile" }
  const rejectAll: ReviewTask = { ...base, kind: "reject-profile" }
  const mine = { reviewedBy: ADMIN }
  const other = { reviewedBy: 9 }

  it.each([
    ["giấy còn chờ", approve, restaurant("APPROVED", [license("PENDING")]), "open"],
    ["mình đã duyệt", approve, restaurant("APPROVED", [license("APPROVED", mine)]), "done"],
    ["người khác đã duyệt", approve, restaurant("APPROVED", [license("APPROVED", other)]), "changed"],
    ["định duyệt mà đã bị từ chối", approve, restaurant("APPROVED", [license("REJECTED", mine)]), "changed"],
    ["mình đã từ chối", reject, restaurant("APPROVED", [license("REJECTED", mine)]), "done"],
    ["giấy đã bị thay", approve, restaurant("APPROVED", [documentView(20, { status: "PENDING" })]), "changed"],
    ["hồ sơ vừa bị từ chối, giấy còn chờ", approve, restaurant("REJECTED", [license("PENDING")]), "changed"],
    ["hồ sơ còn chờ, đủ giấy", approveAll, restaurant("PENDING", [license("APPROVED"), safety("APPROVED")]), "open"],
    ["mình đã duyệt hồ sơ", approveAll, restaurant("APPROVED", [], mine), "done"],
    ["người khác đã từ chối hồ sơ", approveAll, restaurant("REJECTED", [], other), "changed"],
    ["từ chối: hồ sơ còn chờ", rejectAll, restaurant("PENDING", []), "open"],
    ["mình đã từ chối hồ sơ", rejectAll, restaurant("REJECTED", [], mine), "done"],
    ["định từ chối mà đã được duyệt", rejectAll, restaurant("APPROVED", [], mine), "changed"],
  ] as const)("%s", (_name, task, current, expected) => {
    expect(taskState(task, current, ADMIN)).toBe(expected)
  })
})

describe("withoutDocument: bỏ giấy vừa xử lý khỏi danh sách", () => {
  const item = (id: number, ...documents: DocumentView[]): PendingDocumentsItem => ({
    id,
    name: `Quán ${id}`,
    ownerId: 1,
    oldestPendingAt: "2026-12-01T00:00:00Z",
    pendingDocuments: documents,
  })
  const page = (content: PendingDocumentsItem[], totalElements: number, totalPages: number) => ({ content, page: 1, size: 20, totalElements, totalPages })

  it("quán còn giấy khác thì ở lại, tổng không đổi", () => {
    const next = withoutDocument(page([item(1, license("PENDING"), safety("PENDING"))], 1, 1), 1, 11)
    expect(next.content[0].pendingDocuments.map((row) => row.id)).toEqual([12])
    expect(next.totalElements).toBe(1)
  })

  it("giấy cuối thì quán rời danh sách, tổng và số trang giảm theo", () => {
    const next = withoutDocument(page([item(1, license("PENDING"))], 21, 2), 1, 11)
    expect(next).toMatchObject({ content: [], totalElements: 20, totalPages: 1 })
  })

  it("giấy hoặc quán không có trong trang: giữ nguyên", () => {
    const before = page([item(1, license("PENDING"))], 1, 1)
    expect(withoutDocument(before, 1, 99)).toBe(before)
    expect(withoutDocument(before, 2, 11)).toBe(before)
  })
})
