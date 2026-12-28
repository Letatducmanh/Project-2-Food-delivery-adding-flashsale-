import { AxiosHeaders, type InternalAxiosRequestConfig } from "axios"
import { beforeEach, describe, expect, it } from "vitest"
import * as api from "@/features/merchant-dishes/api/merchantDishesApi"
import { dish } from "@/features/merchant-flash-sale/testData"
import { http } from "@/lib/http"

const BASE = "/api/restaurant-service/restaurants/me/dishes"
let config: InternalAxiosRequestConfig

beforeEach(() => {
  http.defaults.adapter = (request) => {
    config = request
    return Promise.resolve({ data: dish(31), status: 200, statusText: "", headers: {}, config: request, request: {} })
  }
})

const parts = () => {
  expect(config.data).toBeInstanceOf(FormData)
  return Object.fromEntries((config.data as FormData).entries())
}
const isJson = () => AxiosHeaders.from(config.headers).getContentType()?.toString().includes("application/json") ?? false

describe("merchantDishesApi", () => {
  const image = new File(["anh"], "a.png", { type: "image/png" })

  it("thêm món: multipart đủ phần, còn nguyên ảnh, chờ tới 60 giây", async () => {
    await api.createDish({ name: "Phở gà", description: "Thơm\nngon", price: 45000, categoryId: 3, image })
    expect([config.method, config.url, config.timeout]).toEqual(["post", BASE, 60_000])
    expect(isJson()).toBe(false)
    expect(parts()).toEqual({ name: "Phở gà", description: "Thơm\nngon", price: "45000", categoryId: "3", image })
  })

  it("thêm món không danh mục: không gửi phần categoryId", async () => {
    await api.createDish({ name: "Phở gà", description: "", price: 45000, categoryId: null, image })
    expect(parts()).toEqual({ name: "Phở gà", description: "", price: "45000", image })
  })

  it("sửa món: multipart có version; không đổi ảnh thì không có phần image", async () => {
    await api.editDish(31, { version: 7, name: "Phở gà", description: "", image: null })
    expect([config.method, config.url, config.timeout]).toEqual(["put", `${BASE}/31`, 60_000])
    expect(isJson()).toBe(false)
    expect(parts()).toEqual({ version: "7", name: "Phở gà", description: "" })
    await api.editDish(31, { version: 7, name: "Phở gà", description: "", image })
    expect(parts().image).toBe(image)
  })

  it.each([
    ["đổi giá", () => api.changeDishPrice(31, { version: 2, price: 50000 }), "put", "/31/price", { version: 2, price: 50000 }],
    ["đổi danh mục", () => api.changeDishCategory(31, { version: 2, categoryId: 3 }), "put", "/31/category", { version: 2, categoryId: 3 }],
    ["bỏ danh mục: categoryId null có mặt", () => api.changeDishCategory(31, { version: 2, categoryId: null }), "put", "/31/category", { version: 2, categoryId: null }],
    ["hết món", () => api.setDishAvailability(31, false), "put", "/31/availability", { available: false }],
  ] as const)("%s", async (_name, call, method, path, body) => {
    await call()
    expect([config.method, config.url]).toEqual([method, BASE + path])
    expect(JSON.parse(config.data as string)).toEqual(body)
  })

  it("xem một món, xóa món, ảnh có đăng nhập", async () => {
    expect(await api.getMerchantDish(31)).toEqual(dish(31))
    expect([config.method, config.url]).toEqual(["get", `${BASE}/31`])
    await api.deleteDish(31)
    expect([config.method, config.url]).toEqual(["delete", `${BASE}/31`])
    await api.getMerchantDishImage(31)
    expect([config.method, config.url, config.responseType]).toEqual(["get", `${BASE}/31/image`, "blob"])
  })
})
