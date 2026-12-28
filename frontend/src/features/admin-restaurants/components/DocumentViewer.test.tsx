import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { DocumentView } from "@/features/merchant-restaurant/api/types"
import {
  DOCUMENTS,
  documentUrl,
  license,
  LIST,
  openRestaurant,
  renderAdmin,
  safety,
  startAdminSession,
  stopAdminSession,
} from "@/test/adminHarness"
import { advance, click, failure, liveObjectUrls, ok, wait } from "@/test/merchantHarness"
import type { Scenario } from "@/test/mockAdapter"

const FILE_URL = documentUrl(7, 79, "file")
const file = (respond: Scenario["respond"]) => (): Scenario[] => [{ method: "GET", url: FILE_URL, respond }]
const pdf = () => ok(new Blob(["%PDF-1.7"], { type: "text/html" }))
const restaurant = (overrides: Partial<DocumentView> = {}) => [openRestaurant(7, license(79, { fileName: "giấy phép (bản 2).pdf", ...overrides }))]
const viewer = () => within(screen.getByRole("dialog"))
const download = () => viewer().getByRole<HTMLButtonElement>("button", { name: "Tải xuống" })

let blobs: Blob[]
beforeEach(() => {
  startAdminSession()
  blobs = []
  const create = URL.createObjectURL
  URL.createObjectURL = (blob) => {
    blobs.push(blob as Blob)
    return create(blob)
  }
})
afterEach(() => {
  vi.restoreAllMocks()
  Reflect.deleteProperty(navigator, "pdfViewerEnabled")
  stopAdminSession()
})

/** Nút của giấy số 79, ở trang chi tiết hoặc ở danh sách "Giấy mới". */
async function open() {
  await click(screen.getByRole("button", { name: /^Xem tệp (.*bản 2|Giấy phép kinh doanh, Quán 7)/ }))
  await advance(20)
}

describe("xem tệp", () => {
  it.each([`${LIST}/7`, DOCUMENTS])("%s: PDF hiện trong khung có tên, kiểu đặt theo giấy chứ không theo phản hồi", async (entry) => {
    const { mock, requests } = await renderAdmin(entry, restaurant(), file(pdf))
    await open()
    const frame = viewer().getByTitle("Nội dung tệp giấy phép (bản 2).pdf")
    expect(frame.tagName).toBe("IFRAME")
    expect(frame.getAttribute("src")).toBe(`${liveObjectUrls()[0]}#navpanes=0&view=FitH`)
    expect(blobs.map((blob) => blob.type)).toEqual(["application/pdf"])
    expect(viewer().getByRole("heading").textContent).toBe("giấy phép (bản 2).pdf")
    expect(mock.calls.find((call) => call.url === FILE_URL)?.authorization).toBe("Bearer AT")
    expect(requests.filter(({ url }) => url === FILE_URL)).toHaveLength(1)
  })

  it.each(["image/jpeg", "image/png"])("%s hiện bằng thẻ ảnh; ảnh hỏng thì nói và vẫn tải xuống được", async (contentType) => {
    await renderAdmin(`${LIST}/7`, restaurant({ contentType }), file(pdf))
    await open()
    const image = viewer().getByRole("img", { name: "Giấy phép kinh doanh: giấy phép (bản 2).pdf" })
    expect(image.getAttribute("src")).toBe(liveObjectUrls()[0])
    fireEvent.error(image)
    expect(viewer().getByRole("alert").textContent).toBe("Không hiện được ảnh này. Hãy tải xuống để kiểm tra.")
    expect(download().disabled).toBe(false)
  })

  it("kiểu lạ: không hiện, chỉ cho tải xuống dưới dạng tệp nhị phân", async () => {
    await renderAdmin(`${LIST}/7`, restaurant({ contentType: "text/html" }), file(pdf))
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {})
    await open()
    expect(viewer().getByText("Không xem được kiểu tệp này trên trang. Hãy tải xuống để xem.")).toBeTruthy()
    expect(document.querySelector("iframe, [role=dialog] img")).toBeNull()
    await click(download())
    expect(blobs.at(-1)?.type).toBe("application/octet-stream")
  })

  it("trình duyệt không hiện được PDF: nói rõ, vẫn tải xuống được", async () => {
    Object.defineProperty(navigator, "pdfViewerEnabled", { value: false, configurable: true })
    await renderAdmin(`${LIST}/7`, restaurant(), file(pdf))
    await open()
    expect(viewer().getByText("Trình duyệt này không hiện được PDF. Hãy tải xuống để xem.")).toBeTruthy()
    expect(document.querySelector("iframe")).toBeNull()
    expect(download().disabled).toBe(false)
  })

  it("tải xuống đúng tên tệp gốc", async () => {
    await renderAdmin(`${LIST}/7`, restaurant(), file(pdf))
    const saved: string[] = []
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) {
      saved.push(this.download)
    })
    await open()
    await click(download())
    expect(saved).toEqual(["giấy phép (bản 2).pdf"])
  })
})

