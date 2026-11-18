import type { MockDish } from "./types"

// Món mẫu: tên tiếng Việt thật, giá bội số của 1.000₫ trong 15.000₫–150.000₫.
// Có món tên rất dài, món hết, món đang giảm giá, mô tả dài.
export const mockDishes: MockDish[] = [
  {
    id: "d1",
    restaurantId: "r1",
    name: "Bún bò Huế giò heo",
    description: "Nước dùng hầm xương, sả ớt, giò heo mềm, chả cua.",
    price: 55000,
  },
  {
    id: "d2",
    restaurantId: "r1",
    name: "Bún bò Huế đặc biệt tô lớn thêm chả cua, huyết, giò heo, bắp bò và nạm gân",
    description:
      "Tô lớn đủ topping, ăn kèm rau sống, chanh, ớt sa tế tự pha theo khẩu vị. Dành cho người ăn nhiều hoặc ăn chung hai người.",
    price: 89000,
  },
  {
    id: "d3",
    restaurantId: "r2",
    name: "Cơm tấm sườn bì chả",
    description: "Sườn nướng than, bì, chả trứng, mỡ hành, nước mắm chua ngọt.",
    price: 49000,
    originalPrice: 65000,
  },
  {
    id: "d4",
    restaurantId: "r2",
    name: "Cơm tấm sườn cọng",
    description: "Sườn cọng dày nướng mật ong, dưa leo, cà chua.",
    price: 58000,
    soldOut: true,
  },
  {
    id: "d5",
    restaurantId: "r3",
    name: "Trà sữa trân châu đường đen",
    description: "Trà đen ủ lạnh, sữa tươi, trân châu nấu đường đen.",
    price: 38000,
  },
  {
    id: "d6",
    restaurantId: "r4",
    name: "Bánh mì thịt nguội",
    description: "Pate gan, thịt nguội, đồ chua, ớt.",
    price: 25000,
  },
  {
    id: "d7",
    restaurantId: "r5",
    name: "Lẩu thái hải sản (2 người)",
    description: "Tôm, mực, nghêu, nấm, rau; nước lẩu chua cay.",
    price: 129000,
    originalPrice: 169000,
  },
  {
    id: "d8",
    restaurantId: "r6",
    name: "Chè thập cẩm",
    description: "Đậu xanh, đậu đỏ, thạch, nước cốt dừa.",
    price: 22000,
  },
]
