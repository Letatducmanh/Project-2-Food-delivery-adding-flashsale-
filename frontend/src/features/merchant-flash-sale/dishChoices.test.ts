import { describe, expect, it } from "vitest"
import { dishChoices } from "@/features/merchant-flash-sale/dishChoices"
import { dish, registration } from "@/features/merchant-flash-sale/testData"

const view = (choices: ReturnType<typeof dishChoices>) => choices.map((choice) => [choice.dish.id, choice.lock])

describe("dishChoices", () => {
  it("chỉ món đã duyệt; món hết vẫn chọn được", () => {
    const dishes = [
      dish(1, { approvalStatus: "PENDING" }),
      dish(2),
      dish(3, { approvalStatus: "REJECTED" }),
      dish(4, { available: false }),
      dish(5, { approvalStatus: "REMOVED" }),
    ]
    expect(view(dishChoices(dishes, []))).toEqual([[2, null], [4, null]])
  })

  it("món chọn được đứng trước, trong mỗi nhóm giữ thứ tự máy chủ", () => {
    const registrations = [
      registration(1, { dishId: 3, status: "APPROVED" }),
      registration(2, { dishId: 1, status: "REJECTED" }),
      registration(3, { dishId: 5, status: "PENDING" }),
      registration(4, { dishId: 6, status: "REMOVED" }),
    ]
    expect(view(dishChoices([1, 2, 3, 4, 5, 6].map((id) => dish(id)), registrations))).toEqual([
      [2, null],
      [4, null],
      [1, "Đã bị từ chối"],
      [3, "Đã đăng ký"],
      [5, "Đã đăng ký"],
      [6, "Đã đăng ký"],
    ])
  })
})
