import { IMAGE_UPLOAD, uploadFileError } from "@/lib/uploadFile"

/** Kiểm nhanh ngay khi chọn (specs/005-thuc-don/contracts/dish-image.md mục 1). */
export function dishImageFileError(file: Pick<File, "type" | "size">): string | undefined {
  return uploadFileError(IMAGE_UPLOAD, file)
}