describe("đóng hộp", () => {
  it("thu hồi địa chỉ, con trỏ về nút 'Xem tệp'; mở lại thì tải lại, không giữ tệp trong bản đệm", async () => {
    const { mock, client } = await renderAdmin(`${LIST}/7`, restaurant(), file(pdf))
    await open()
    expect(liveObjectUrls()).toHaveLength(1)
    await click(viewer().getByRole("button", { name: "Đóng" }))
    await advance(20)
    expect(screen.queryByRole("dialog")).toBeNull()
    expect(liveObjectUrls()).toEqual([])
    expect(document.activeElement).toBe(screen.getByRole("button", { name: /^Xem tệp .*bản 2/ }))
    expect(client.getQueryCache().getAll().some((query) => query.state.data instanceof Blob)).toBe(false)
    await open()
    expect(mock.count("GET", FILE_URL)).toBe(2)
  })

  it("đóng lúc đang tải: hủy lượt tải, tải xong không mở lại, không tạo địa chỉ", async () => {
    const abort = vi.spyOn(AbortController.prototype, "abort")
    await renderAdmin(
      `${LIST}/7`,
      restaurant(),
      file(async () => {
        await wait(2_000)
        return pdf()
      })
    )
    await open()
    expect(viewer().getByText("Đang tải tệp…")).toBeTruthy()
    expect(download().disabled).toBe(true)
    abort.mockClear()
    await click(viewer().getByRole("button", { name: "Đóng" }))
    expect(abort).toHaveBeenCalledTimes(1)
    await advance(3_000)
    expect(screen.queryByRole("dialog")).toBeNull()
    expect(blobs).toEqual([])
  })

  it("rời trang lúc đang xem thì cũng thu hồi", async () => {
    const { router } = await renderAdmin(`${LIST}/7`, restaurant(), file(pdf))
    await open()
    await act(() => router.navigate(LIST))
    await advance(20)
    expect(liveObjectUrls()).toEqual([])
  })
})

describe("lỗi", () => {
  it("DOCUMENT_FILE_MISSING (thân lỗi là Blob): 'Không đọc được tệp này.', không có 'Thử lại'", async () => {
    const body = new Blob([JSON.stringify({ code: "DOCUMENT_FILE_MISSING", message: "x" })])
    await renderAdmin(`${LIST}/7`, restaurant(), file({ status: 500, data: body }))
    await open()
    await vi.waitFor(() => expect(viewer().getByRole("alert").textContent).toBe("Không đọc được tệp này."))
    expect(download().disabled).toBe(true)
  })

  it("mất mạng: 'Thử lại' tải lại được", async () => {
    await renderAdmin(`${LIST}/7`, restaurant(), file((_request, nth) => (nth === 1 ? { networkError: true } : pdf())))
    await open()
    expect(viewer().getByRole("alert").textContent).toContain("Không kết nối được tới hệ thống.")
    await click(viewer().getByRole("button", { name: "Thử lại" }))
    expect(viewer().getByTitle(/^Nội dung tệp/)).toBeTruthy()
  })

  it("404 DOCUMENT_NOT_FOUND", async () => {
    await renderAdmin(`${LIST}/7`, restaurant(), file(failure(404, "DOCUMENT_NOT_FOUND")))
    await open()
    expect(viewer().getByRole("alert").textContent).toBe("Không tìm thấy giấy này.")
  })
})

it("duyệt giấy đang gửi mà mở xem tệp: gửi xong không đóng hộp xem", async () => {
  const profile = openRestaurant(7, license(79, { fileName: "bản 2.pdf" }))
  Object.assign(profile, { approvalStatus: "PENDING", documents: [license(79, { fileName: "bản 2.pdf" }), safety(72)] })
  await renderAdmin(`${LIST}/7`, [profile], (serve) => [
    { method: "GET", url: FILE_URL, respond: pdf },
    {
      method: "POST",
      url: /approve$/,
      respond: async (request) => {
        await wait(1_000)
        return serve(request)
      },
    },
  ])
  await click(screen.getByRole("button", { name: /^Duyệt giấy Giấy phép/ }))
  await open()
  await advance(1_500)
  expect(viewer().getByTitle(/^Nội dung tệp/)).toBeTruthy()
  await click(viewer().getByRole("button", { name: "Đóng" }))
  await advance(20)
  expect(document.activeElement?.textContent).toBe("Đã duyệt giấy phép kinh doanh.")
})
