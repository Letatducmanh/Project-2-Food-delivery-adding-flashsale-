import { describe, expect, it } from "vitest"
import type { CuisineType } from "@/features/restaurants/api/types"
import {
  CUISINE_PENDING,
  applyHomeChange,
  applySearchChange,
  isValidKeyword,
  keywordLength,
  normalizeKeyword,
  parseHomeParams,
  parsePriceInput,
  parseSearchParams,
  resolveCuisine,
  toApiPage,
  toHomeSearch,
  toSearchSearch,
  type HomeParams,
  type SearchParams,
} from "@/features/restaurants/searchParams"

const sp = (query: string) => new URLSearchParams(query)

const DEFAULT_SEARCH: SearchParams = {
  q: null,
  cuisine: null,
  minPrice: null,
  maxPrice: null,
  tab: "quan",
  page: 1,
}

describe("normalizeKeyword", () => {
  it("bỏ U+0000, gộp khoảng trắng, cắt hai đầu", () => {
    expect(normalizeKeyword("  phở\u0000   bò \t tái\n ")).toBe("phở bò tái")
  })

  it("chuẩn hóa NFC (chữ tổ hợp thành chữ dựng sẵn)", () => {
    const decomposed = "phở" // "phở" viết bằng dấu tổ hợp
    expect(normalizeKeyword(decomposed)).toBe("phở")
    expect(normalizeKeyword(decomposed)).toBe("phở".normalize("NFC"))
  })

  it("chuỗi chỉ có khoảng trắng → rỗng", () => {
    expect(normalizeKeyword("   \u0000  ")).toBe("")
  })
})

describe("keywordLength và isValidKeyword", () => {
  it("đếm theo điểm mã, không theo đơn vị UTF-16", () => {
    expect("🍜".length).toBe(2)
    expect(keywordLength("🍜")).toBe(1)
  })

  it("dưới 2 ký tự sau chuẩn hóa → không hợp lệ", () => {
    expect(isValidKeyword("")).toBe(false)
    expect(isValidKeyword("  a  ")).toBe(false)
    expect(isValidKeyword("🍜")).toBe(false)
  })

  it("2 và 150 ký tự → hợp lệ; 151 → không", () => {
    expect(isValidKeyword("ab")).toBe(true)
    expect(isValidKeyword("a".repeat(150))).toBe(true)
    expect(isValidKeyword("a".repeat(151))).toBe(false)
  })

  it("150 biểu tượng (300 đơn vị UTF-16) vẫn hợp lệ vì đếm theo điểm mã", () => {
    expect(isValidKeyword("🍜".repeat(150))).toBe(true)
    expect(isValidKeyword("🍜".repeat(151))).toBe(false)
  })

  it("khoảng trắng thừa không tính vào độ dài", () => {
    expect(isValidKeyword(`  ${"a".repeat(150)}   `)).toBe(true)
  })
})

describe("parseHomeParams / toHomeSearch", () => {
  it("vắng tham số → mặc định", () => {
    expect(parseHomeParams(sp(""))).toEqual({ cuisine: null, page: 1 })
  })

  it("đọc loai và trang", () => {
    expect(parseHomeParams(sp("loai=com&trang=3"))).toEqual({ cuisine: "com", page: 3 })
  })

  it.each(["0", "-1", "abc", "1.5", "", "1e3", "9999999999"])("trang sai %j → 1", (value) => {
    expect(parseHomeParams(sp(`trang=${value}`)).page).toBe(1)
  })

  it("loai rỗng hoặc toàn khoảng trắng → null", () => {
    expect(parseHomeParams(sp("loai=")).cuisine).toBeNull()
    expect(parseHomeParams(sp("loai=%20%20")).cuisine).toBeNull()
  })

  it("bỏ tham số bằng mặc định khi ghi", () => {
    expect(toHomeSearch({ cuisine: null, page: 1 }).toString()).toBe("")
    expect(toHomeSearch({ cuisine: "com", page: 1 }).toString()).toBe("loai=com")
    expect(toHomeSearch({ cuisine: null, page: 2 }).toString()).toBe("trang=2")
  })

  it.each<HomeParams>([
    { cuisine: null, page: 1 },
    { cuisine: "bun-pho-mien", page: 1 },
    { cuisine: "com", page: 7 },
  ])("khứ hồi parse(to(x)) = x: %j", (params) => {
    expect(parseHomeParams(toHomeSearch(params))).toEqual(params)
  })

  it("đổi loại hình thì bỏ trang", () => {
    expect(applyHomeChange({ cuisine: "com", page: 4 }, { cuisine: "ca-phe" })).toEqual({ cuisine: "ca-phe", page: 1 })
  })

  it("đổi trang giữ loại hình", () => {
    expect(applyHomeChange({ cuisine: "com", page: 4 }, { page: 2 })).toEqual({ cuisine: "com", page: 2 })
  })
})

