import type { SessionsData, SessionsResponse } from "@/features/flash-sale/api/types"
import { http } from "@/lib/http"

const BASE = "/api/flashsale-service"

/** Danh sách phiên (công khai). Ghi mốc `performance.now()` lúc nhận để suy ra giờ máy chủ về sau. */
export async function getSessions(): Promise<SessionsData> {
  const { data } = await http.get<SessionsResponse>(`${BASE}/sessions`)
  return { ...data, receivedAt: performance.now() }
}
