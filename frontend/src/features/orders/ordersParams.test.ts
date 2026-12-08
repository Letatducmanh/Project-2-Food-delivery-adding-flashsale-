import { describe, expect, it } from "vitest"
import { parseOrdersParams, toOrdersSearch, withStatus, ORDER_STATUS_SLUGS } from "@/features/orders/ordersParams"

const parse = (query: string) => parseOrdersParams(new URLSearchParams(query))

describe("parseOrdersParams (D107, FR-008, FR-030)", () => {
  it("vắng tham số → tất cả, trang 1", () => {
    expect(parse("")).toEqual({ status: null, page: 1 })
  })

  it("sáu slug ánh xạ đúng sáu trạng thái, không có PENDING_PAYMENT", () => {
    expect(parse("trang-thai=cho-xac-nhan").status).toBe("PENDING_CONFIRMATION")
    expect(parse("trang-thai=da-xac-nhan").status).toBe("CONFIRMED")
    expect(parse("trang-thai=dang-chuan-bi").status).toBe("PREPARING")
    expect(parse("trang-thai=dang-giao").status).toBe("DELIVERING")
    expect(parse("trang-thai=hoan-tat").status).toBe("COMPLETED")
    expect(parse("trang-thai=da-huy").status).toBe("CANCELLED")
    expect(Object.values(ORDER_STATUS_SLUGS)).not.toContain("PENDING_PAYMENT")
    expect(Object.keys(ORDER_STATUS_SLUGS)).toHaveLength(6)
  })

  it("giá trị sai → mặc định", () => {
    expect(parse("trang-thai=cho-thanh-toan").status).toBeNull()
    expect(parse("trang-thai=PENDING_CONFIRMATION").status).toBeNull()
    expect(parse("trang=0").page).toBe(1)
    expect(parse("trang=-2").page).toBe(1)
    expect(parse("trang=abc").page).toBe(1)
    expect(parse("trang=1.5").page).toBe(1)
    expect(parse("trang=3").page).toBe(3)
  })

  it("khứ hồi: ghi rồi đọc lại ra đúng tham số; bỏ giá trị mặc định", () => {
    const params = { status: "DELIVERING" as const, page: 2 }
    const search = toOrdersSearch(params)
    expect(search.toString()).toBe("trang-thai=dang-giao&trang=2")
    expect(parseOrdersParams(search)).toEqual(params)
    expect(toOrdersSearch({ status: null, page: 1 }).toString()).toBe("")
  })

  it("đổi trạng thái thì bỏ trang (về trang 1)", () => {
    expect(withStatus({ status: "COMPLETED", page: 3 }, "CANCELLED")).toEqual({ status: "CANCELLED", page: 1 })
    expect(toOrdersSearch(withStatus({ status: "COMPLETED", page: 3 }, null)).toString()).toBe("")
  })
})
