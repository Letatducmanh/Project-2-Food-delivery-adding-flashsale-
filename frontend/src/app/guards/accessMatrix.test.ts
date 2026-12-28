import { describe, expect, it } from "vitest"
import { decideAccess, type AccessDecision } from "@/app/guards/decideAccess"
import { resolveAfterLogin } from "@/features/auth/redirect"
import { canAccess, homeFor, isGuardedPath, pathOnly } from "@/features/auth/roles"

// Test hồi quy: ma trận truy cập 4 loại người xem × 3 khu (contracts/ui-routes.md mục 1–3), dùng đúng các hàm thật
// của bộ chặn (`decideAccess`, `canAccess`, `homeFor`, `resolveAfterLogin`). Xanh ngay vì logic đã có ở Phase 3.

type Viewer = "anonymous" | "CUSTOMER" | "MERCHANT" | "ADMIN" | "no-known-role"

const VIEWERS: Record<Viewer, { status: "anonymous" | "authenticated"; roles: string[] }> = {
  anonymous: { status: "anonymous", roles: [] },
  CUSTOMER: { status: "authenticated", roles: ["CUSTOMER"] },
  MERCHANT: { status: "authenticated", roles: ["MERCHANT"] },
  ADMIN: { status: "authenticated", roles: ["ADMIN"] },
  "no-known-role": { status: "authenticated", roles: [] },
}

/** Vai trò mà khu bắt buộc (cùng quy tắc với `RequireRole` ở router). */
function requiredRoleFor(path: string): string | undefined {
  const bare = pathOnly(path)
  if (bare === "/nha-hang" || bare.startsWith("/nha-hang/")) return "MERCHANT"
  if (bare === "/quan-tri" || bare.startsWith("/quan-tri/")) return "ADMIN"
  for (const section of ["/gio-hang", "/thanh-toan", "/don-hang", "/flash-sale/mua", "/flash-sale/giu-suat"]) {
    if (bare === section || bare.startsWith(`${section}/`)) return "CUSTOMER"
  }
  return undefined
}

/** Kết quả hiển thị cho (người xem, đường dẫn): ghép `RequireAuth` + `RequireRole`; đường công khai không bị chặn. */
function outcome(viewer: Viewer, path: string): AccessDecision {
  if (!isGuardedPath(path)) return { action: "allow" }
  const { status, roles } = VIEWERS[viewer]
  return decideAccess({ status, roles, requiredRole: requiredRoleFor(path), loggingOut: false })
}

