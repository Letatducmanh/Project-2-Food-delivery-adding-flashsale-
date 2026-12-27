import type { Reservation, ReserveBody, ReservedResponse, SessionsData, SessionsResponse } from "@/features/flash-sale/api/types"
import { http } from "@/lib/http"

const BASE = "/api/flashsale-service"

/** Danh sách phiên (công khai). Ghi mốc `performance.now()` lúc nhận để suy ra giờ máy chủ về sau. */
export async function getSessions(): Promise<SessionsData> {
  const { data } = await http.get<SessionsResponse>(`${BASE}/sessions`)
  return { ...data, receivedAt: performance.now() }
}

/** Giữ suất. Không có `Idempotency-Key`: gửi lại sau khi đã thành công thì máy chủ trả `409 ALREADY_RESERVED` kèm mã lượt giữ. */
export async function reserve(body: ReserveBody): Promise<ReservedResponse> {
  const { data } = await http.post<ReservedResponse>(`${BASE}/reservations`, body)
  return data
}

/** Lượt giữ của chính khách; mã không có hoặc của người khác đều là `404 NOT_FOUND`. */
export async function getReservation(id: string): Promise<Reservation> {
  const { data } = await http.get<Reservation>(`${BASE}/reservations/${id}`)
  return data
}
