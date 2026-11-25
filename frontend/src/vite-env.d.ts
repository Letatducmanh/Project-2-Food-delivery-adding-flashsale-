/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Địa chỉ API Gateway, ví dụ http://localhost:8080 (xem .env.example). */
  readonly VITE_API_BASE_URL?: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
