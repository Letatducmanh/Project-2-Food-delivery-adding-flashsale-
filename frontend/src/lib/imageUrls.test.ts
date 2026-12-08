import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { http } from "@/lib/http"
import { dishImageUrl, gatewayUrl, restaurantCoverUrl, restaurantLogoUrl } from "@/lib/imageUrls"

// Đường ảnh không đi qua Axios: thẻ <img> trỏ thẳng địa chỉ Gateway (contracts/api-client-delta.md mục 3, D110).

describe("imageUrls", () => {
  let saved: string | undefined

  beforeEach(() => {
    saved = http.defaults.baseURL
    http.defaults.baseURL = "http://localhost:8080"
  })

  afterEach(() => {
    http.defaults.baseURL = saved
  })

  it("gatewayUrl ghép địa chỉ Gateway với đường tương đối", () => {
    expect(gatewayUrl("/api/restaurant-service/dishes/901/image")).toBe(
      "http://localhost:8080/api/restaurant-service/dishes/901/image"
    )
  })

  it("gatewayUrl(null) → undefined (khung trung tính)", () => {
    expect(gatewayUrl(null)).toBeUndefined()
  })

  it("không nhân đôi dấu / khi baseURL có / ở cuối", () => {
    http.defaults.baseURL = "http://localhost:8080/"
    expect(gatewayUrl("/api/x")).toBe("http://localhost:8080/api/x")
  })

  it("ảnh món, logo, ảnh bìa", () => {
    expect(dishImageUrl(901)).toBe("http://localhost:8080/api/restaurant-service/dishes/901/image")
    expect(restaurantLogoUrl(5)).toBe("http://localhost:8080/api/restaurant-service/restaurants/5/logo")
    expect(restaurantCoverUrl(5)).toBe("http://localhost:8080/api/restaurant-service/restaurants/5/cover")
  })
})
