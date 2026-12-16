import { describe, expect, it } from "vitest"
import { getStatusInfo, STATUS_DOMAIN_TITLES, STATUS_MAP } from "@/lib/status"

describe("getStatusInfo – hoàn tiền (refunds.status, 012)", () => {
  it("PENDING: Đang hoàn tiền, tông info-light", () => {
    expect(getStatusInfo("refund", "PENDING")).toEqual({ label: "Đang hoàn tiền", tone: "info-light" })
  })

  it("SUCCESS: Đã hoàn tiền, tông info-light", () => {
    expect(getStatusInfo("refund", "SUCCESS")).toEqual({ label: "Đã hoàn tiền", tone: "info-light" })
  })

  it("FAILED: Chưa hoàn được, tông danger", () => {
    expect(getStatusInfo("refund", "FAILED")).toEqual({ label: "Chưa hoàn được", tone: "danger" })
  })

  it("giá trị lạ: tông trung tính, hiển thị nguyên chuỗi", () => {
    expect(getStatusInfo("refund", "SOMETHING_NEW")).toEqual({ label: "SOMETHING_NEW", tone: "neutral" })
  })

  it("domain refund có đúng ba nhãn và có tên nhóm cho trang dev", () => {
    expect(Object.keys(STATUS_MAP.refund)).toEqual(["PENDING", "SUCCESS", "FAILED"])
    expect(STATUS_DOMAIN_TITLES.refund).toContain("refunds.status")
  })

  it("không đổi nhãn có sẵn: payment.REFUNDED vẫn là Đã hoàn tiền", () => {
    expect(getStatusInfo("payment", "REFUNDED").label).toBe("Đã hoàn tiền")
  })
})
