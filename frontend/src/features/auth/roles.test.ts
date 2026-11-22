import { describe, expect, it } from "vitest"
import { canAccess, homeFor, isGuardedPath } from "@/features/auth/roles"

describe("homeFor: khu mặc định, ưu tiên ADMIN → MERCHANT → CUSTOMER", () => {
  it("từng vai trò", () => {
    expect(homeFor(["ADMIN"])).toBe("/quan-tri/tong-quan")
    expect(homeFor(["MERCHANT"])).toBe("/nha-hang/ho-so")
    expect(homeFor(["CUSTOMER"])).toBe("/")
  })

  it("nhiều vai trò: theo thứ tự ưu tiên, không phụ thuộc thứ tự trong mảng", () => {
    expect(homeFor(["CUSTOMER", "MERCHANT"])).toBe("/nha-hang/ho-so")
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
})
