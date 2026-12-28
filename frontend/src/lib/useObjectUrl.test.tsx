import { renderHook } from "@testing-library/react"
import { StrictMode } from "react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { useObjectUrl } from "@/lib/useObjectUrl"

// jsdom không có createObjectURL.
let live: Set<string>
beforeEach(() => {
  live = new Set()
  let next = 0
  URL.createObjectURL = vi.fn(() => {
    const url = `blob:${++next}`
    live.add(url)
    return url
  })
  URL.revokeObjectURL = vi.fn((url: string) => void live.delete(url))
})
afterEach(() => {
  Reflect.deleteProperty(URL, "createObjectURL")
  Reflect.deleteProperty(URL, "revokeObjectURL")
})

describe.each([
  ["thường", undefined],
  ["StrictMode", StrictMode],
] as const)("useObjectUrl (%s)", (_name, wrapper) => {
  it("luôn đúng một địa chỉ còn sống, là địa chỉ đang trả; rời trang thì thu hồi hết", () => {
    const { result, rerender, unmount } = renderHook(({ blob }) => useObjectUrl(blob), {
      wrapper,
      initialProps: { blob: new Blob(["a"]) as Blob | null },
    })
    const first = result.current
    expect([...live]).toEqual([first])

    rerender({ blob: new Blob(["b"]) })
    expect(result.current).not.toBe(first)
    expect([...live]).toEqual([result.current])

    rerender({ blob: null })
    expect(result.current).toBeUndefined()
    expect(live.size).toBe(0)

    rerender({ blob: new Blob(["c"]) })
    unmount()
    expect(live.size).toBe(0)
  })
})
