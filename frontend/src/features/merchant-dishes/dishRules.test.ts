import { describe, expect, it } from "vitest"
import { dishEffect } from "@/features/merchant-dishes/dishRules"

// Ma trận của DishRules.java (specs/005-thuc-don/contracts/menu-api.md mục 10).
describe("dishEffect", () => {
  it.each([
    ["edit", "PENDING", "locked"],
    ["edit", "APPROVED", "review"],
    ["edit", "REJECTED", "review"],
    ["edit", "REMOVED", "locked"],
    ["price", "PENDING", "locked"],
    ["price", "APPROVED", "now"],
    ["price", "REJECTED", "review"],
    ["price", "REMOVED", "locked"],
    ["category", "PENDING", "locked"],
    ["category", "APPROVED", "now"],
    ["category", "REJECTED", "now"],
    ["category", "REMOVED", "locked"],
    ["availability", "PENDING", "locked"],
    ["availability", "APPROVED", "now"],
    ["availability", "REJECTED", "now"],
    ["availability", "REMOVED", "locked"],
  ] as const)("%s món %s → %s", (action, status, effect) => {
    expect(dishEffect(action, status)).toBe(effect)
  })
})
