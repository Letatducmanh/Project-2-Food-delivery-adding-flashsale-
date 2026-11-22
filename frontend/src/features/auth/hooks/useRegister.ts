import { useMutation } from "@tanstack/react-query"
import { useCallback, useRef } from "react"
import { registerCustomer, registerMerchant } from "@/features/auth/api/authApi"
import { toRegisterPayload, type RegisterInput } from "@/features/auth/schemas"

export type RegisterVariant = "customer" | "partner"

/**
 * Đăng ký tài khoản khách hàng (`customer`, `POST …/register/customer`) hoặc đối tác (`partner`, `…/register/merchant`).
 * Máy chủ KHÔNG trả token và hook này KHÔNG gọi `setSession`: người dùng tự đăng nhập sau đó.
 * `submit` trả `{ email }` (đã cắt khoảng trắng) để trang đăng nhập điền sẵn.
 * Khóa gửi trùng: gọi khi lệnh trước chưa xong thì trả lại chính lời hứa đang chạy.
 * Lỗi được ném dưới dạng `ApiError` (409 CONFLICT mang `fieldErrors` cho `email` và `phone`).
 */
export function useRegister(variant: RegisterVariant) {
  const mutation = useMutation({
    mutationFn: async (values: RegisterInput): Promise<{ email: string }> => {
      const payload = toRegisterPayload(values)
      if (variant === "partner") await registerMerchant(payload)
      else await registerCustomer(payload)
      return { email: payload.email }
    },
  })

  const inflight = useRef<Promise<{ email: string }> | null>(null)
  const { mutateAsync } = mutation

  const submit = useCallback(
    (values: RegisterInput): Promise<{ email: string }> => {
      if (inflight.current) return inflight.current
      const promise = mutateAsync(values).finally(() => {
        inflight.current = null
      })
      inflight.current = promise
      return promise
    },
    [mutateAsync]
  )

  return { submit, isPending: mutation.isPending }
}
