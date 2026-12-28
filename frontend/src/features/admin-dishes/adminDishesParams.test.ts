import { describe, expect, it } from "vitest"
import {
  adminDishesPath,
  adminDishPath,
  isAdminDishesList,
  parseAdminDishesParams,
  type AdminDishesParams,
} from "@/features/admin-dishes/adminDishesParams"

const LIST = "/quan-tri/mon-an"
const parse = (query: string) => parseAdminDishesParams(new URLSearchParams(query))
const PENDING: AdminDishesParams = { tab: "pending", restaurant: null, status: null, q: null, page: 1 }
const BY_RESTAURANT: AdminDishesParams = { ...PENDING, tab: "by-restaurant" }

describe("đọc địa chỉ", () => {
  it.each<[string, AdminDishesParams]>([
    ["", PENDING],
    ["the=la&trang=0", PENDING],
    ["trang=3", { ...PENDING, page: 3 }],
    // Thẻ "Chờ duyệt" không có quán, bộ lọc hay từ khóa.
    ["quan=7&trang-thai=da-go&q=bún", PENDING],
    ["the=theo-quan", BY_RESTAURANT],
    ["the=theo-quan&q=%20bún%20%20bò%20&trang=2", { ...BY_RESTAURANT, q: "bún bò", page: 2 }],
    ["the=theo-quan&q=b", BY_RESTAURANT],
    ["the=theo-quan&quan=7", { ...BY_RESTAURANT, restaurant: 7 }],
    ["the=theo-quan&quan=7&trang-thai=cho-duyet", { ...BY_RESTAURANT, restaurant: 7, status: "PENDING" }],
    ["the=theo-quan&quan=7&trang-thai=da-duyet&trang=2&q=bún", { ...BY_RESTAURANT, restaurant: 7, status: "APPROVED", q: "bún", page: 2 }],
    ["the=theo-quan&quan=7&trang-thai=bi-tu-choi", { ...BY_RESTAURANT, restaurant: 7, status: "REJECTED" }],
    ["the=theo-quan&quan=7&trang-thai=da-go", { ...BY_RESTAURANT, restaurant: 7, status: "REMOVED" }],
    ["the=theo-quan&quan=7&trang-thai=APPROVED", { ...BY_RESTAURANT, restaurant: 7 }],
    // Chưa chọn quán thì chưa có gì để lọc.
    ["the=theo-quan&trang-thai=da-go", BY_RESTAURANT],
    ["the=theo-quan&quan=abc", { ...BY_RESTAURANT, restaurant: "invalid" }],
    ["the=theo-quan&quan=0", { ...BY_RESTAURANT, restaurant: "invalid" }],
    ["the=theo-quan&quan=99999999999999999", { ...BY_RESTAURANT, restaurant: "invalid" }],
  ])("%s", (query, expected) => {
    expect(parse(query)).toEqual(expected)
  })
})

describe("ghi địa chỉ", () => {
  it.each<[Partial<AdminDishesParams>, string]>([
    [{}, LIST],
    [{ page: 2 }, `${LIST}?trang=2`],
    [{ tab: "by-restaurant" }, `${LIST}?the=theo-quan`],
    [{ tab: "by-restaurant", q: "bún bò", page: 2 }, `${LIST}?the=theo-quan&q=b%C3%BAn+b%C3%B2&trang=2`],
    [{ tab: "by-restaurant", restaurant: 7, status: "REMOVED", page: 3 }, `${LIST}?the=theo-quan&quan=7&trang-thai=da-go&trang=3`],
  ])("%j → %s", (place, expected) => {
    expect(adminDishesPath(place)).toBe(expected)
  })

  it("trang chi tiết mang theo đủ chỗ đang đứng và đọc lại đúng", () => {
    const place: AdminDishesParams = { tab: "by-restaurant", restaurant: 7, status: "APPROVED", q: "phở", page: 2 }
    const url = new URL(adminDishPath(31, place), "http://x")
    expect(url.pathname).toBe(`${LIST}/31`)
    expect(parseAdminDishesParams(url.searchParams)).toEqual(place)
    expect(adminDishPath(31)).toBe(`${LIST}/31`)
  })
})

it("isAdminDishesList chỉ đúng ở trang danh sách", () => {
  expect([LIST, `${LIST}/`, `${LIST}/31`, "/quan-tri/nha-hang"].map(isAdminDishesList)).toEqual([true, true, false, false])
})
