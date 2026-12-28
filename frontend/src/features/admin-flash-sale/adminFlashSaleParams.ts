import { parsePageParam } from "@/features/admin-shared/adminParams"
import type { RegistrationStatus, SessionStatus } from "@/features/merchant-flash-sale/api/types"

// Địa chỉ của khu Flash Sale trong trang quản trị. Hàm thuần; giá trị sai → mặc định.

/** Chỗ đang đứng ở danh sách phiên; `status` null là "Tất cả". Trang tính từ 1. */
export interface SessionsPlace {
  status: SessionStatus | null
  page: number
}

/** Bộ lọc và trang của bảng đăng ký trong một phiên. */
export interface RegistrationsPlace {
  status: ReviewFilter | null
  page: number
}

/** `REMOVED` không có luồng tạo ra nên không có nút lọc. */
export type ReviewFilter = Exclude<RegistrationStatus, "REMOVED">

const BASE = "/quan-tri/flash-sale"
const SESSION_SLUGS: Record<SessionStatus, string> = {
  SCHEDULED: "sap-dien-ra",
  ACTIVE: "dang-dien-ra",
  ENDED: "da-ket-thuc",
  CANCELLED: "da-huy",
}
const REVIEW_SLUGS: Record<ReviewFilter, string> = { PENDING: "cho-duyet", APPROVED: "duoc-ban", REJECTED: "bi-tu-choi" }
export const SESSION_STATUSES = Object.keys(SESSION_SLUGS) as SessionStatus[]
export const REVIEW_FILTERS = Object.keys(REVIEW_SLUGS) as ReviewFilter[]

/** Ở trang của một phiên, chỗ xuất phát mang tên riêng để không lẫn với bộ lọc đăng ký. */
const ORIGIN = "ds-"

function read<S extends string>(search: URLSearchParams, slugs: Record<S, string>, prefix = ""): { status: S | null; page: number } {
  const slug = search.get(`${prefix}trang-thai`)
  const status = (Object.keys(slugs) as S[]).find((value) => slugs[value] === slug) ?? null
  return { status, page: parsePageParam(search.get(`${prefix}trang`)) }
}

function write<S extends string>(search: URLSearchParams, slugs: Record<S, string>, { status, page = 1 }: { status?: S | null; page?: number }, prefix = "") {
  if (status) search.set(`${prefix}trang-thai`, slugs[status])
  if (page > 1) search.set(`${prefix}trang`, String(page))
}

const withQuery = (path: string, search: URLSearchParams) => (search.size > 0 ? `${path}?${search.toString()}` : path)

export function parseSessionsPlace(search: URLSearchParams): SessionsPlace {
  return read(search, SESSION_SLUGS)
}

export function parseSessionsOrigin(search: URLSearchParams): SessionsPlace {
  return read(search, SESSION_SLUGS, ORIGIN)
}

export function parseRegistrationsPlace(search: URLSearchParams): RegistrationsPlace {
  return read(search, REVIEW_SLUGS)
}

export function adminSessionsPath(place: Partial<SessionsPlace> = {}): string {
  const search = new URLSearchParams()
  write(search, SESSION_SLUGS, place)
  return withQuery(BASE, search)
}

/** `origin`: chỗ đang đứng ở danh sách phiên, để quay về đúng chỗ. */
export function adminSessionPath(id: number, origin: Partial<SessionsPlace> = {}, place: Partial<RegistrationsPlace> = {}): string {
  const search = new URLSearchParams()
  write(search, REVIEW_SLUGS, place)
  write(search, SESSION_SLUGS, origin, ORIGIN)
  return withQuery(`${BASE}/${id}`, search)
}
