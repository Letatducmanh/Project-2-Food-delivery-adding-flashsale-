import { expect, it } from "vitest"
import type { ReviewTask } from "@/features/admin-restaurants/reviewRules"
import { describeTask, doneText } from "@/features/admin-restaurants/reviewText"
import { documentView } from "@/features/merchant-restaurant/testData"

const base = { restaurantId: 7, restaurantName: "Bún Bò Cô Ba" }
const document = documentView(12, { docType: "FOOD_SAFETY_CERTIFICATE", fileName: "attp.pdf", status: "PENDING" })

it.each<[ReviewTask, string, string, string, string]>([
  [
    { ...base, kind: "approve-profile" },
    "Duyệt hồ sơ Bún Bò Cô Ba?",
    "Khách sẽ thấy quán này. Quán nhận đơn được sau khi chủ quán bật nhận đơn. Không thể hoàn tác.",
    "Duyệt hồ sơ",
    "Đã duyệt hồ sơ Bún Bò Cô Ba.",
  ],
  [
    { ...base, kind: "reject-profile" },
    "Từ chối hồ sơ Bún Bò Cô Ba?",
    "Chủ quán thấy lý do này, sửa hồ sơ rồi gửi duyệt lại.",
    "Từ chối hồ sơ",
    "Đã từ chối hồ sơ Bún Bò Cô Ba.",
  ],
  [
    { ...base, kind: "reject-document", document },
    "Từ chối giấy này?",
    "Giấy chứng nhận an toàn thực phẩm: attp.pdf. Chủ quán thấy lý do này.",
    "Từ chối giấy",
    "Đã từ chối giấy chứng nhận an toàn thực phẩm.",
  ],
  [
    { ...base, kind: "approve-document", document },
    "Duyệt giấy mới?",
    "Giấy chứng nhận an toàn thực phẩm: attp.pdf. Giấy cũ cùng loại hết hiệu lực ngay. Không thể hoàn tác.",
    "Duyệt giấy",
    "Đã duyệt giấy chứng nhận an toàn thực phẩm.",
  ],
])("câu của hộp thoại và câu báo (%#)", (task, title, description, confirmLabel, done) => {
  expect(describeTask(task)).toEqual({ title, description, confirmLabel })
  expect(doneText(task)).toBe(done)
})
