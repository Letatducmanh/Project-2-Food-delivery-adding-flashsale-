import { describe, expect, it } from "vitest"
import { canAccess, homeFor, isCustomer, isGuardedPath } from "@/features/auth/roles"

describe("homeFor: khu mặc định, ưu tiên ADMIN → MERCHANT → CUSTOMER", () => {
  it("từng vai trò", () => {
    expect(homeFor(["ADMIN"])).toBe("/quan-tri/tong-quan")
    expect(homeFor(["MERCHANT"])).toBe("/nha-hang/don-hang")
    expect(homeFor(["CUSTOMER"])).toBe("/")
  })

  it("nhiều vai trò: theo thứ tự ưu tiên, không phụ thuộc thứ tự trong mảng", () => {
    expect(homeFor(["CUSTOMER", "MERCHANT"])).toBe("/nha-hang/don-hang")
    expect(homeFor(["MERCHANT", "CUSTOMER", "ADMIN"])).toBe("/quan-tri/tong-quan")
  })

  it("không vai trò nào biết → /", () => {
    expect(homeFor([])).toBe("/")
    expect(homeFor(["SUPPORT"])).toBe("/")
    expect(homeFor(undefined)).toBe("/")
  })
})

describe("canAccess", () => {
  it("dưới /nha-hang cần MERCHANT", () => {
    expect(canAccess("/nha-hang/ho-so", ["MERCHANT"])).toBe(true)
    expect(canAccess("/nha-hang/ho-so", ["CUSTOMER"])).toBe(false)
    expect(canAccess("/nha-hang/ho-so", ["ADMIN"])).toBe(false)
    expect(canAccess("/nha-hang", ["CUSTOMER"])).toBe(false)
  })

  it("dưới /quan-tri cần ADMIN", () => {
    expect(canAccess("/quan-tri/tong-quan", ["ADMIN"])).toBe(true)
    expect(canAccess("/quan-tri/tong-quan", ["MERCHANT"])).toBe(false)
  })

  it("trang còn lại ai cũng vào", () => {
    expect(canAccess("/", [])).toBe(true)
    expect(canAccess("/bat-ky", ["CUSTOMER"])).toBe(true)
  })

  it("không vai trò nào biết thì bị chặn ở hai khu, không vỡ khi roles rỗng hoặc thiếu", () => {
    expect(canAccess("/nha-hang/ho-so", [])).toBe(false)
    expect(canAccess("/quan-tri/tong-quan", undefined)).toBe(false)
    expect(canAccess("/", undefined)).toBe(true)
  })

  it("không bị đánh lừa bởi chữ hoa, query, hash hay tiền tố gần giống", () => {
    expect(canAccess("/NHA-HANG/ho-so", ["CUSTOMER"])).toBe(false)
    expect(canAccess("/nha-hang/ho-so?x=1#a", ["CUSTOMER"])).toBe(false)
    expect(canAccess("/nha-hang-khac", ["CUSTOMER"])).toBe(true)
  })
})

describe("isGuardedPath", () => {
  it("đường dưới /nha-hang hoặc /quan-tri", () => {
    expect(isGuardedPath("/nha-hang")).toBe(true)
    expect(isGuardedPath("/nha-hang/ho-so")).toBe(true)
    expect(isGuardedPath("/quan-tri/tong-quan")).toBe(true)
    expect(isGuardedPath("/")).toBe(false)
    expect(isGuardedPath("/dang-nhap")).toBe(false)
    expect(isGuardedPath("/nha-hang-khac")).toBe(false)
  })

  it("009: thêm ba khu của khách hàng /gio-hang, /thanh-toan, /don-hang (kể cả /don-hang/...)", () => {
    expect(isGuardedPath("/gio-hang")).toBe(true)
    expect(isGuardedPath("/thanh-toan")).toBe(true)
    expect(isGuardedPath("/don-hang")).toBe(true)
    expect(isGuardedPath("/don-hang/41")).toBe(true)
    expect(isGuardedPath("/Don-Hang/41?x=1")).toBe(true)
    expect(isGuardedPath("/don-hang-cu")).toBe(false)
    expect(isGuardedPath("/quan/5")).toBe(false)
    expect(isGuardedPath("/tim-kiem")).toBe(false)
  })
})

describe("canAccess – ba khu của khách hàng (009)", () => {
  it("cần CUSTOMER", () => {
    for (const path of ["/gio-hang", "/thanh-toan", "/don-hang", "/don-hang/41"]) {
      expect(canAccess(path, ["CUSTOMER"])).toBe(true)
      expect(canAccess(path, ["MERCHANT"])).toBe(false)
      expect(canAccess(path, ["ADMIN"])).toBe(false)
      expect(canAccess(path, [])).toBe(false)
      expect(canAccess(path, undefined)).toBe(false)
    }
  })

  it("trang khách công khai vẫn mở cho mọi vai trò", () => {
    for (const path of ["/", "/tim-kiem?q=pho", "/quan/5"]) {
      expect(canAccess(path, ["MERCHANT"])).toBe(true)
      expect(canAccess(path, [])).toBe(true)
    }
  })
})

describe("isCustomer (009)", () => {
  it("có CUSTOMER", () => {
    expect(isCustomer(["CUSTOMER"])).toBe(true)
    expect(isCustomer(["MERCHANT", "CUSTOMER"])).toBe(true)
  })

  it("không có CUSTOMER hoặc roles thiếu", () => {
    expect(isCustomer(["MERCHANT"])).toBe(false)
    expect(isCustomer([])).toBe(false)
    expect(isCustomer(undefined)).toBe(false)
    expect(isCustomer(null)).toBe(false)
  })
})