describe("ma trận truy cập 4×3 (chưa đăng nhập, CUSTOMER, MERCHANT, ADMIN)", () => {
  const MATRIX: Array<[Viewer, string, AccessDecision["action"]]> = [
    // "/" công khai: ai cũng xem được
    ["anonymous", "/", "allow"],
    ["CUSTOMER", "/", "allow"],
    ["MERCHANT", "/", "allow"],
    ["ADMIN", "/", "allow"],
    // "/nha-hang/ho-so": chỉ MERCHANT
    ["anonymous", "/nha-hang/ho-so", "login"],
    ["CUSTOMER", "/nha-hang/ho-so", "forbidden"],
    ["MERCHANT", "/nha-hang/ho-so", "allow"],
    ["ADMIN", "/nha-hang/ho-so", "forbidden"],
    // "/quan-tri/tong-quan": chỉ ADMIN
    ["anonymous", "/quan-tri/tong-quan", "login"],
    ["CUSTOMER", "/quan-tri/tong-quan", "forbidden"],
    ["MERCHANT", "/quan-tri/tong-quan", "forbidden"],
    ["ADMIN", "/quan-tri/tong-quan", "allow"],
  ]
  for (const [viewer, path, expected] of MATRIX) {
    it(`${viewer} mở ${path} → ${expected}`, () => {
      expect(outcome(viewer, path).action).toBe(expected)
    })
  }

  // 009: ba khu của khách hàng
  const CUSTOMER_MATRIX: Array<[Viewer, string, AccessDecision["action"]]> = []
  // 012: hai đường mới của giao diện thanh toán (kết quả và cổng giả lập) nằm trong khu `/thanh-toan`
  for (const path of ["/gio-hang", "/thanh-toan", "/don-hang", "/don-hang/41", "/thanh-toan/ket-qua", "/thanh-toan/cong-gia-lap"]) {
    CUSTOMER_MATRIX.push(
      ["anonymous", path, "login"],
      ["CUSTOMER", path, "allow"],
      ["MERCHANT", path, "forbidden"],
      ["ADMIN", path, "forbidden"],
      ["no-known-role", path, "forbidden"]
    )
  }
  for (const [viewer, path, expected] of CUSTOMER_MATRIX) {
    it(`009: ${viewer} mở ${path} → ${expected}`, () => {
      expect(outcome(viewer, path).action).toBe(expected)
    })
  }

  // 016: xem danh sách phiên là công khai; mua và theo dõi lượt giữ là khu khách hàng
  for (const path of ["/flash-sale/mua/31", "/flash-sale/giu-suat/3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33"]) {
    const EXPECTED: Array<[Viewer, AccessDecision["action"]]> = [
      ["anonymous", "login"],
      ["CUSTOMER", "allow"],
      ["MERCHANT", "forbidden"],
      ["ADMIN", "forbidden"],
      ["no-known-role", "forbidden"],
    ]
    it.each(EXPECTED)(`016: %s mở ${path} → %s`, (viewer, expected) => {
      expect(outcome(viewer, path).action).toBe(expected)
    })
  }

  it("016: /flash-sale ai cũng xem", () => {
    for (const viewer of Object.keys(VIEWERS) as Viewer[]) expect(outcome(viewer, "/flash-sale").action).toBe("allow")
  })

  it("016: đăng nhập xong quay lại đúng món đang mua; vai trò khác về khu mặc định", () => {
    expect(resolveAfterLogin({ pathname: "/flash-sale/mua/31" }, ["CUSTOMER"])).toBe("/flash-sale/mua/31")
    expect(resolveAfterLogin({ pathname: "/flash-sale/mua/31" }, ["MERCHANT"])).toBe("/nha-hang/don-hang")
  })

  // 017: các đường của khu chủ quán
  for (const path of ["/nha-hang", "/nha-hang/don-hang", "/nha-hang/don-hang?the=dang-xu-ly", "/nha-hang/don-hang/41", "/nha-hang/flash-sale", "/nha-hang/flash-sale/dang-ky/7", "/nha-hang/mon-an?trang=2", "/nha-hang/mon-an/them", "/nha-hang/mon-an/31/sua"]) {
    const EXPECTED: Array<[Viewer, AccessDecision["action"]]> = [
      ["anonymous", "login"],
      ["CUSTOMER", "forbidden"],
      ["MERCHANT", "allow"],
      ["ADMIN", "forbidden"],
      ["no-known-role", "forbidden"],
    ]
    it.each(EXPECTED)(`017: %s mở ${path} → %s`, (viewer, expected) => {
      expect(outcome(viewer, path).action).toBe(expected)
    })
  }

  it("017: chủ quán đăng nhập xong quay lại đúng đơn đang xem", () => {
    expect(resolveAfterLogin({ pathname: "/nha-hang/don-hang/41" }, ["MERCHANT"])).toBe("/nha-hang/don-hang/41")
    expect(resolveAfterLogin({ pathname: "/nha-hang/don-hang/41" }, ["CUSTOMER"])).toBe("/")
  })

  it("009: trang khách công khai /tim-kiem, /quan/:id ai cũng xem", () => {
    for (const viewer of Object.keys(VIEWERS) as Viewer[]) {
      expect(outcome(viewer, "/tim-kiem?q=pho").action).toBe("allow")
      expect(outcome(viewer, "/quan/5").action).toBe("allow")
    }
  })

  it("chưa đăng nhập bị đưa về đăng nhập KÈM from (không đăng xuất)", () => {
    expect(outcome("anonymous", "/nha-hang/ho-so")).toEqual({ action: "login", keepFrom: true })
    expect(outcome("anonymous", "/quan-tri/tong-quan")).toEqual({ action: "login", keepFrom: true })
  })
})

