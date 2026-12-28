import { describe, expect, it } from "vitest"
import {
  merchantOrdersPath,
  parseMerchantOrderId,
  parseMerchantOrdersParams,
  tabOfStatus,
} from "@/features/merchant-orders/merchantOrdersParams"

const parse = (query: string) => parseMerchantOrdersParams(new URLSearchParams(query))

describe("parseMerchantOrdersParams", () => {
  it.each([
    ["", { tab: "pending", page: 1 }],
    ["the=dang-xu-ly", { tab: "in-progress", page: 1 }],
    ["the=dang-xu-ly&trang=2", { tab: "in-progress", page: 2 }],
    ["trang=3", { tab: "pending", page: 3 }],
    ["the=la-gi&trang=0", { tab: "pending", page: 1 }],
    ["trang=-1", { tab: "pending", page: 1 }],
    ["trang=1.5", { tab: "pending", page: 1 }],
    ["trang=abc", { tab: "pending", page: 1 }],
    ["trang=99999999999999", { tab: "pending", page: 1 }],
  ])("?%s", (query, expected) => {
    expect(parse(query)).toEqual(expected)
  })
})

describe("merchantOrdersPath: bỏ giá trị mặc định", () => {
  it.each([
    ["pending", 1, "/nha-hang/don-hang"],
    ["pending", 2, "/nha-hang/don-hang?trang=2"],
    ["in-progress", 1, "/nha-hang/don-hang?the=dang-xu-ly"],
    ["in-progress", 2, "/nha-hang/don-hang?the=dang-xu-ly&trang=2"],
  ] as const)("%s trang %i", (tab, page, expected) => {
    expect(merchantOrdersPath(tab, page)).toBe(expected)
  })
})

describe("tabOfStatus: thẻ để quay về từ chi tiết", () => {
  it.each([
    ["PENDING_PAYMENT", "pending"],
    ["PENDING_CONFIRMATION", "pending"],
    ["CONFIRMED", "in-progress"],
    ["PREPARING", "in-progress"],
    ["DELIVERING", "in-progress"],
    ["COMPLETED", "in-progress"],
    ["CANCELLED", "pending"],
  ] as const)("%s → %s", (status, expected) => {
    expect(tabOfStatus(status)).toBe(expected)
  })
})

describe("parseMerchantOrderId", () => {
  it.each([
    ["41", 41],
    ["9007199254740991", 9007199254740991],
    ["9007199254740992", null],
    ["0", null],
    ["-1", null],
    ["041", null],
    ["1.5", null],
    ["abc", null],
    ["", null],
    [undefined, null],
  ])("%s → %s", (raw, expected) => {
    expect(parseMerchantOrderId(raw)).toBe(expected)
  })
})
