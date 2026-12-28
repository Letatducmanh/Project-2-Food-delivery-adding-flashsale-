import { describe, expect, it } from "vitest"
import type { ApprovalStatus, DocumentView } from "@/features/merchant-restaurant/api/types"
import { adminReplied, canEditProfile, documentAction, documentRows, isWaitingForAdmin, resubmitState } from "@/features/merchant-restaurant/profileRules"
import { documentView, restaurantView } from "@/features/merchant-restaurant/testData"

const profile = (approvalStatus: ApprovalStatus, ...statuses: Array<DocumentView["status"]>) =>
  restaurantView({ approvalStatus, documents: statuses.map((status, index) => documentView(index + 1, { status })) })
const LICENSE = "BUSINESS_LICENSE"

describe("sửa thông tin, logo, ảnh bìa, mô tả", () => {
  it.each([
    ["PENDING", false],
    ["REJECTED", true],
    ["APPROVED", true],
  ] as const)("%s → %s", (status, expected) => {
    expect(canEditProfile(status)).toBe(expected)
  })
})

describe("nộp giấy", () => {
  it.each(["PENDING", "APPROVED", "REJECTED"] as const)("hồ sơ chờ duyệt, giấy %s: khóa", (status) => {
    expect(documentAction(profile("PENDING", status), LICENSE)).toBeNull()
  })

  it.each([
    ["REJECTED", { label: "Thay giấy", locked: false, replacesPending: false }],
    ["PENDING", { label: "Thay giấy", locked: false, replacesPending: true }],
    ["APPROVED", { label: "Thay giấy", locked: true, replacesPending: false }],
  ] as const)("hồ sơ bị từ chối, giấy %s", (status, expected) => {
    expect(documentAction(profile("REJECTED", status), LICENSE)).toEqual(expected)
  })

  it.each([
    [["APPROVED"], false],
    [["APPROVED", "PENDING"], true],
    [["APPROVED", "REJECTED"], false],
  ] as const)("hồ sơ đã duyệt, giấy %j: nộp được", (statuses, replacesPending) => {
    expect(documentAction(profile("APPROVED", ...statuses), LICENSE)).toEqual({ label: "Nộp giấy mới", locked: false, replacesPending })
  })

  it("chỉ xét giấy cùng loại", () => {
    const restaurant = restaurantView({
      approvalStatus: "REJECTED",
      documents: [documentView(1, { status: "APPROVED" }), documentView(2, { docType: "FOOD_SAFETY_CERTIFICATE", status: "REJECTED" })],
    })
    expect(documentAction(restaurant, "BUSINESS_LICENSE")?.locked).toBe(true)
    expect(documentAction(restaurant, "FOOD_SAFETY_CERTIFICATE")?.locked).toBe(false)
  })
})

describe("gửi lại", () => {
  it.each([
    ["PENDING", ["PENDING"], "hidden"],
    ["APPROVED", ["APPROVED", "REJECTED"], "hidden"],
    ["REJECTED", ["REJECTED"], "documents"],
    ["REJECTED", ["PENDING"], "ready"],
    ["REJECTED", ["APPROVED"], "ready"],
    // Máy chủ xét giấy hiện hành: đã có giấy được duyệt thì giấy bị từ chối cùng loại không chặn.
    ["REJECTED", ["APPROVED", "REJECTED"], "ready"],
  ] as const)("hồ sơ %s, giấy %j → %s", (status, documents, expected) => {
    expect(resubmitState(profile(status, ...documents))).toBe(expected)
  })
})

describe("đang chờ quản trị viên", () => {
  it.each([
    ["PENDING", ["APPROVED"], true],
    ["APPROVED", ["APPROVED", "PENDING"], true],
    ["REJECTED", ["PENDING"], true],
    ["APPROVED", ["APPROVED", "REJECTED"], false],
    ["REJECTED", ["REJECTED"], false],
  ] as const)("hồ sơ %s, giấy %j → %s", (status, documents, expected) => {
    expect(isWaitingForAdmin(profile(status, ...documents))).toBe(expected)
  })

  it("chưa có hồ sơ, chưa tải được: không", () => {
    expect(isWaitingForAdmin(null)).toBe(false)
    expect(isWaitingForAdmin(undefined)).toBe(false)
  })
})

describe("quản trị viên vừa trả lời", () => {
  it.each([
    ["hồ sơ được duyệt", profile("PENDING", "APPROVED"), profile("APPROVED", "APPROVED"), true],
    ["hồ sơ bị từ chối", profile("PENDING", "APPROVED"), profile("REJECTED", "APPROVED"), true],
    ["giấy được duyệt", profile("APPROVED", "PENDING"), profile("APPROVED", "APPROVED"), true],
    ["giấy bị từ chối", profile("APPROVED", "APPROVED", "PENDING"), profile("APPROVED", "APPROVED", "REJECTED"), true],
    ["hồ sơ vẫn chờ, một giấy được duyệt", profile("PENDING", "PENDING", "PENDING"), profile("PENDING", "PENDING", "APPROVED"), true],
    ["không có gì đổi", profile("PENDING", "PENDING"), profile("PENDING", "PENDING"), false],
    ["chủ quán gửi duyệt lại", profile("REJECTED", "PENDING"), profile("PENDING", "PENDING"), false],
    ["chủ quán nộp thêm giấy", profile("APPROVED", "APPROVED"), profile("APPROVED", "APPROVED", "PENDING"), false],
    ["giấy đang chờ thành đã bị thay", profile("APPROVED", "PENDING"), profile("APPROVED", "SUPERSEDED", "PENDING"), false],
  ])("%s", (_name, before, after, expected) => {
    expect(adminReplied(before, after)).toBe(expected)
  })

  it("giấy chờ cũ biến mất, giấy mới có id khác: không", () => {
    const before = restaurantView({ documents: [documentView(1), documentView(5, { status: "PENDING" })] })
    const after = restaurantView({ documents: [documentView(1), documentView(9, { status: "PENDING" })] })
    expect(adminReplied(before, after)).toBe(false)
  })

  it("lưu thông tin, đổi ảnh, gạt công tắc: không", () => {
    const before = profile("APPROVED", "PENDING")
    const after = { ...before, version: 4, name: "Tên mới", hasLogo: true, operatingStatus: "PAUSED" as const }
    expect(adminReplied(before, after)).toBe(false)
  })
})

describe("documentRows", () => {
  it("giấy đang có hiệu lực trước, rồi giấy mới nhất; bỏ giấy đã bị thay và giấy loại khác", () => {
    const documents = [
      documentView(1, { status: "SUPERSEDED" }),
      documentView(2, { status: "REJECTED", uploadedAt: "2026-12-20T02:00:00Z" }),
      documentView(3, { status: "PENDING", uploadedAt: "2026-12-21T02:00:00Z" }),
      documentView(4, { status: "APPROVED", uploadedAt: "2026-11-21T02:00:00Z" }),
      documentView(5, { docType: "FOOD_SAFETY_CERTIFICATE" }),
    ]
    expect(documentRows(documents, LICENSE).map((row) => row.id)).toEqual([4, 3, 2])
  })
})
