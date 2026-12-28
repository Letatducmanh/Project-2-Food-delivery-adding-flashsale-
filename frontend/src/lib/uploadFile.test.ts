import { describe, expect, it } from "vitest"
import { DOCUMENT_UPLOAD, formatFileSize, IMAGE_UPLOAD, uploadFileError } from "@/lib/uploadFile"

describe("uploadFileError", () => {
  it.each([
    [DOCUMENT_UPLOAD, "application/pdf", 1, undefined],
    [DOCUMENT_UPLOAD, "image/jpeg", 10_485_760, undefined],
    [DOCUMENT_UPLOAD, "image/png", 10_485_761, "Tệp quá lớn. Chọn tệp tối đa 10 MB."],
    [DOCUMENT_UPLOAD, "application/pdf", 0, "Tệp trống. Chọn tệp khác."],
    [DOCUMENT_UPLOAD, "application/msword", 100, "Chỉ nhận tệp PDF, JPEG hoặc PNG."],
    [DOCUMENT_UPLOAD, "", 100, "Chỉ nhận tệp PDF, JPEG hoặc PNG."],
    [IMAGE_UPLOAD, "image/png", 5_242_880, undefined],
    [IMAGE_UPLOAD, "image/png", 5_242_881, "Ảnh quá lớn. Chọn ảnh tối đa 5 MB."],
    [IMAGE_UPLOAD, "image/jpeg", 0, "Tệp ảnh trống. Chọn ảnh khác."],
    [IMAGE_UPLOAD, "application/pdf", 100, "Chỉ nhận ảnh JPEG hoặc PNG."],
  ])("ca %#: %o", (rule, type, size, message) => {
    expect(uploadFileError(rule, { type, size })).toBe(message)
  })
})

describe("formatFileSize", () => {
  it.each([
    [1, "1 KB"],
    [1024, "1 KB"],
    [1025, "2 KB"],
    [348_160, "340 KB"],
    [1_048_575, "1 MB"],
    [1_048_576, "1 MB"],
    [1_258_291, "1,2 MB"],
    [10_485_760, "10 MB"],
  ])("%i byte → %s", (bytes, text) => {
    expect(formatFileSize(bytes)).toBe(text)
  })
})
