import type {
  DocumentType,
  ImageSlot,
  RestaurantInfoBody,
  RestaurantView,
  SubmitRestaurantBody,
} from "@/features/merchant-restaurant/api/types"
import type { OperatingStatus } from "@/features/restaurants/api/types"
import { normalizeAxiosError } from "@/lib/errors"
import { http } from "@/lib/http"

// Hồ sơ quán của chủ quán (specs/004-nha-hang/contracts/restaurant-api.md, specs/007-anh-mo-ta-quan/contracts/merchant-media-api.md), qua instance Axios duy nhất.

const BASE = "/api/restaurant-service/restaurants/me"

/** Hai giấy tới 20 MB: hạn chung 15 giây không đủ khi mạng chậm. */
const SUBMIT_TIMEOUT_MS = 120_000
/** Một tệp tới 10 MB, gửi lên hoặc tải về. */
const FILE_TIMEOUT_MS = 60_000

/** `GET /restaurants/me`; chưa nộp hồ sơ (`404 RESTAURANT_NOT_FOUND`) là một trạng thái bình thường → `null`. */
export async function getMyRestaurant(): Promise<RestaurantView | null> {
  try {
    const { data } = await http.get<RestaurantView>(BASE)
    return data
  } catch (raw) {
    const error = normalizeAxiosError(raw)
    if (error.code === "RESTAURANT_NOT_FOUND") return null
    throw error
  }
}

/** `PUT /operating-status`: trả cả hồ sơ với `version` mới. */
export async function setOperatingStatus(status: OperatingStatus): Promise<RestaurantView> {
  const { data } = await http.put<RestaurantView>(`${BASE}/operating-status`, { status })
  return data
}

// `postForm`, `putForm`: `http.post` với FormData bị đổi thành JSON vì `Content-Type` mặc định, mất tệp.

/** `POST /restaurants/me`: nộp hồ sơ lần đầu. */
export async function submitRestaurant({ cuisineIds, businessLicense, foodSafetyCertificate, ...info }: SubmitRestaurantBody): Promise<RestaurantView> {
  const form = new FormData()
  for (const [field, value] of Object.entries(info)) form.set(field, String(value))
  // Lặp lại phần cùng tên, đúng thứ tự: mã đầu là loại chính.
  for (const id of cuisineIds) form.append("cuisineIds", String(id))
  form.set("businessLicense", businessLicense)
  form.set("foodSafetyCertificate", foodSafetyCertificate)
  const { data } = await http.postForm<RestaurantView>(BASE, form, { timeout: SUBMIT_TIMEOUT_MS })
  return data
}

/** `PUT /restaurants/me`: thay toàn bộ thông tin. */
export async function updateRestaurant(body: RestaurantInfoBody & { version: number }): Promise<RestaurantView> {
  const { data } = await http.put<RestaurantView>(BASE, body)
  return data
}

/** `POST /resubmit`: gửi duyệt lại hồ sơ bị từ chối. */
export async function resubmitRestaurant(version: number): Promise<RestaurantView> {
  const { data } = await http.post<RestaurantView>(`${BASE}/resubmit`, { version })
  return data
}

/** `POST /documents/{docType}`. Phản hồi là giấy, không phải hồ sơ, nên không trả ra: nơi gọi tải lại hồ sơ. */
export async function uploadDocument(docType: DocumentType, file: File): Promise<void> {
  const form = new FormData()
  form.set("file", file)
  await http.postForm(`${BASE}/documents/${docType}`, form, { timeout: FILE_TIMEOUT_MS })
}

export async function getDocumentFile(id: number): Promise<Blob> {
  const { data } = await http.get<Blob>(`${BASE}/documents/${id}/file`, { responseType: "blob", timeout: FILE_TIMEOUT_MS })
  return data
}

/** Logo, ảnh bìa ở mọi trạng thái hồ sơ, cần token. */
export async function getRestaurantImage(slot: ImageSlot): Promise<Blob> {
  const { data } = await http.get<Blob>(`${BASE}/${slot}`, { responseType: "blob", timeout: FILE_TIMEOUT_MS })
  return data
}

export async function setRestaurantImage(slot: ImageSlot, version: number, image: File): Promise<RestaurantView> {
  const form = new FormData()
  form.set("version", String(version))
  form.set("image", image)
  const { data } = await http.putForm<RestaurantView>(`${BASE}/${slot}`, form, { timeout: FILE_TIMEOUT_MS })
  return data
}

export async function deleteRestaurantImage(slot: ImageSlot, version: number): Promise<RestaurantView> {
  const { data } = await http.delete<RestaurantView>(`${BASE}/${slot}`, { params: { version } })
  return data
}

/** `PUT /description`; chuỗi rỗng là xóa mô tả. */
export async function setDescription(version: number, description: string): Promise<RestaurantView> {
  const { data } = await http.put<RestaurantView>(`${BASE}/description`, { version, description })
  return data
}
