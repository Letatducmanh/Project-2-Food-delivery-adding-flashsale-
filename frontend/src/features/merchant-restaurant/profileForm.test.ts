import { describe, expect, it } from "vitest"
import {
  descriptionError,
  descriptionLength,
  hasInfoChanges,
  infoOf,
  infoSchema,
  infoValues,
  submitSchema,
  toDescription,
  toggleCuisine,
  toInfoBody,
  versionToSend,
  type SubmitValues,
} from "@/features/merchant-restaurant/profileForm"
import { restaurantView } from "@/features/merchant-restaurant/testData"

const cuisine = (id: number, position: number) => ({ id, name: `Loại ${id}`, slug: `loai-${id}`, icon: "x", position })
const file = new File(["giấy"], "giay.pdf", { type: "application/pdf" })
const VALID: SubmitValues = {
  name: "Cơm Niêu",
  phone: "0901234567",
  street: "12 Nguyễn Trãi",
  ward: "Phường Bến Thành",
  province: "TP. Hồ Chí Minh",
  deliveryFee: "15.000",
  cuisineIds: [5, 2],
  businessLicense: file,
  foodSafetyCertificate: file,
}

const errorsOf = (values: Partial<SubmitValues>) => {
  const result = submitSchema.safeParse({ ...VALID, ...values })
  return result.success ? {} : Object.fromEntries(result.error.issues.map((issue) => [issue.path.join("."), issue.message]))
}

describe("khai hồ sơ: lỗi tại chỗ", () => {
  it("đủ và đúng: không lỗi", () => {
    expect(errorsOf({})).toEqual({})
  })

  it("để trống tất cả: mỗi ô một lỗi", () => {
    expect(
      errorsOf({ name: " ", phone: "", street: "", ward: "", province: "", deliveryFee: "", cuisineIds: [], businessLicense: null, foodSafetyCertificate: null })
    ).toEqual({
      name: "Nhập tên quán",
      phone: "Nhập số điện thoại",
      street: "Nhập địa chỉ",
      ward: "Nhập phường / xã",
      province: "Nhập tỉnh / thành phố",
      deliveryFee: "Nhập phí giao. Miễn phí thì nhập 0.",
      cuisineIds: "Chọn 1 hoặc 2 loại hình",
      businessLicense: "Chọn giấy phép kinh doanh",
      foodSafetyCertificate: "Chọn giấy chứng nhận an toàn thực phẩm",
    })
  })

  it.each([
    ["name", "🍜".repeat(150), undefined],
    ["name", "a".repeat(151), "Tên quán tối đa 150 ký tự"],
    ["street", "a".repeat(255), undefined],
    ["street", "a".repeat(256), "Địa chỉ tối đa 255 ký tự"],
    ["ward", "a".repeat(101), "Phường / xã tối đa 100 ký tự"],
    ["province", "a".repeat(101), "Tỉnh / thành phố tối đa 100 ký tự"],
    ["phone", "090 123.4567", undefined],
    ["phone", "+84901234567", "Số điện thoại phải gồm 0 và 9 chữ số"],
    ["deliveryFee", "0", undefined],
    ["deliveryFee", "1.000.000", undefined],
    ["deliveryFee", "1.000.001", "Phí giao tối đa 1.000.000₫"],
    ["deliveryFee", "9999999999", "Phí giao tối đa 1.000.000₫"],
    ["deliveryFee", "15,5", "Nhập số nguyên, ví dụ 39.000"],
    ["deliveryFee", "-1", "Nhập số nguyên, ví dụ 39.000"],
  ])("%s = %s", (field, value, message) => {
    expect(errorsOf({ [field]: value })).toEqual(message ? { [field]: message } : {})
  })

  it("sửa thông tin: không đòi giấy tờ", () => {
    expect(infoSchema.safeParse(infoValues(restaurantView({ cuisines: [cuisine(5, 1)] }))).success).toBe(true)
  })
})

