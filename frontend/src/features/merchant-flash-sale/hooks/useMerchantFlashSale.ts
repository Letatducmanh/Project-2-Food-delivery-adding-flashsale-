import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { listOpenSessions, listRegistrations } from "@/features/merchant-flash-sale/api/merchantFlashSaleApi"
import { fetchAllPages } from "@/lib/fetchAllPages"

/** Nhịp hỏi lại: phiên và kết quả duyệt do quản trị viên đổi. */
export const MERCHANT_FLASH_SALE_POLL_MS = 15_000

const PAGE_SIZE = 20

/** Tab ẩn thì ngừng hỏi, tab hiện lại thì hỏi ngay. */
const POLLING = {
  refetchInterval: MERCHANT_FLASH_SALE_POLL_MS,
  refetchIntervalInBackground: false,
  refetchOnWindowFocus: "always",
} as const

/** Tiền tố chung của mọi danh sách đăng ký; có `userId` để đổi tài khoản không lẫn dữ liệu. */
export function registrationsKey(userId: number | null) {
  return ["merchant-flash-sale", userId, "registrations"] as const
}

export function sessionRegistrationsKey(userId: number | null, sessionId: number) {
  return [...registrationsKey(userId), "session", sessionId] as const
}

/** Mọi phiên còn nhận đăng ký, gần nhất trước. */
export function useOpenSessions() {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: ["merchant-flash-sale", userId, "sessions"],
    queryFn: () => fetchAllPages(listOpenSessions),
    enabled: isMerchant,
    ...POLLING,
  })
}

/** Một trang của bảng đăng ký, `page` tính từ 1. */
export function useRegistrationPage(page: number) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: [...registrationsKey(userId), "page", page],
    queryFn: () => listRegistrations(page - 1, PAGE_SIZE),
    enabled: isMerchant,
    placeholderData: keepPreviousData,
    ...POLLING,
  })
}

/** Mọi đăng ký của quán trong một phiên. Không hỏi định kỳ: tải khi vào trang và sau mỗi lần gửi. */
export function useSessionRegistrations(sessionId: number) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: sessionRegistrationsKey(userId, sessionId),
    queryFn: () => fetchAllPages((page, size) => listRegistrations(page, size, sessionId)),
    enabled: isMerchant,
  })
}
