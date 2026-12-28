import { expect, it } from "vitest"
import { adminRefundsPath, isAdminRefundsList, parseRefundsPlace } from "@/features/admin-refunds/adminRefundsParams"

const LIST = "/quan-tri/hoan-tien"

it.each([
  ["", { status: "FAILED", page: 1 }],
  ["trang=2", { status: "FAILED", page: 2 }],
  ["trang-thai=dang-hoan", { status: "PENDING", page: 1 }],
  ["trang-thai=da-hoan&trang=4", { status: "SUCCESS", page: 4 }],
  ["trang-thai=SUCCESS&trang=x", { status: "FAILED", page: 1 }],
])("đọc %j", (text, expected) => {
  expect(parseRefundsPlace(new URLSearchParams(text))).toEqual(expected)
})

it.each([
  [{}, LIST],
  [{ status: "FAILED", page: 2 }, `${LIST}?trang=2`],
  [{ status: "PENDING" }, `${LIST}?trang-thai=dang-hoan`],
  [{ status: "SUCCESS", page: 3 }, `${LIST}?trang-thai=da-hoan&trang=3`],
] as const)("ghi %j", (place, expected) => {
  expect(adminRefundsPath(place)).toBe(expected)
})

it.each([
  [LIST, true],
  [`${LIST}/`, true],
  ["/quan-tri/flash-sale", false],
])("%s là danh sách hoàn tiền: %s", (path, expected) => {
  expect(isAdminRefundsList(path)).toBe(expected)
})