describe("đường lạ", () => {
  it("dưới /nha-hang và /quan-tri vẫn bị chặn trước (sai vai trò → forbidden, chưa đăng nhập → login); đúng vai trò → allow rồi trang 'không tìm thấy' của khung", () => {
    expect(outcome("anonymous", "/nha-hang/khong-co").action).toBe("login")
    expect(outcome("CUSTOMER", "/nha-hang/khong-co").action).toBe("forbidden")
    expect(outcome("MERCHANT", "/nha-hang/khong-co").action).toBe("allow")
    expect(outcome("ADMIN", "/quan-tri/khong-co").action).toBe("allow")
    expect(outcome("MERCHANT", "/quan-tri/khong-co").action).toBe("forbidden")
  })

  it("đường lạ ngoài hai khu là công khai (trang 'không tìm thấy', ai cũng thấy)", () => {
    for (const viewer of Object.keys(VIEWERS) as Viewer[]) {
      expect(outcome(viewer, "/khong-co-trang-nay").action).toBe("allow")
    }
  })

  it("tiền tố gần giống không bị coi là khu cần đăng nhập", () => {
    expect(isGuardedPath("/nha-hang-moi")).toBe(false)
    expect(isGuardedPath("/quan-tri-vien")).toBe(false)
  })
})

describe("người dùng không có vai trò nào biết (roles rỗng)", () => {
  it("/ → allow; /nha-hang/* và /quan-tri/* → forbidden", () => {
    expect(outcome("no-known-role", "/").action).toBe("allow")
    expect(outcome("no-known-role", "/nha-hang/ho-so").action).toBe("forbidden")
    expect(outcome("no-known-role", "/quan-tri/tong-quan").action).toBe("forbidden")
  })

  it("vai trò lạ (SUPPORT) cũng không mở được hai khu; khu mặc định là /", () => {
    expect(canAccess("/nha-hang/ho-so", ["SUPPORT"])).toBe(false)
    expect(canAccess("/quan-tri/tong-quan", ["SUPPORT"])).toBe(false)
    expect(homeFor(["SUPPORT"])).toBe("/")
  })
})

describe("quay lại sau đăng nhập: chỉ khi canAccess, ngược lại vào khu mặc định", () => {
  const FROMS = ["/nha-hang/ho-so", "/quan-tri/tong-quan", "/", "/gio-hang", "/don-hang/41"] as const
  const ROLES: Array<[string, string[]]> = [
    ["CUSTOMER", ["CUSTOMER"]],
    ["MERCHANT", ["MERCHANT"]],
    ["ADMIN", ["ADMIN"]],
    ["không vai trò", []],
  ]
  for (const [label, roles] of ROLES) {
    for (const from of FROMS) {
      it(`${label} đăng nhập với from=${from}`, () => {
        const expected = canAccess(from, roles) ? from : homeFor(roles)
        expect(resolveAfterLogin({ pathname: from, search: "", hash: "" }, roles)).toBe(expected)
      })
    }
  }

  it("đích cụ thể khớp bảng", () => {
    expect(resolveAfterLogin({ pathname: "/nha-hang/ho-so" }, ["MERCHANT"])).toBe("/nha-hang/ho-so")
    expect(resolveAfterLogin({ pathname: "/quan-tri/tong-quan" }, ["CUSTOMER"])).toBe("/")
    expect(resolveAfterLogin({ pathname: "/nha-hang/ho-so" }, ["ADMIN"])).toBe("/quan-tri/tong-quan")
    expect(resolveAfterLogin(undefined, [])).toBe("/")
  })
})
