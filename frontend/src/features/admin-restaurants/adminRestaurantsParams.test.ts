import { describe, expect, it } from "vitest"
import {
  adminRestaurantPath,
  adminRestaurantsPath,
  isAdminRestaurantsList,
  parseAdminRestaurantId,
  parseAdminRestaurantsParams,
} from "@/features/admin-restaurants/adminRestaurantsParams"

const parse = (query: string) => parseAdminRestaurantsParams(new URLSearchParams(query))

describe("thẻ và trang trên địa chỉ", () => {
  it.each([
    ["", "profiles", 1],
    ["the=giay-moi", "documents", 1],
    ["the=giay-moi&trang=2", "documents", 2],
    ["trang=3", "profiles", 3],
    ["the=la&trang=0", "profiles", 1],
    ["trang=-1", "profiles", 1],
    ["trang=1.5", "profiles", 1],
    ["trang=abc", "profiles", 1],
    ["trang=9999999999", "profiles", 1],
  ] as const)("'%s' → %s, trang %i", (query, tab, page) => {
    expect(parse(query)).toEqual({ tab, page })
  })

  it("dựng địa chỉ, bỏ giá trị mặc định", () => {
    expect(adminRestaurantsPath("profiles")).toBe("/quan-tri/nha-hang")
    expect(adminRestaurantsPath("profiles", 2)).toBe("/quan-tri/nha-hang?trang=2")
    expect(adminRestaurantsPath("documents", 2)).toBe("/quan-tri/nha-hang?the=giay-moi&trang=2")
  })

  it("trang chi tiết mang theo thẻ và trang đã rời", () => {
    expect(adminRestaurantPath(7)).toBe("/quan-tri/nha-hang/7")
    expect(adminRestaurantPath(7, "documents", 2)).toBe("/quan-tri/nha-hang/7?the=giay-moi&trang=2")
  })
})

describe("mã quán trên địa chỉ", () => {
  it.each([
    ["7", 7],
    [undefined, null],
    ["0", null],
    ["07", null],
    ["-1", null],
    ["1.5", null],
    ["abc", null],
    ["9999999999999999", null],
  ])("%s → %s", (raw, id) => {
    expect(parseAdminRestaurantId(raw)).toBe(id)
  })
})

it.each([
  ["/quan-tri/nha-hang", true],
  ["/quan-tri/nha-hang/", true],
  ["/Quan-Tri/Nha-Hang", true],
  ["/quan-tri/nha-hang/7", false],
  ["/quan-tri/khac", false],
])("%s là trang danh sách: %s", (path, expected) => {
  expect(isAdminRestaurantsList(path)).toBe(expected)
})