describe("parseSearchParams / toSearchSearch", () => {
  it("vắng tham số → mặc định", () => {
    expect(parseSearchParams(sp(""))).toEqual(DEFAULT_SEARCH)
  })

  it("đọc đủ tham số", () => {
    expect(parseSearchParams(sp("q=ph%E1%BB%9F&loai=bun-pho-mien&gia-tu=30000&gia-den=60000&tab=mon&trang=2"))).toEqual({
      q: "phở",
      cuisine: "bun-pho-mien",
      minPrice: 30000,
      maxPrice: 60000,
      tab: "mon",
      page: 2,
    })
  })

  it("q được chuẩn hóa; q không hợp lệ → null", () => {
    expect(parseSearchParams(sp("q=%20%20ph%E1%BB%9F%20%20b%C3%B2%20")).q).toBe("phở bò")
    expect(parseSearchParams(sp("q=a")).q).toBeNull()
    expect(parseSearchParams(sp(`q=${"a".repeat(151)}`)).q).toBeNull()
  })

  it.each(["-1", "abc", "1.5", "", "1e5", "1234567890123456789"])("giá sai %j → null", (value) => {
    const parsed = parseSearchParams(sp(`gia-tu=${value}&gia-den=${value}`))
    expect(parsed.minPrice).toBeNull()
    expect(parsed.maxPrice).toBeNull()
  })

  it("giá 0 hợp lệ", () => {
    expect(parseSearchParams(sp("gia-tu=0")).minPrice).toBe(0)
  })

  it("gia-den < gia-tu → bỏ cả hai", () => {
    const parsed = parseSearchParams(sp("gia-tu=50000&gia-den=20000"))
    expect(parsed.minPrice).toBeNull()
    expect(parsed.maxPrice).toBeNull()
  })

  it("gia-den = gia-tu hợp lệ", () => {
    const parsed = parseSearchParams(sp("gia-tu=50000&gia-den=50000"))
    expect(parsed).toMatchObject({ minPrice: 50000, maxPrice: 50000 })
  })

  it.each(["", "QUAN", "khac"])("tab sai %j → quan", (value) => {
    expect(parseSearchParams(sp(`tab=${value}`)).tab).toBe("quan")
  })

  it("bỏ tham số bằng mặc định khi ghi", () => {
    expect(toSearchSearch(DEFAULT_SEARCH).toString()).toBe("")
    expect(toSearchSearch({ ...DEFAULT_SEARCH, q: "phở", tab: "quan", page: 1 }).get("tab")).toBeNull()
    expect(toSearchSearch({ ...DEFAULT_SEARCH, q: "phở", tab: "quan", page: 1 }).get("trang")).toBeNull()
    expect(toSearchSearch({ ...DEFAULT_SEARCH, q: "phở", tab: "mon", page: 3 }).toString()).toBe(
      "q=ph%E1%BB%9F&tab=mon&trang=3"
    )
  })

  it.each<SearchParams>([
    DEFAULT_SEARCH,
    { q: "phở bò", cuisine: null, minPrice: null, maxPrice: null, tab: "quan", page: 1 },
    { q: "cơm", cuisine: "com", minPrice: 0, maxPrice: 45000, tab: "mon", page: 4 },
    { q: "trà sữa", cuisine: null, minPrice: 20000, maxPrice: null, tab: "quan", page: 2 },
    { q: null, cuisine: null, minPrice: null, maxPrice: 100000, tab: "mon", page: 1 },
  ])("khứ hồi parse(to(x)) = x: %j", (params) => {
    expect(parseSearchParams(toSearchSearch(params))).toEqual(params)
  })

  it("đổi bộ lọc thì bỏ trang", () => {
    const prev: SearchParams = { ...DEFAULT_SEARCH, q: "phở", page: 5 }
    expect(applySearchChange(prev, { minPrice: 10000 })).toEqual({ ...prev, minPrice: 10000, page: 1 })
    expect(applySearchChange(prev, { cuisine: "com" })).toEqual({ ...prev, cuisine: "com", page: 1 })
  })

  it("đổi tab thì bỏ trang", () => {
    const prev: SearchParams = { ...DEFAULT_SEARCH, q: "phở", page: 5 }
    expect(applySearchChange(prev, { tab: "mon" })).toEqual({ ...prev, tab: "mon", page: 1 })
  })

  it("đổi trang giữ bộ lọc và tab", () => {
    const prev: SearchParams = { ...DEFAULT_SEARCH, q: "phở", tab: "mon", page: 1 }
    expect(applySearchChange(prev, { page: 3 })).toEqual({ ...prev, page: 3 })
  })
})

describe("toApiPage", () => {
  it("trang trên URL tính từ 1, API tính từ 0", () => {
    expect(toApiPage(1)).toBe(0)
    expect(toApiPage(4)).toBe(3)
  })
})

describe("parsePriceInput", () => {
  it("ô trống → null (không lọc)", () => {
    expect(parsePriceInput("")).toEqual({ ok: true, value: null })
    expect(parsePriceInput("   ")).toEqual({ ok: true, value: null })
  })

  it("số nguyên từ 0 → giá trị", () => {
    expect(parsePriceInput("0")).toEqual({ ok: true, value: 0 })
    expect(parsePriceInput(" 45000 ")).toEqual({ ok: true, value: 45000 })
  })

  it.each(["-1", "1.5", "abc", "1e3", "45.000", "12a"])("không phải số nguyên từ 0 %j → lỗi", (value) => {
    expect(parsePriceInput(value).ok).toBe(false)
  })

  it("quá 18 chữ số → lỗi", () => {
    expect(parsePriceInput("1".repeat(19)).ok).toBe(false)
  })
})

describe("resolveCuisine", () => {
  const types: CuisineType[] = [
    { id: 1, name: "Cơm", slug: "com", displayOrder: 1 },
    { id: 2, name: "Bún, phở, miến", slug: "bun-pho-mien", displayOrder: 2 },
  ]

  it("loai khớp slug → slug", () => {
    expect(resolveCuisine("bun-pho-mien", types)).toBe("bun-pho-mien")
  })

  it("loai lạ → null (bỏ qua về tất cả)", () => {
    expect(resolveCuisine("khong-co", types)).toBeNull()
  })

  it("danh sách chưa tải → chờ", () => {
    expect(resolveCuisine("com", undefined)).toBe(CUISINE_PENDING)
  })

  it("không có loai → null ngay, không cần chờ danh sách", () => {
    expect(resolveCuisine(null, undefined)).toBeNull()
    expect(resolveCuisine(null, types)).toBeNull()
  })
})
