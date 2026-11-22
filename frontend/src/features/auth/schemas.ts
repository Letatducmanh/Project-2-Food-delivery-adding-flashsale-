import { z } from "zod"

// Quy tắc khớp máy chủ (data-model.md mục 5). KHÔNG dùng z.email(): biểu thức của máy chủ rộng hơn.
// Email: `[^@\s]+@[^@\s.]+(\.[^@\s.]+)+`, cắt khoảng trắng hai đầu, ≤255 ký tự.
export const EMAIL_PATTERN = /^[^@\s]+@[^@\s.]+(\.[^@\s.]+)+$/

const emailField = z
  .string({ error: "Nhập email" })
  .trim()
  .min(1, "Nhập email")
  .max(255, "Email tối đa 255 ký tự")
  .regex(EMAIL_PATTERN, "Email chưa đúng định dạng, ví dụ ten@example.com")

/** Đăng nhập: mật khẩu chỉ cần không rỗng (không áp quy tắc đăng ký, không cắt khoảng trắng). */
export const loginSchema = z.object({
  email: emailField,
  password: z.string({ error: "Nhập mật khẩu" }).min(1, "Nhập mật khẩu"),
})

export type LoginValues = z.infer<typeof loginSchema>


const PASSWORD_RULE =
  "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu (không dấu cách), có ít nhất một chữ cái và một chữ số"

/** Bỏ khoảng trắng và dấu `.` (quy tắc của máy chủ), chưa kiểm định dạng. */
export function normalizePhone(raw: string): string {
  return raw.replace(/[\s.]/g, "")
}

/**
 * Đăng ký (khách hàng và đối tác dùng chung; data-model.md mục 5, identity-api.md mục 1):
 * - fullName: cắt khoảng trắng, không rỗng, ≤100;
 * - email: như đăng nhập (≤255, biểu thức máy chủ);
 * - phone: bỏ khoảng trắng và dấu `.`, rồi đúng `0` + 9 chữ số;
 * - password: 8–64 ký tự, mỗi ký tự trong `!`…`~`, ≥1 chữ cái a–z/A–Z và ≥1 chữ số. Không cắt khoảng trắng.
 * KHÔNG có trường vai trò: đối tác và khách hàng khác nhau ở đường gọi, không ở thân yêu cầu.
 */
export const registerSchema = z.object({
  fullName: z
    .string({ error: "Nhập họ và tên" })
    .trim()
    .min(1, "Nhập họ và tên")
    .max(100, "Họ và tên tối đa 100 ký tự"),
  email: emailField,
  phone: z
    .string({ error: "Nhập số điện thoại" })
    .refine((value) => /^0\d{9}$/.test(normalizePhone(value)), "Số điện thoại gồm 10 chữ số, bắt đầu bằng 0"),
  password: z
    .string({ error: "Nhập mật khẩu" })
    .min(1, "Nhập mật khẩu")
    .refine(
      (value) => value.length >= 8 && value.length <= 64 && /^[!-~]+$/.test(value) && /[A-Za-z]/.test(value) && /\d/.test(value),
      PASSWORD_RULE
    ),
})

export type RegisterInput = z.infer<typeof registerSchema>

/** Thân yêu cầu gửi lên máy chủ: đã cắt `fullName` và `email`, `phone` còn 10 chữ số liền; không có vai trò. */
export function toRegisterPayload(values: RegisterInput): RegisterInput {
  return {
    fullName: values.fullName.trim(),
    email: values.email.trim(),
    phone: normalizePhone(values.phone),
    password: values.password,
  }
}
