import { useMutation } from "@tanstack/react-query"
import { useCallback, useRef } from "react"
import { useLocation } from "react-router"
import { login, type LoginBody } from "@/features/auth/api/authApi"
import { resolveAfterLogin } from "@/features/auth/redirect"
import { setSession } from "@/features/auth/session/sessionStore"

/**
 * Đăng nhập. `submit` trả về đích cần chuyển tới (từ `resolveAfterLogin`).
 * Khóa gửi trùng: gọi `submit` khi lệnh trước chưa xong thì trả lại CHÍNH lời hứa đang chạy, không gửi yêu cầu mới.
 * Lỗi được ném dưới dạng `ApiError` (đã chuẩn hóa ở `http.ts`); `401 INVALID_CREDENTIALS` không kích hoạt làm mới token.
 */
export function useLogin() {
  const location = useLocation()
  const from = (location.state as { from?: unknown } | null)?.from

  // `from` đi vào mutation qua biến của lần gọi (không đọc ref lúc render).
  const mutation = useMutation({
    mutationFn: async ({ body, from }: { body: LoginBody; from: unknown }): Promise<string> => {
      const response = await login(body)
      setSession(response)
      return resolveAfterLogin(from, response.user.roles)
    },
  })

  const inflight = useRef<Promise<string> | null>(null)
  const { mutateAsync } = mutation

  const submit = useCallback(
    (body: LoginBody): Promise<string> => {
      if (inflight.current) return inflight.current
      const promise = mutateAsync({ body, from }).finally(() => {
        inflight.current = null
      })
      inflight.current = promise
      return promise
    },
    [mutateAsync, from]
  )

  return { submit, isPending: mutation.isPending }
}
