import { describe, expect, it } from "vitest"
import { registerSchema, toRegisterPayload } from "@/features/auth/schemas"

const VALID = { fullName: "Nguyễn Văn A", email: "khach@example.com", phone: "0901234567", password: "matkhau123" }
const PASSWORD_RULE =
  "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu (không dấu cách), có ít nhất một chữ cái và một chữ số"

function message(input: Record<string, unknown>, field: string): string | undefined {
  const result = registerSchema.safeParse(input)
  if (result.success) return undefined
  return result.error.issues.find((issue) => issue.path[0] === field)?.message
}

describe("registerSchema: fullName (≤100, không rỗng, cắt khoảng trắng)", () => {
  it("hợp lệ và được cắt khoảng trắng hai đầu", () => {
    expect(registerSchema.parse({ ...VALID, fullName: "  Nguyễn Văn A \t" }).fullName).toBe("Nguyễn Văn A")
  })

  it("rỗng hoặc chỉ khoảng trắng bị từ chối", () => {
    expect(message({ ...VALID, fullName: "" }, "fullName")).toBe("Nhập họ và tên")
    expect(message({ ...VALID, fullName: "   " }, "fullName")).toBe("Nhập họ và tên")
  })

  it("đúng 100 ký tự được nhận, 101 ký tự bị từ chối", () => {
    expect(registerSchema.safeParse({ ...VALID, fullName: "a".repeat(100) }).success).toBe(true)
    expect(message({ ...VALID, fullName: "a".repeat(101) }, "fullName")).toBe("Họ và tên tối đa 100 ký tự")
  })

  it("độ dài tính sau khi cắt khoảng trắng", () => {
    expect(registerSchema.safeParse({ ...VALID, fullName: ` ${"a".repeat(100)} ` }).success).toBe(true)
  })
})

describe("registerSchema: email (≤255, biểu thức của máy chủ, cắt khoảng trắng)", () => {
  it("cắt khoảng trắng", () => {
    expect(registerSchema.parse({ ...VALID, email: "  Khach@Example.com " }).email).toBe("Khach@Example.com")
  })

  it("rỗng bị từ chối", () => {
    expect(message({ ...VALID, email: "" }, "email")).toBe("Nhập email")
  })

  it("255 ký tự được nhận, 256 bị từ chối", () => {
    const make = (n: number) => `${"a".repeat(n - "@b.vn".length)}@b.vn`
    expect(registerSchema.safeParse({ ...VALID, email: make(255) }).success).toBe(true)
    expect(message({ ...VALID, email: make(256) }, "email")).toBe("Email tối đa 255 ký tự")
  })

  it.each(["khach", "khach@", "@example.com", "khach@example", "kh ach@example.com", "khach@example..com"])(
    "sai định dạng: %s",
    (email) => {
      expect(message({ ...VALID, email }, "email")).toBe("Email chưa đúng định dạng, ví dụ ten@example.com")
    }
  )
})

describe("registerSchema: phone (bỏ khoảng trắng và dấu `.`, rồi đúng `0` + 9 chữ số)", () => {
  it.each(["0901234567", "0901 234 567", "0901.234.567", " 0901 234.567 "])("nhận %s", (phone) => {
    expect(registerSchema.safeParse({ ...VALID, phone }).success).toBe(true)
  })

  it.each([
    ["9 chữ số", "090123456"],
    ["11 chữ số", "09012345678"],
    ["có chữ cái", "09012345ab"],
    ["bắt đầu khác 0", "1901234567"],
    ["rỗng", ""],
    ["có dấu +84", "+84901234567"],
    ["có dấu gạch ngang", "0901-234-567"],
  ])("từ chối %s", (_name, phone) => {
    expect(message({ ...VALID, phone }, "phone")).toBe("Số điện thoại gồm 10 chữ số, bắt đầu bằng 0")
  })
})

describe("registerSchema: password (8–64, `!`…`~`, ≥1 chữ cái a–z/A–Z, ≥1 chữ số)", () => {
  it.each(["matkhau123", "Abcdef1!", "12345678a", `a1${"x".repeat(62)}`, "P@ssw0rd~"])("nhận %s", (password) => {
    expect(registerSchema.safeParse({ ...VALID, password }).success).toBe(true)
  })

  it.each([
    ["7 ký tự", "abcde12"],
    ["65 ký tự", `a1${"x".repeat(63)}`],
    ["có dấu cách", "mat khau123"],
    ["chữ có dấu", "matkhẩu123"],
    ["emoji", "matkhau123😀"],
    ["chỉ chữ cái", "matkhauabc"],
    ["chỉ chữ số", "12345678"],
    ["chỉ ký hiệu và số", "!!!!1111"],
  ])("từ chối %s bằng thông báo nêu đủ quy tắc", (_name, password) => {
    expect(message({ ...VALID, password }, "password")).toBe(PASSWORD_RULE)
  })

  it("rỗng: nhắc nhập mật khẩu", () => {
    expect(message({ ...VALID, password: "" }, "password")).toBe("Nhập mật khẩu")
  })

  it("không cắt khoảng trắng ở mật khẩu (khoảng trắng là lỗi)", () => {
    expect(message({ ...VALID, password: " matkhau123" }, "password")).toBe(PASSWORD_RULE)
  })
})

describe("toRegisterPayload", () => {
  it("cắt họ tên và email, quy số điện thoại về 10 chữ số liền, KHÔNG có trường vai trò", () => {
    const payload = toRegisterPayload({
      fullName: "  Nguyễn Văn A ",
      email: "  Khach@Example.com ",
      phone: "0901 234.567",
      password: "matkhau123",
    })
    expect(payload).toEqual({
      fullName: "Nguyễn Văn A",
      email: "Khach@Example.com",
      phone: "0901234567",
      password: "matkhau123",
    })
    expect(Object.keys(payload).sort()).toEqual(["email", "fullName", "password", "phone"])
    expect(payload).not.toHaveProperty("role")
    expect(payload).not.toHaveProperty("roles")
  })
})
