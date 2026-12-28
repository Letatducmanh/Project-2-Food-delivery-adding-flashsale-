import { describe, expect, it } from "vitest"
import {
  adminSessionPath,
  adminSessionsPath,
  parseRegistrationsPlace,
  parseSessionsOrigin,
  parseSessionsPlace,
} from "@/features/admin-flash-sale/adminFlashSaleParams"

const LIST = "/quan-tri/flash-sale"
const query = (text: string) => new URLSearchParams(text)

describe("danh sách phiên", () => {
  it.each([
    ["", { status: null, page: 1 }],
    ["trang-thai=sap-dien-ra", { status: "SCHEDULED", page: 1 }],
    ["trang-thai=dang-dien-ra&trang=2", { status: "ACTIVE", page: 2 }],
    ["trang-thai=da-ket-thuc", { status: "ENDED", page: 1 }],
    ["trang-thai=da-huy", { status: "CANCELLED", page: 1 }],
    ["trang-thai=SCHEDULED&trang=0", { status: null, page: 1 }],
    ["trang=abc", { status: null, page: 1 }],
  ])("đọc %j", (text, expected) => {
    expect(parseSessionsPlace(query(text))).toEqual(expected)
  })

  it.each([
    [{}, LIST],
    [{ status: null, page: 1 }, LIST],
    [{ page: 3 }, `${LIST}?trang=3`],
    [{ status: "CANCELLED", page: 2 }, `${LIST}?trang-thai=da-huy&trang=2`],
  ] as const)("ghi %j", (place, expected) => {
    expect(adminSessionsPath(place)).toBe(expected)
  })
})

describe("đăng ký của một phiên", () => {
  it.each([
    ["", { status: null, page: 1 }],
    ["trang-thai=cho-duyet&trang=2", { status: "PENDING", page: 2 }],
    ["trang-thai=duoc-ban", { status: "APPROVED", page: 1 }],
    ["trang-thai=bi-tu-choi", { status: "REJECTED", page: 1 }],
    ["trang-thai=da-go&trang=-1", { status: null, page: 1 }],
  ])("đọc %j", (text, expected) => {
    expect(parseRegistrationsPlace(query(text))).toEqual(expected)
  })

  it("không mang gì thì địa chỉ gọn", () => {
    expect(adminSessionPath(7)).toBe(`${LIST}/7`)
  })

  it("mang theo cả chỗ đang đứng ở danh sách phiên lẫn bộ lọc của mình, không lẫn nhau", () => {
    const url = new URL(adminSessionPath(7, { status: "ENDED", page: 3 }, { status: "PENDING", page: 2 }), "http://x")
    expect(url.pathname).toBe(`${LIST}/7`)
    expect(parseSessionsOrigin(url.searchParams)).toEqual({ status: "ENDED", page: 3 })
    expect(parseRegistrationsPlace(url.searchParams)).toEqual({ status: "PENDING", page: 2 })
  })

  it("chỗ xuất phát sai thì về đầu danh sách", () => {
    expect(parseSessionsOrigin(query("ds-trang-thai=x&ds-trang=0"))).toEqual({ status: null, page: 1 })
  })
})
