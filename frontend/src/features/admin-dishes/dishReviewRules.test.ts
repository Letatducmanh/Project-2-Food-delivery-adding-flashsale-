import { describe, expect, it } from "vitest"
import type { AdminRestaurantDishItem, PendingDishItem } from "@/features/admin-dishes/api/types"
import { canDecideDish, dishTaskState, withDecision, withoutPendingDish, type DishTask } from "@/features/admin-dishes/dishReviewRules"
import type { DishApprovalStatus } from "@/features/merchant-dishes/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { adminDish } from "@/test/adminData"

const ADMIN = 1
const OTHER = 9

describe("canDecideDish", () => {
  it.each([
    ["PENDING", [true, true, false]],
    ["APPROVED", [false, false, true]],
    ["REJECTED", [false, false, false]],
    ["REMOVED", [false, false, false]],
  ] as const)("%s: duyệt, từ chối, gỡ → %j", (status, expected) => {
    expect((["approve", "reject", "remove"] as const).map((kind) => canDecideDish(kind, status))).toEqual(expected)
  })
})

describe("dishTaskState", () => {
  const SENT = "2026-12-28T01:12:00Z"
  const task = (kind: DishTask["kind"], submittedAt: string | undefined = SENT): DishTask => ({ kind, id: 31, name: "Bún bò", submittedAt })
  const dish = (approvalStatus: DishApprovalStatus, reviewedBy: number | null, submittedAt = SENT) => adminDish(31, { approvalStatus, reviewedBy, submittedAt })

  it.each([
    ["còn chờ", task("approve"), dish("PENDING", null), "open"],
    ["mình đã duyệt", task("approve"), dish("APPROVED", ADMIN), "done"],
    ["người khác đã duyệt", task("approve"), dish("APPROVED", OTHER), "changed"],
    ["định duyệt mà mình đã từ chối ở nơi khác", task("approve"), dish("REJECTED", ADMIN), "changed"],
    ["mình đã từ chối", task("reject"), dish("REJECTED", ADMIN), "done"],
    ["định từ chối mà đã duyệt", task("reject"), dish("APPROVED", ADMIN), "changed"],
    ["chủ quán đã sửa và gửi lại: không phải nội dung vừa xem", task("reject"), dish("PENDING", OTHER, "2026-12-28T02:00:00Z"), "changed"],
    ["còn gỡ được", task("remove"), dish("APPROVED", OTHER), "open"],
    ["gỡ từ danh sách, không có lần gửi", { kind: "remove", id: 31, name: "Bún bò" } as DishTask, dish("APPROVED", OTHER), "open"],
    ["mình đã gỡ", task("remove"), dish("REMOVED", ADMIN), "done"],
    ["người khác đã gỡ", task("remove"), dish("REMOVED", OTHER), "changed"],
    ["định gỡ mà chủ quán vừa sửa", task("remove"), dish("PENDING", ADMIN, "2026-12-28T02:00:00Z"), "changed"],
  ] as const)("%s", (_name, current, latest, expected) => {
    expect(dishTaskState(current, latest, ADMIN)).toBe(expected)
  })
})

const page = <T,>(content: T[], totalElements: number, extra: Partial<Page<T>> = {}): Page<T> => ({
  content,
  page: 0,
  size: 20,
  totalElements,
  totalPages: Math.ceil(totalElements / 20),
  ...extra,
})

describe("withoutPendingDish", () => {
  const item = (id: number): PendingDishItem => ({
    id,
    name: `Món ${id}`,
    price: 1,
    restaurantId: 7,
    restaurantName: "Quán",
    submittedAt: "2026-12-28T01:12:00Z",
    requestType: "NEW",
  })

  it("bỏ dòng, giảm tổng và số trang", () => {
    expect(withoutPendingDish(page([item(21)], 21, { page: 1 }), 21)).toEqual(page([], 20, { page: 1 }))
  })

  it("món không nằm ở trang này thì giữ nguyên", () => {
    const before = page([item(1)], 21)
    expect(withoutPendingDish(before, 9)).toBe(before)
  })
})

describe("withDecision: danh sách món của quán sau khi gỡ", () => {
  const row = (id: number, approvalStatus: DishApprovalStatus = "APPROVED"): AdminRestaurantDishItem => ({
    id,
    name: `Món ${id}`,
    price: 1,
    approvalStatus,
    available: true,
    updatedAt: "2026-12-01T00:00:00Z",
  })
  const removed = adminDish(2, { approvalStatus: "REMOVED", updatedAt: "2026-12-28T04:05:00Z" })

  it("không lọc: dòng đổi trạng thái và thời điểm, tổng không đổi", () => {
    const next = withDecision(page([row(1), row(2)], 2), null, removed)
    expect(next.content).toEqual([row(1), { ...row(2, "REMOVED"), updatedAt: "2026-12-28T04:05:00Z" }])
    expect(next.totalElements).toBe(2)
  })

  it("đang lọc 'Đã duyệt': dòng rời danh sách, tổng giảm", () => {
    expect(withDecision(page([row(2)], 21, { page: 1 }), "APPROVED", removed)).toEqual(page([], 20, { page: 1 }))
  })

  it("món không nằm ở trang này thì giữ nguyên", () => {
    const before = page([row(1)], 1)
    expect(withDecision(before, "APPROVED", removed)).toBe(before)
  })
})
