import type { MerchantSession, RegisterItemBody, Registration } from "@/features/merchant-flash-sale/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Flash Sale của quán (specs/013-fs-phien/contracts/merchant-api.md), qua instance Axios duy nhất. `page` tính từ 0.

const BASE = "/api/flashsale-service/merchant"

/** Chỉ phiên còn nhận đăng ký (`SCHEDULED`), gần nhất trước. */
export async function listOpenSessions(page: number, size: number): Promise<Page<MerchantSession>> {
  const { data } = await http.get<Page<MerchantSession>>(`${BASE}/sessions`, { params: { page, size } })
  return data
}

/** Đăng ký của chính quán, mới nhất trước, mọi trạng thái; `sessionId` để lọc theo phiên. */
export async function listRegistrations(page: number, size: number, sessionId?: number): Promise<Page<Registration>> {
  const { data } = await http.get<Page<Registration>>(`${BASE}/items`, { params: { sessionId, page, size } })
  return data
}

/** Đăng ký món. Không có `Idempotency-Key`: gửi lại sau khi đã thành công thì nhận `409 ITEM_ALREADY_REGISTERED`. */
export async function registerItem(body: RegisterItemBody): Promise<Registration> {
  const { data } = await http.post<Registration>(`${BASE}/items`, body)
  return data
}
