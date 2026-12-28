import { afterEach, beforeEach, expect, it, vi } from "vitest"
import { saveBlob } from "@/lib/saveBlob"

beforeEach(() => {
  vi.useFakeTimers()
})
afterEach(() => {
  vi.restoreAllMocks()
  vi.useRealTimers()
  Reflect.deleteProperty(URL, "createObjectURL")
  Reflect.deleteProperty(URL, "revokeObjectURL")
})

it("lưu với đúng tên tệp, thu hồi địa chỉ, không để lại thẻ nào", () => {
  const blob = new Blob(["giấy"])
  const alive = new Set<string>()
  URL.createObjectURL = (source) => {
    expect(source).toBe(blob)
    alive.add("blob:gia/1")
    return "blob:gia/1"
  }
  URL.revokeObjectURL = (url) => void alive.delete(url)
  const saved: Array<{ href: string; download: string; alive: boolean }> = []
  vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) {
    saved.push({ href: this.href, download: this.download, alive: alive.has(this.href) })
  })
  saveBlob(blob, "giay phep (bản 2).pdf")
  expect(saved).toEqual([{ href: "blob:gia/1", download: "giay phep (bản 2).pdf", alive: true }])
  vi.runAllTimers()
  expect(alive.size).toBe(0)
  expect(document.querySelector("a")).toBeNull()
})
