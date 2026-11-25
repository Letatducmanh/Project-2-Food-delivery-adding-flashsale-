import { act, render, screen } from "@testing-library/react"
import { StrictMode, useEffect } from "react"
import { BrowserRouter, useNavigate } from "react-router"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { useRegisteredNotice } from "@/features/auth/hooks/useRegisteredNotice"

type NavigateFn = ReturnType<typeof useNavigate>
let navigateRef: NavigateFn | null = null

function Probe() {
  const notice = useRegisteredNotice()
  const navigate = useNavigate()
  useEffect(() => {
    navigateRef = navigate
  }, [navigate])
  return (
    <div>
      <p data-testid="notice">{notice ? "có" : "không"}</p>
      <p data-testid="email">{notice?.email ?? ""}</p>
    </div>
  )
}

function mount(state: unknown, strict = true) {
  window.history.replaceState({ usr: state, key: "k0", idx: 0 }, "", "/dang-nhap")
  const tree = (
    <BrowserRouter>
      <Probe />
    </BrowserRouter>
  )
  return render(strict ? <StrictMode>{tree}</StrictMode> : tree)
}

// `usr` là null khi trạng thái điều hướng đã được xóa hết; coi như đối tượng rỗng để khẳng định "không còn khóa".
const usr = (): Record<string, unknown> =>
  (window.history.state as { usr?: Record<string, unknown> | null } | null)?.usr ?? {}

beforeEach(() => {
  navigateRef = null
})

afterEach(() => {
  window.history.replaceState(null, "", "/")
})

describe("useRegisteredNotice (đọc `registered` một lần rồi xóa; an toàn với StrictMode)", () => {
  it("trong <StrictMode>: thông báo và email vẫn hiện, rồi `registered` bị xóa khỏi history.state", async () => {
    mount({ registered: { email: "khach@example.com" } })
    // effect chạy hai lần dưới StrictMode; thông báo không được mất.
    expect(screen.getByTestId("notice").textContent).toBe("có")
    expect(screen.getByTestId("email").textContent).toBe("khach@example.com")
    await act(async () => {})
    expect(screen.getByTestId("notice").textContent).toBe("có")
    expect(screen.getByTestId("email").textContent).toBe("khach@example.com")
    expect(usr()).not.toHaveProperty("registered")
  })

  it("giữ `from` khi xóa `registered`", async () => {
    const from = { pathname: "/nha-hang/ho-so", search: "", hash: "" }
    mount({ registered: { email: "a@b.vn" }, from })
    await act(async () => {})
    expect(usr()).not.toHaveProperty("registered")
    expect(usr().from).toEqual(from)
    expect(screen.getByTestId("email").textContent).toBe("a@b.vn")
  })

  it("không dùng URL: email không xuất hiện ở đường dẫn", async () => {
    mount({ registered: { email: "khach@example.com" } })
    await act(async () => {})
    expect(window.location.pathname + window.location.search + window.location.hash).toBe("/dang-nhap")
  })

  it("tải lại (mount mới khi history.state đã xóa `registered`): không có thông báo", async () => {
    mount({ registered: { email: "khach@example.com" } })
    await act(async () => {})
    expect(usr()).not.toHaveProperty("registered")
    // Giả lập tải lại: dựng cây mới, history.state giữ nguyên như sau khi xóa.
    document.body.innerHTML = ""
    const second = render(
      <StrictMode>
        <BrowserRouter>
          <Probe />
        </BrowserRouter>
      </StrictMode>
    )
    expect(second.getAllByTestId("notice")[0]?.textContent).toBe("không")
    expect(second.getAllByTestId("email")[0]?.textContent).toBe("")
  })

  it("không có trạng thái điều hướng: không thông báo, không lỗi", async () => {
    mount(undefined)
    await act(async () => {})
    expect(screen.getByTestId("notice").textContent).toBe("không")
  })

  it("trạng thái `registered` hình dạng lạ bị bỏ qua", async () => {
    mount({ registered: { email: 123 } })
    await act(async () => {})
    expect(screen.getByTestId("notice").textContent).toBe("không")
    mount({ registered: "khach@example.com" })
    await act(async () => {})
    expect(screen.getAllByTestId("notice")[0]?.textContent).toBe("không")
  })

  it("đăng ký MỚI sau khi đã đọc không bị mất", async () => {
    mount({ registered: { email: "mot@example.com" } })
    await act(async () => {})
    expect(screen.getByTestId("email").textContent).toBe("mot@example.com")
    await act(async () => {
      navigateRef?.("/dang-nhap", { state: { registered: { email: "hai@example.com" } } })
    })
    expect(screen.getByTestId("email").textContent).toBe("hai@example.com")
    await act(async () => {})
    expect(usr()).not.toHaveProperty("registered")
    expect(screen.getByTestId("notice").textContent).toBe("có")
  })
})