describe("chọn loại hình", () => {
  it.each([
    [[], 5, [5]],
    [[5], 2, [5, 2]],
    [[5, 2], 5, [2]],
    [[5, 2], 2, [5]],
    [[5, 2], 9, [5, 2]],
  ])("%j, bấm %i → %j", (ids, id, expected) => {
    expect(toggleCuisine(ids, id)).toEqual(expected)
  })
})

describe("thân gửi đi và so thay đổi", () => {
  const restaurant = restaurantView({ cuisines: [cuisine(2, 2), cuisine(5, 1)] })

  it("chuẩn hóa: bỏ khoảng trắng hai đầu, số điện thoại, tiền thành số", () => {
    expect(toInfoBody({ ...VALID, name: " Cơm Niêu ", phone: "090 123.4567" })).toEqual({
      name: "Cơm Niêu",
      phone: "0901234567",
      street: "12 Nguyễn Trãi",
      ward: "Phường Bến Thành",
      province: "TP. Hồ Chí Minh",
      deliveryFee: 15000,
      cuisineIds: [5, 2],
    })
  })

  it("nạp vào biểu mẫu: tiền có dấu chấm, loại chính trước", () => {
    expect(infoValues(restaurant)).toMatchObject({ deliveryFee: "15.000", cuisineIds: [5, 2] })
    expect(infoOf(restaurant).cuisineIds).toEqual([5, 2])
  })

  it.each([
    [{}, false],
    [{ name: "Cơm Niêu Hương Sen " }, false],
    [{ phone: "090 000 0000" }, false],
    [{ deliveryFee: "15000" }, false],
    [{ name: "Cơm" }, true],
    [{ deliveryFee: "" }, true],
    [{ deliveryFee: "0" }, true],
    [{ cuisineIds: [2, 5] }, true],
  ])("%j: có thay đổi = %s", (change, expected) => {
    expect(hasInfoChanges({ ...infoValues(restaurant), ...change }, restaurant)).toBe(expected)
  })
})

describe("versionToSend", () => {
  const opened = restaurantView({ version: 3 })

  it("phần đang sửa còn nguyên (chỉ gạt công tắc, đổi logo): version mới nhất", () => {
    const latest = restaurantView({ version: 5, operatingStatus: "PAUSED", hasLogo: true, description: "Mới" })
    expect(versionToSend(opened, latest, infoOf)).toBe(5)
  })

  it("phần đang sửa đã đổi ở nơi khác: version lúc mở, để máy chủ báo lệch", () => {
    expect(versionToSend(opened, restaurantView({ version: 5, name: "Tên khác" }), infoOf)).toBe(3)
    expect(versionToSend(opened, restaurantView({ version: 5, cuisines: [cuisine(5, 1)] }), infoOf)).toBe(3)
    expect(versionToSend(opened, restaurantView({ version: 5, description: "Mới" }), (r) => r.description)).toBe(3)
  })

  it("bản đệm không còn: version lúc mở", () => {
    expect(versionToSend(opened, undefined, infoOf)).toBe(3)
    expect(versionToSend(opened, null, infoOf)).toBe(3)
  })
})

describe("mô tả quán", () => {
  it("xuống dòng tính một ký tự, đếm theo điểm mã, không tính khoảng trắng hai đầu", () => {
    expect(descriptionLength("a\r\nb\nc")).toBe(5)
    expect(descriptionLength(" 🍜🍜 \n")).toBe(2)
    expect(toDescription(" a\r\nb \n")).toBe("a\nb")
    expect(toDescription("  \n ")).toBe("")
  })

  it.each([
    ["", undefined],
    ["🍜".repeat(500), undefined],
    [`${"a".repeat(249)}\n${"a".repeat(250)}`, undefined],
    ["a".repeat(501), "Mô tả tối đa 500 ký tự"],
    ["a\tb", "Mô tả không được có ký tự tab."],
    ["\ta", "Mô tả không được có ký tự tab."],
  ])("ca %#", (text, message) => {
    expect(descriptionError(text)).toBe(message)
  })
})
