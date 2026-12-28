/** 5 MB như máy chủ (specs/005-thuc-don/contracts/dish-image.md mục 1). */
const MAX_BYTES = 5 * 1024 * 1024

/** Giá trị `accept` của ô chọn tệp. */
export const DISH_IMAGE_TYPES = "image/jpeg,image/png"

/** Kiểm nhanh ngay khi chọn; máy chủ vẫn kiểm theo nội dung thật. */
export function dishImageFileError({ type, size }: Pick<File, "type" | "size">): string | undefined {
  if (!DISH_IMAGE_TYPES.split(",").includes(type)) return "Chỉ nhận ảnh JPEG hoặc PNG."
  if (size === 0) return "Tệp ảnh trống. Chọn ảnh khác."
  return size > MAX_BYTES ? "Ảnh quá lớn. Chọn ảnh tối đa 5 MB." : undefined
}
