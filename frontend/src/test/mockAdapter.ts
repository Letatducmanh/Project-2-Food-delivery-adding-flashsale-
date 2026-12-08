import { AxiosError, AxiosHeaders, type AxiosAdapter, type AxiosResponse, type InternalAxiosRequestConfig } from "axios"

/**
 * Adapter Axios giả lập tự viết (P1: không dùng MSW).
 * Gắn vào instance: `http.defaults.adapter = mock.adapter`.
 */

export type Reply =
  | { status: number; data?: unknown }
  | { networkError: true }
  | { timeout: true }

export interface Scenario {
  method: string
  /** Chuỗi: khớp phần cuối của URL (ví dụ "/auth/login"). RegExp: khớp toàn URL. */
  url: string | RegExp
  /** Trả lời cố định hoặc tính theo yêu cầu và số lần đã gọi đúng kịch bản này (bắt đầu từ 1). */
  respond: Reply | ((request: RecordedRequest, nth: number) => Reply | Promise<Reply>)
  /** Trễ (ms) trước khi trả lời; dùng để dựng "nhiều yêu cầu cùng lúc". */
  delayMs?: number
}

export interface RecordedRequest {
  method: string
  url: string
  authorization: string | null
  /** Header `Idempotency-Key` (đặt hàng, D105); không có → `null`. */
  idempotencyKey: string | null
  /** Thân đã giải mã JSON (nếu có). */
  body: unknown
  /** Đã được đánh dấu thử lại sau làm mới (cờ `_retried`). */
  retried: boolean
}

export interface MockAdapter {
  adapter: AxiosAdapter
  /** Mọi yêu cầu đã gọi, theo thứ tự. */
  calls: RecordedRequest[]
  /** Đếm yêu cầu theo phương thức và phần cuối URL. */
  count(method: string, url: string): number
}

function matches(scenario: Scenario, method: string, url: string): boolean {
  if (scenario.method.toUpperCase() !== method) return false
  return typeof scenario.url === "string" ? url.endsWith(scenario.url) : scenario.url.test(url)
}

function parseBody(data: unknown): unknown {
  if (typeof data !== "string") return data
  try {
    return JSON.parse(data)
  } catch {
    return data
  }
}

function buildResponse(config: InternalAxiosRequestConfig, status: number, data: unknown): AxiosResponse {
  return { data, status, statusText: String(status), headers: {}, config, request: {} }
}

export function createMockAdapter(scenarios: Scenario[]): MockAdapter {
  const calls: RecordedRequest[] = []
  const used = new Map<Scenario, number>()

  const adapter: AxiosAdapter = async (config) => {
    const method = (config.method ?? "get").toUpperCase()
    const url = config.url ?? ""
    const headers = AxiosHeaders.from(config.headers as AxiosHeaders)
    const authorization = headers.get("Authorization")
    const idempotencyKey = headers.get("Idempotency-Key")
    const record: RecordedRequest = {
      method,
      url,
      authorization: typeof authorization === "string" ? authorization : null,
      idempotencyKey: typeof idempotencyKey === "string" ? idempotencyKey : null,
      body: parseBody(config.data),
      retried: Boolean((config as { _retried?: boolean })._retried),
    }
    calls.push(record)

    const scenario = scenarios.find((s) => matches(s, method, url))
    if (!scenario) {
      throw new Error(`Mock adapter: không có kịch bản cho ${method} ${url}`)
    }
    const nth = (used.get(scenario) ?? 0) + 1
    used.set(scenario, nth)

    if (scenario.delayMs) await new Promise((resolve) => setTimeout(resolve, scenario.delayMs))

    const reply = typeof scenario.respond === "function" ? await scenario.respond(record, nth) : scenario.respond

    if ("networkError" in reply) {
      throw new AxiosError("Network Error", AxiosError.ERR_NETWORK, config)
    }
    if ("timeout" in reply) {
      throw new AxiosError("timeout of 15000ms exceeded", AxiosError.ECONNABORTED, config)
    }
    const response = buildResponse(config, reply.status, reply.data)
    const valid = config.validateStatus ? config.validateStatus(reply.status) : reply.status >= 200 && reply.status < 300
    if (!valid) {
      throw new AxiosError(
        `Request failed with status code ${reply.status}`,
        reply.status >= 500 ? AxiosError.ERR_BAD_RESPONSE : AxiosError.ERR_BAD_REQUEST,
        config,
        response.request,
        response
      )
    }
    return response
  }

  return {
    adapter,
    calls,
    count: (method, url) =>
      calls.filter((c) => c.method === method.toUpperCase() && c.url.endsWith(url)).length,
  }
}
