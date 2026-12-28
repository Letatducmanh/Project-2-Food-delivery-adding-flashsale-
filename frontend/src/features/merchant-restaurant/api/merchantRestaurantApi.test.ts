import { AxiosHeaders, type InternalAxiosRequestConfig } from "axios"
import { beforeEach, describe, expect, it } from "vitest"
import * as api from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import { restaurantView } from "@/features/merchant-restaurant/testData"
import { http } from "@/lib/http"

const BASE = "/api/restaurant-service/restaurants/me"
let config: InternalAxiosRequestConfig

beforeEach(() => {
  http.defaults.adapter = (request) => {
    config = request
    return Promise.resolve({ data: restaurantView(), status: 200, statusText: "", headers: {}, config: request, request: {} })
  }
})

const parts = () => {
  expect(config.data).toBeInstanceOf(FormData)
  return [...(config.data as FormData).entries()]
}
const isJson = () => AxiosHeaders.from(config.headers).getContentType()?.toString().includes("application/json") ?? false

const INFO = {
  name: "Cơm Niêu",
  phone: "0901234567",
  street: "12 Nguyễn Trãi",
  ward: "Phường Bến Thành",
  province: "TP. Hồ Chí Minh",
  deliveryFee: 0,
  cuisineIds: [9, 2],
}

describe("merchantRestaurantApi", () => {
  const license = new File(["giấy 1"], "phep.pdf", { type: "application/pdf" })
  const certificate = new File(["giấy 2"], "attp.png", { type: "image/png" })

  it("nộp hồ sơ: multipart đủ phần, cuisineIds lặp lại đúng thứ tự, chờ tới 120 giây", async () => {
    await api.submitRestaurant({ ...INFO, businessLicense: license, foodSafetyCertificate: certificate })
    expect([config.method, config.url, config.timeout]).toEqual(["post", BASE, 120_000])
    expect(isJson()).toBe(false)
    expect(parts()).toEqual([
      ["name", "Cơm Niêu"],
      ["phone", "0901234567"],
      ["street", "12 Nguyễn Trãi"],
      ["ward", "Phường Bến Thành"],
      ["province", "TP. Hồ Chí Minh"],
      ["deliveryFee", "0"],
      ["cuisineIds", "9"],
      ["cuisineIds", "2"],
      ["businessLicense", license],
      ["foodSafetyCertificate", certificate],
    ])
  })

  it.each([
    ["sửa thông tin", () => api.updateRestaurant({ version: 4, ...INFO }), "put", "", { version: 4, ...INFO }],
    ["gửi lại", () => api.resubmitRestaurant(4), "post", "/resubmit", { version: 4 }],
    ["xóa mô tả: chuỗi rỗng có mặt", () => api.setDescription(4, ""), "put", "/description", { version: 4, description: "" }],
  ] as const)("%s", async (_name, call, method, path, body) => {
    expect(await call()).toEqual(restaurantView())
    expect([config.method, config.url]).toEqual([method, BASE + path])
    expect(JSON.parse(config.data as string)).toEqual(body)
  })

  it("nộp giấy: một phần file, chờ tới 60 giây, không trả gì để khỏi bị ghi nhầm vào hồ sơ", async () => {
    expect(await api.uploadDocument("FOOD_SAFETY_CERTIFICATE", certificate)).toBeUndefined()
    expect([config.method, config.url, config.timeout]).toEqual(["post", `${BASE}/documents/FOOD_SAFETY_CERTIFICATE`, 60_000])
    expect(isJson()).toBe(false)
    expect(parts()).toEqual([["file", certificate]])
  })

  it("tải giấy: blob, chờ tới 60 giây", async () => {
    await api.getDocumentFile(9)
    expect([config.method, config.url, config.responseType, config.timeout]).toEqual(["get", `${BASE}/documents/9/file`, "blob", 60_000])
  })

  it.each(["logo", "cover"] as const)("%s: đặt, xem, xóa", async (slot) => {
    await api.setRestaurantImage(slot, 4, certificate)
    expect([config.method, config.url, config.timeout]).toEqual(["put", `${BASE}/${slot}`, 60_000])
    expect(isJson()).toBe(false)
    expect(parts()).toEqual([
      ["version", "4"],
      ["image", certificate],
    ])
    await api.getRestaurantImage(slot)
    expect([config.method, config.url, config.responseType, config.timeout]).toEqual(["get", `${BASE}/${slot}`, "blob", 60_000])
    await api.deleteRestaurantImage(slot, 5)
    expect([config.method, config.url, config.params]).toEqual(["delete", `${BASE}/${slot}`, { version: 5 }])
  })
})
