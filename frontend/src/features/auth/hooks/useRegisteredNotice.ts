import { useEffect, useState } from "react"
import { useLocation, useNavigate } from "react-router"

export interface RegisteredNotice {
  email: string
}

function readRegistered(state: unknown): RegisteredNotice | null {
  if (typeof state !== "object" || state === null) return null
  const registered = (state as { registered?: unknown }).registered
  if (typeof registered !== "object" || registered === null) return null
  const email = (registered as { email?: unknown }).email
  return typeof email === "string" ? { email } : null
}

/**
 * Đọc khóa `registered` của trạng thái điều hướng MỘT lần rồi xóa khỏi `history.state` (giữ `from`).
 * Tải lại trang thì mất thông báo và email điền sẵn (FR-012). Email không đi qua URL.
 *
 * An toàn với React StrictMode: giá trị đọc được giữ trong state của hook (không mất khi effect chạy hai lần);
 * việc xóa là idempotent (điều hướng thay thế tới cùng đường dẫn với trạng thái đã bỏ `registered`).
 * Đăng ký mới trong lúc hook còn gắn (khóa `registered` khác xuất hiện) được nhận thay giá trị cũ.
 */
export function useRegisteredNotice(): RegisteredNotice | null {
  const location = useLocation()
  const navigate = useNavigate()
  const incoming = readRegistered(location.state)
  const from = (location.state as { from?: unknown } | null)?.from

  const [captured, setCaptured] = useState<RegisteredNotice | null>(incoming)
  // Điều chỉnh state ngay lúc render khi có đăng ký mới (mẫu của React, không dùng effect để setState).
  if (incoming && incoming !== captured && incoming.email !== captured?.email) {
    setCaptured(incoming)
  }

  const hasIncoming = incoming !== null
  const { pathname, search } = location
  useEffect(() => {
    if (!hasIncoming) return
    navigate(`${pathname}${search}`, { replace: true, state: from === undefined ? null : { from } })
  }, [hasIncoming, pathname, search, from, navigate])

  return captured
}
