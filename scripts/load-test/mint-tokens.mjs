// Ký sẵn token khách cho load test Flash Sale: RS256, đúng năm claim của AccessTokenService (sub, roles, jti, iat, exp).
// Khóa bí mật chỉ được đọc tại chỗ; không in khóa hay token. Tệp ra phải nằm ngoài repo và do run.ps1 xóa.
//
//   node mint-tokens.mjs --key <jwt-private.pem> --from <mã khách đầu> --count <số khách> --ttl <giây> --out <tệp json>
import { createPrivateKey, randomUUID, sign } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { parseArgs } from 'node:util';

const { values } = parseArgs({
  options: {
    key: { type: 'string' }, from: { type: 'string' }, count: { type: 'string' },
    ttl: { type: 'string' }, out: { type: 'string' },
  },
});
const [from, count, ttl] = [values.from, values.count, values.ttl].map(Number);
if (!values.key || !values.out || ![from, count, ttl].every((n) => Number.isSafeInteger(n) && n > 0)) {
  console.error('Thiếu hoặc sai tham số: --key --from --count --ttl --out');
  process.exit(2);
}
if (from < 900000001) {
  console.error('Mã khách phải từ 900000001 để không trùng tài khoản thật');
  process.exit(2);
}

const key = createPrivateKey(readFileSync(values.key));
const encode = (value) => Buffer.from(JSON.stringify(value)).toString('base64url');
const header = encode({ alg: 'RS256' });
const iat = Math.floor(Date.now() / 1000);
const tokens = Array.from({ length: count }, (_, i) => {
  const id = from + i;
  const claims = { sub: String(id), roles: ['CUSTOMER'], jti: randomUUID(), iat, exp: iat + ttl };
  const unsigned = `${header}.${encode(claims)}`;
  return { id, token: `${unsigned}.${sign('RSA-SHA256', Buffer.from(unsigned), key).toString('base64url')}` };
});
writeFileSync(values.out, JSON.stringify(tokens), { mode: 0o600 });
console.log(`Đã ký ${count} token, hạn ${ttl} giây`);
