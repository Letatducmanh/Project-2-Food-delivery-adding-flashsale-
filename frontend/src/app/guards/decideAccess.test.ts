import { describe, expect, it } from "vitest"
import { decideAccess } from "@/app/guards/decideAccess"

describe("decideAccess (hàm thuần của RequireAuth + RequireRole)", () => {
  it("restoring → wait (không nháy form, không chuyển trang)", () => {
    expect(decideAccess({ status: "restoring", roles: [], requiredRole: "MERCHANT", loggingOut: false })).toEqual({
      action: "wait",
    })
  })

  it("restore-failed → error (giữ bản ghi, hiện Thử lại)", () => {
    expect(decideAccess({ status: "restore-failed", roles: [], requiredRole: "ADMIN", loggingOut: false })).toEqual({
      action: "error",
    })
  })

  it("anonymous, không đăng xuất → login kèm from", () => {
    expect(decideAccess({ status: "anonymous", roles: [], requiredRole: "MERCHANT", loggingOut: false })).toEqual({
      action: "login",
      keepFrom: true,
    })
  })

  it("anonymous nhưng vừa bấm Đăng xuất → login KHÔNG kèm from", () => {
    expect(decideAccess({ status: "anonymous", roles: [], requiredRole: "MERCHANT", loggingOut: true })).toEqual({
      action: "login",
      keepFrom: false,
    })
  })

  it("authenticated thiếu vai trò → forbidden (hiển thị tại chỗ, không chuyển hướng)", () => {
    expect(decideAccess({ status: "authenticated", roles: ["CUSTOMER"], requiredRole: "MERCHANT", loggingOut: false })).toEqual({
      action: "forbidden",
    })
    expect(decideAccess({ status: "authenticated", roles: ["MERCHANT"], requiredRole: "ADMIN", loggingOut: false })).toEqual({
      action: "forbidden",
    })
  })

  it("authenticated đủ vai trò → allow", () => {
    expect(decideAccess({ status: "authenticated", roles: ["MERCHANT", "CUSTOMER"], requiredRole: "MERCHANT", loggingOut: false })).toEqual({
      action: "allow",
    })
  })

  it("tài khoản không có vai trò nào biết → forbidden ở /nha-hang và /quan-tri", () => {
    expect(decideAccess({ status: "authenticated", roles: [], requiredRole: "MERCHANT", loggingOut: false })).toEqual({
      action: "forbidden",
    })
    expect(decideAccess({ status: "authenticated", roles: ["SUPPORT"], requiredRole: "ADMIN", loggingOut: false })).toEqual({
      action: "forbidden",
    })
  })

  it("an toàn khi roles thiếu (user == null)", () => {
    expect(decideAccess({ status: "authenticated", roles: undefined, requiredRole: "ADMIN", loggingOut: false })).toEqual({
      action: "forbidden",
    })
  })

  it("không yêu cầu vai trò cụ thể: chỉ cần đã đăng nhập", () => {
    expect(decideAccess({ status: "authenticated", roles: [], loggingOut: false })).toEqual({ action: "allow" })
  })
})
