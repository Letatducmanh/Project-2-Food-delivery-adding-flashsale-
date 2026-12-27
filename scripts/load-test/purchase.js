// k6: nhiều khách giữ suất Flash Sale cùng một lúc, cư xử như người thật (gặp từ chối tạm thời thì chờ rồi thử lại).
// Do run.ps1 gọi. Biến môi trường: TOKENS_FILE, BASE_URL, ITEM_ID, QUANTITY, CUSTOMERS, BURST (số yêu cầu đầu cùng lúc), OUT_DIR.
//
// Mỗi khách in đúng một dòng JSON khi xong (console-output), không có token:
//   c mã khách, o kết quả cuối, f mili giây từ mốc bắn tới kết quả cuối, s độ trễ xuất phát so với mốc (mili giây),
//   a các lần thử: [lúc gửi, lúc nhận xong (mili giây từ mốc), độ trễ yêu cầu (mili giây), loại]
import http from 'k6/http';
import exec from 'k6/execution';
import { sleep } from 'k6';
import { SharedArray } from 'k6/data';

const CUSTOMERS = Number(__ENV.CUSTOMERS);
const BURST = Number(__ENV.BURST);
const LIMIT_MS = 60000;
const REQUEST_TIMEOUT_MS = 15000;
const LEAD_MS = 3000;
const URL = `${__ENV.BASE_URL}/api/flashsale-service/reservations`;
const BODY = JSON.stringify({
  itemId: Number(__ENV.ITEM_ID),
  quantity: Number(__ENV.QUANTITY),
  recipientName: 'Khách Tải Thử',
  recipientPhone: '0900000000',
  deliveryStreet: '1 Đường Thử Tải',
  deliveryWard: 'Phường Thử Tải',
  deliveryProvince: 'Hà Nội',
});

const tokens = new SharedArray('tokens', () => JSON.parse(open(__ENV.TOKENS_FILE)));

export const options = {
  scenarios: {
    buy: { executor: 'per-vu-iterations', vus: CUSTOMERS, iterations: 1, maxDuration: '90s', gracefulStop: '0s' },
  },
  // Mặc định k6 chỉ mở 6 yêu cầu song song tới một máy; lần C cần đủ 8
  batch: 20,
  batchPerHost: 20,
  summaryTrendStats: ['min', 'med', 'avg', 'p(95)', 'p(99)', 'max', 'count'],
};

// Mọi VU đã khởi tạo xong khi setup chạy; mốc bắn chung là 3 giây sau đó.
export function setup() {
  return { t0: Date.now() + LEAD_MS };
}

function classify(res) {
  if (res.status === 0) return `NETWORK_${res.error_code}`;
  if (res.status === 201) return '201';
  let code = '';
  try {
    code = JSON.parse(res.body).code || '';
  } catch (e) {
    code = '';
  }
  if (res.status === 429) return '429';
  if (res.status === 409 && (code === 'SOLD_OUT' || code === 'ALREADY_RESERVED')) return code;
  if (res.status === 503 && code === 'PURCHASE_BUSY') return code;
  return `${res.status}_${code || 'NO_CODE'}`;
}

const isRefusedCleanly = (kind) => kind === '429' || kind === 'PURCHASE_BUSY';
// 201, 409 và mọi 4xx khác 429 là kết quả cuối; 429, 5xx, hết giờ chờ, lỗi mạng thì thử lại
const isFinal = (kind) => kind === '201' || kind === 'SOLD_OUT' || kind === 'ALREADY_RESERVED' || /^4\d\d_/.test(kind);

function outcomeOf(kinds, unclear) {
  if (kinds.includes('201')) return 'BOUGHT';
  // Lần trước không rõ kết quả thì "đã giữ suất này" nghĩa là lần đó đã mua được
  if (kinds.includes('ALREADY_RESERVED')) return unclear ? 'BOUGHT' : 'ALREADY_RESERVED';
  return kinds.find(isFinal);
}

export default function (data) {
  const me = tokens[exec.vu.idInTest - 1];
  const wait = data.t0 - Date.now();
  if (wait > 0) sleep(wait / 1000);
  const since = () => Date.now() - data.t0;

  const attempts = [];
  const startedLate = since();
  let unclear = false;
  let outcome = null;
  let finalMs = null;

  while (outcome === null && since() < LIMIT_MS) {
    const size = attempts.length === 0 ? BURST : 1;
    const params = {
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${me.token}` },
      timeout: Math.max(1, Math.min(REQUEST_TIMEOUT_MS, LIMIT_MS - since())),
    };
    const sentAt = since();
    const responses = size === 1
      ? [http.post(URL, BODY, params)]
      : http.batch(Array.from({ length: size }, () => ['POST', URL, BODY, params]));
    const kinds = responses.map(classify);
    responses.forEach((res, i) => {
      const { blocked, connecting, duration } = res.timings;
      attempts.push([sentAt, Math.round(sentAt + blocked + connecting + duration), Math.round(duration * 10) / 10, kinds[i]]);
    });
    if (kinds.some((kind) => !isFinal(kind) && !isRefusedCleanly(kind))) unclear = true;
    if (kinds.some(isFinal)) {
      outcome = outcomeOf(kinds, unclear);
      finalMs = since();
    } else {
      sleep(0.3 + Math.random() * 0.7);
    }
  }
  console.log(JSON.stringify({ c: me.id, o: outcome || 'NO_RESULT', f: finalMs, s: startedLate, a: attempts }));
}

export function handleSummary(data) {
  return { [`${__ENV.OUT_DIR}/k6-summary.json`]: JSON.stringify(data, null, 1) };
}
