import { http } from "@/lib/http"

/**
 * Dựng địa chỉ ảnh qua Gateway (specs/009-giao-dien-dat-hang-cod/research.md D110, contracts/api-client-delta.md mục 3).
 * Ảnh không đi qua Axios và không gắn `Authorization` (đường ảnh công khai).
 */

const RS = "/api/restaurant-service"

/** Ghép địa chỉ Gateway (`http.defaults.baseURL`) với đường tương đối; `null` → `undefined` (khung trung tính). */
export function gatewayUrl(path: string | null): string | undefined {
  if (path === null) return undefined
  const base = (http.defaults.baseURL ?? "").replace(/\/+$/, "")
  return `${base}${path.startsWith("/") ? path : `/${path}`}`
}

/** Ảnh món: luôn thử; `404` thì `ImageWithFallback` hiện khung trung tính. */
export function dishImageUrl(dishId: number): string {
  return gatewayUrl(`${RS}/dishes/${dishId}/image`) as string
}

/** Logo quán: chỉ gọi khi `hasLogo = true`. */
export function restaurantLogoUrl(restaurantId: number): string {
  return gatewayUrl(`${RS}/restaurants/${restaurantId}/logo`) as string
}

/** Ảnh bìa quán: chỉ gọi khi `hasCover = true`. */
export function restaurantCoverUrl(restaurantId: number): string {
  return gatewayUrl(`${RS}/restaurants/${restaurantId}/cover`) as string
}
