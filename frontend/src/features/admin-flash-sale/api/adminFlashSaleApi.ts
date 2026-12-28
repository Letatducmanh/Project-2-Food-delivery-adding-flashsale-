import type { AdminRegistration, AdminSession, SessionDraft } from "@/features/admin-flash-sale/api/types"
import type { RegistrationStatus, SessionStatus } from "@/features/merchant-flash-sale/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Quản trị viên quản lý phiên và duyệt đăng ký (specs/013-fs-phien/contracts/admin-api.md), qua instance Axios duy nhất.
// Không có đường đọc một phiên theo mã. `page` tính từ 0; `status` null → không lọc.

const BASE = "/api/flashsale-service/admin"

const listParams = (status: string | null, page: number, size: number) => (status ? { status, page, size } : { page, size })

export async function listSessions(status: SessionStatus | null, page: number, size: number): Promise<Page<AdminSession>> {
  const { data } = await http.get<Page<AdminSession>>(`${BASE}/sessions`, { params: listParams(status, page, size) })
  return data
}

/** Không có khóa chống lặp: gửi lại sau khi đã thành công thì nhận `409 SESSION_OVERLAP` với chính phiên vừa tạo. */
export async function createSession(draft: SessionDraft): Promise<AdminSession> {
  const { data } = await http.post<AdminSession>(`${BASE}/sessions`, draft)
  return data
}

export async function updateSession(id: number, body: SessionDraft & { version: number }): Promise<AdminSession> {
  const { data } = await http.put<AdminSession>(`${BASE}/sessions/${id}`, body)
  return data
}

export async function cancelSession(id: number, body: { reason: string; version: number }): Promise<AdminSession> {
  const { data } = await http.post<AdminSession>(`${BASE}/sessions/${id}/cancel`, body)
  return data
}

/** Đăng ký trước nằm trước. */
export async function listSessionItems(
  sessionId: number,
  status: RegistrationStatus | null,
  page: number,
  size: number
): Promise<Page<AdminRegistration>> {
  const { data } = await http.get<Page<AdminRegistration>>(`${BASE}/sessions/${sessionId}/items`, { params: listParams(status, page, size) })
  return data
}

export async function approveItem(id: number): Promise<AdminRegistration> {
  const { data } = await http.post<AdminRegistration>(`${BASE}/items/${id}/approve`)
  return data
}

export async function rejectItem(id: number, reason: string): Promise<AdminRegistration> {
  const { data } = await http.post<AdminRegistration>(`${BASE}/items/${id}/reject`, { reason })
  return data
}
