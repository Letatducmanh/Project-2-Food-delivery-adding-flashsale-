import { describe, expect, it } from "vitest"
import { loginSchema } from "@/features/auth/schemas"

function fieldMessage(input: unknown, field: string): string | undefined {
  const result = loginSchema.safeParse(input)
  if (result.success) return undefined
  return result.error.issues.find((issue) => issue.path[0] === field)?.message
}

describe("loginSchema", () => {
  it("admin@giaodoan.local hợp lệ", () => {
    const result = loginSchema.safeParse({ email: "admin@giaodoan.local", password: "Admin@123" })
    expect(result.success).toBe(true)
  })

  it("email được cắt khoảng trắng hai đầu", () => {
    const result = loginSchema.parse({ email: "  khach@example.com \t", password: "x" })
    expect(result.email).toBe("khach@example.com")
  })

  it("email rỗng hoặc chỉ có khoảng trắng bị từ chối với thông báo cụ thể", () => {
    expect(fieldMessage({ email: "", password: "x" }, "email")).toBe("Nhập email")
    expect(fieldMessage({ email: "   ", password: "x" }, "email")).toBe("Nhập email")
  })

  it("email dài quá 255 ký tự bị từ chối", () => {
    const tooLong = `${"a".repeat(256 - "@b.vn".length)}@b.vn`
    expect(tooLong).toHaveLength(256)
    expect(fieldMessage({ email: tooLong, password: "x" }, "email")).toBe("Email tối đa 255 ký tự")
    const exactly255 = `${"a".repeat(255 - "@b.vn".length)}@b.vn`
    expect(exactly255).toHaveLength(255)
    expect(loginSchema.safeParse({ email: exactly255, password: "x" }).success).toBe(true)
  })

  it.each(["khach", "khach@", "@example.com", "khach@example", "khach@@example.com", "kh ach@example.com", "khach@exam ple.com", "khach@.com", "khach@example..com", "khach@example."])(
    "email sai định dạng của máy chủ bị từ chối: %s",
    (email) => {
      expect(fieldMessage({ email, password: "x" }, "email")).toBe("Email chưa đúng định dạng, ví dụ ten@example.com")
    }
  )

  it("dùng biểu thức của máy chủ, không dùng z.email(): nhận địa chỉ mà z.email() từ chối", () => {
    // `[^@\s]+@[^@\s.]+(\.[^@\s.]+)+` chấp nhận ký tự mà z.email() loại (ví dụ dấu nháy đơn, tên miền .local).
    expect(loginSchema.safeParse({ email: "o'brien@giaodoan.local", password: "x" }).success).toBe(true)
    expect(loginSchema.safeParse({ email: "a+b@sub.example.co.uk", password: "x" }).success).toBe(true)
  })

  it("mật khẩu chỉ cần không rỗng (không áp quy tắc đăng ký)", () => {
    expect(loginSchema.safeParse({ email: "a@b.vn", password: "a" }).success).toBe(true)
    expect(loginSchema.safeParse({ email: "a@b.vn", password: "co dau cach và chữ có dấu" }).success).toBe(true)
    expect(fieldMessage({ email: "a@b.vn", password: "" }, "password")).toBe("Nhập mật khẩu")
  })

  it("mật khẩu không bị cắt khoảng trắng", () => {
    const result = loginSchema.parse({ email: "a@b.vn", password: "  x  " })
    expect(result.password).toBe("  x  ")
  })

  it("thiếu trường thì báo lỗi ở đúng trường", () => {
    expect(fieldMessage({ password: "x" }, "email")).toBeTruthy()
    expect(fieldMessage({ email: "a@b.vn" }, "password")).toBeTruthy()
  })
})
