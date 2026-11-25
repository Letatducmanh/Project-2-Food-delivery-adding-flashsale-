import type { MockRestaurant } from "./types"

// Tên quán tự đặt, không dùng thương hiệu có thật. Phủ các trường hợp biên của mục 11.1:
// tên rất dài, quán tạm ngưng, chưa có đánh giá, 1 và 2 loại hình, phí giao 0₫ và 25.000₫, điểm 3,8–4,9.
export const mockRestaurants: MockRestaurant[] = [
  {
    id: "r1",
    name: "Bún Bò Cô Hạnh",
    categories: ["Bún, phở"],
    rating: { score: 4.7, count: 326 },
    deliveryFee: 15000,
    open: true,
  },
  {
    id: "r2",
    name: "Cơm Tấm Sườn Nướng Than Hồng Đặc Biệt Chị Bảy Sài Gòn Chi Nhánh Võ Văn Tần",
    categories: ["Cơm", "Món Việt"],
    rating: { score: 4.5, count: 1240 },
    deliveryFee: 0,
    open: true,
  },
  {
    id: "r3",
    name: "Trà Sữa Mây Chiều",
    categories: ["Trà sữa", "Đồ uống"],
    rating: { score: 4.2, count: 87 },
    deliveryFee: 25000,
    open: false,
  },
  {
    id: "r4",
    name: "Bánh Mì Hẻm 24",
    categories: ["Bánh mì"],
    rating: null,
    deliveryFee: 12000,
    open: true,
  },
  {
    id: "r5",
    name: "Lẩu Nướng Hoa Sen",
    categories: ["Lẩu, nướng"],
    rating: { score: 3.8, count: 41 },
    deliveryFee: 25000,
    open: true,
  },
  {
    id: "r6",
    name: "Chè Dì Ba",
    categories: ["Tráng miệng", "Đồ uống"],
    rating: { score: 4.9, count: 512 },
    deliveryFee: 10000,
    open: true,
  },
]
