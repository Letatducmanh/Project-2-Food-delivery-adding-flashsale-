import { useQuery } from "@tanstack/react-query"
import type { RegistrationsPlace, SessionsPlace } from "@/features/admin-flash-sale/adminFlashSaleParams"
import { listSessionItems, listSessions } from "@/features/admin-flash-sale/api/adminFlashSaleApi"
import type { AdminSession } from "@/features/admin-flash-sale/api/types"
import { ADMIN_POLL_MS, useFilteredList } from "@/features/admin-shared/hooks/useQueueList"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import { fetchAllPages } from "@/lib/fetchAllPages"

// Khóa truy vấn của khu Flash Sale; có `userId` để đổi tài khoản không lẫn dữ liệu.

export const adminFlashSaleKey = (userId: number | null) => ["admin-flash-sale", userId] as const
export const flashSaleListsKey = (userId: number | null) => [...adminFlashSaleKey(userId), "list"] as const
/** Phần tử ngay sau tiền tố này là bộ lọc trạng thái. */
export const sessionListsKey = (userId: number | null) => [...flashSaleListsKey(userId), "sessions"] as const
export const itemListsKey = (userId: number | null, sessionId: number | null) => [...flashSaleListsKey(userId), "items", sessionId] as const
export const allSessionsKey = (userId: number | null, active: boolean) => [...adminFlashSaleKey(userId), "all-sessions", active] as const
export const allItemsKey = (userId: number | null, sessionId: number | null) => [...adminFlashSaleKey(userId), "all-items", sessionId] as const

/** Một trang của danh sách phiên. */
export function useSessions({ status, page }: SessionsPlace) {
  const { userId } = useAdmin()
  return useFilteredList([...sessionListsKey(userId), status], (from, size) => listSessions(status, from, size), page)
}

/** Một trang đăng ký của một phiên; `sessionId` null → không gọi API. `poll`: phiên còn sắp diễn ra. */
export function useSessionItems(sessionId: number | null, { status, page }: RegistrationsPlace, poll: boolean) {
  const { userId } = useAdmin()
  return useFilteredList([...itemListsKey(userId, sessionId), status], (from, size) => listSessionItems(sessionId as number, status, from, size), page, {
    enabled: sessionId !== null,
    poll,
  })
}

const FRESH = { gcTime: 0, refetchIntervalInBackground: false, refetchOnWindowFocus: true } as const

/**
 * Mọi phiên: máy chủ không có đường đọc một phiên theo mã. `active` false → không gọi API và bỏ dữ liệu cũ, để lần mở sau
 * không kết luận trên bản cũ. `keepAsking`: còn cần hỏi lại định kỳ không.
 */
export function useAllSessions(active: boolean, keepAsking: (sessions: AdminSession[]) => boolean = () => true) {
  const { userId, isAdmin } = useAdmin()
  return useQuery({
    queryKey: allSessionsKey(userId, active),
    queryFn: () => fetchAllPages((page, size) => listSessions(null, page, size)),
    enabled: isAdmin && active,
    refetchInterval: ({ state }) => (state.data === undefined || keepAsking(state.data) ? ADMIN_POLL_MS : false),
    ...FRESH,
  })
}

/** Mọi đăng ký của một phiên, chỉ đọc trong lúc hộp thoại đang mở: danh sách đang lọc không cho biết đăng ký đã đi đâu. */
export function useAllItems(sessionId: number | null) {
  const { userId, isAdmin } = useAdmin()
  return useQuery({
    queryKey: allItemsKey(userId, sessionId),
    queryFn: () => fetchAllPages((page, size) => listSessionItems(sessionId as number, null, page, size)),
    enabled: isAdmin && sessionId !== null,
    refetchInterval: ADMIN_POLL_MS,
    ...FRESH,
  })
}
