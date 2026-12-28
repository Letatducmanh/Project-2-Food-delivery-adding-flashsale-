import { expect, it } from "vitest"
import { previewKind, safeBlob } from "@/features/admin-restaurants/filePreview"

it.each([
  ["application/pdf", "pdf"],
  ["image/jpeg", "image"],
  ["image/png", "image"],
  ["image/svg+xml", null],
  ["text/html", null],
  ["application/pdf; charset=utf-8", null],
  ["", null],
])("%s → %s", (contentType, kind) => {
  expect(previewKind(contentType)).toBe(kind)
})

it("kiểu của blob theo giấy, không theo phản hồi; kiểu lạ thì thành tệp nhị phân", async () => {
  const raw = new Blob(["<script>"], { type: "text/html" })
  expect(safeBlob(raw, "application/pdf").type).toBe("application/pdf")
  expect(safeBlob(raw, "text/html").type).toBe("application/octet-stream")
  expect(safeBlob(raw, "image/png").size).toBe(raw.size)
})
