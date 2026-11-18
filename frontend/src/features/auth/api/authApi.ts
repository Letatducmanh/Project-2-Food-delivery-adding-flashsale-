import { http } from "@/lib/http"
import type { Role } from "@/features/auth/roles"

// Hình dạng theo specs/002-tai-khoan/contracts/identity-api.md. Chỉ dùng accessToken, refreshToken, user
// (không dùng expiresIn: không tin đồng hồ máy khách).

const BASE = "/api/identity-service/auth"

export interface SessionUser {
  id: number
  email: string
  fullName: string
  /** Giá trị lạ (vai trò mới sau này) được giữ nguyên nhưng không có khu mặc định. */
  roles: Array<Role | string>
}

export interface RegisterBody {
  fullName: string
  email: string
  phone: string
  password: string
}

export interface LoginBody {
  email: string
  password: string
}

export interface LoginResponse {
  accessToken: string
  refreshToken: string
  user: SessionUser
}

export interface RefreshResponse {
  accessToken: string
}

export async function registerCustomer(body: RegisterBody): Promise<SessionUser> {
  const { data } = await http.post<SessionUser>(`${BASE}/register/customer`, body, { skipAuthRefresh: true })
  return data
}

export async function registerMerchant(body: RegisterBody): Promise<SessionUser> {
  const { data } = await http.post<SessionUser>(`${BASE}/register/merchant`, body, { skipAuthRefresh: true })
  return data
}

export async function login(body: LoginBody): Promise<LoginResponse> {
  const { data } = await http.post<LoginResponse>(`${BASE}/login`, body, { skipAuthRefresh: true })
  return data
}

export async function refresh(refreshToken: string): Promise<RefreshResponse> {
  const { data } = await http.post<RefreshResponse>(`${BASE}/refresh`, { refreshToken }, { skipAuthRefresh: true })
  return data
}

/** Đăng xuất: tự đặt `Authorization` từ bản chụp (xóa phiên ở máy xảy ra TRƯỚC khi gọi), mong đợi `204`. */
export async function logout(snapshot: { accessToken: string; refreshToken: string }): Promise<void> {
  await http.post(
    `${BASE}/logout`,
    { refreshToken: snapshot.refreshToken },
    { headers: { Authorization: `Bearer ${snapshot.accessToken}` }, skipAuthRefresh: true }
  )
}
