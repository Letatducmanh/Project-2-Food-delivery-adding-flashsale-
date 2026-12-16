import { describe, expect, it } from "vitest"
import { parseOrdersParams, toOrdersSearch, withStatus, ORDER_FILTER_STATUSES, ORDER_STATUS_SLUGS } from "@/features/orders/ordersParams"

const parse = (query: string) => parseOrdersParams(new URLSearchParams(query))

describe("parseOrdersParams (D107, FR-008, FR-030)", () => {
  it("vắng tham số → tất cả, trang 1", () => {
    expect(parse("")).toEqual({ status: null, page: 1 })
  })

  it("bảy slug ánh xạ đúng bảy trạng thái, gồm cho-thanh-toan → PENDING_PAYMENT (012)", () => {
    expect(parse("trang-thai=cho-thanh-toan").status).toBe("PENDING_PAYMENT")
    expect(parse("trang-thai=cho-xac-nhan").status).toBe("PENDING_CONFIRMATION")
    expect(parse("trang-thai=da-xac-nhan").status).toBe("CONFIRMED")
    expect(parse("trang-thai=dang-chuan-bi").status).toBe("PREPARING")
    expect(parse("trang-thai=dang-giao").status).toBe("DELIVERING")
    expect(parse("trang-thai=hoan-tat").status).toBe("COMPLETED")
    expect(parse("trang-thai=da-huy").status).toBe("CANCELLED")
    expect(Object.values(ORDER_STATUS_SLUGS)).toContain("PENDING_PAYMENT")
    expect(Object.keys(ORDER_STATUS_SLUGS)).toHaveLength(7)
    // Chip "Chờ thanh toán" đứng đầu, ngay sau "Tất cả" (quyết định 5)
    expect(ORDER_FILTER_STATUSES[0]).toBe("PENDING_PAYMENT")
  })

  it("giá trị sai → mặc định", () => {
    expect(parse("trang-thai=PENDING_PAYMENT").status).toBeNull()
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

  it("khứ hồi slug mới cho-thanh-toan (012)", () => {
    const params = { status: "PENDING_PAYMENT" as const, page: 2 }
    const search = toOrdersSearch(params)
    expect(search.toString()).toBe("trang-thai=cho-thanh-toan&trang=2")
    expect(parseOrdersParams(search)).toEqual(params)
  })

  it("đổi trạng thái thì bỏ trang (về trang 1)", () => {
    expect(withStatus({ status: "COMPLETED", page: 3 }, "CANCELLED")).toEqual({ status: "CANCELLED", page: 1 })
    expect(withStatus({ status: "COMPLETED", page: 3 }, "PENDING_PAYMENT")).toEqual({ status: "PENDING_PAYMENT", page: 1 })
    expect(toOrdersSearch(withStatus({ status: "COMPLETED", page: 3 }, null)).toString()).toBe("")
  })
})
