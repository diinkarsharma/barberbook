// BarberBook load test: mixed traffic of slot lookups and hold+confirm across 50 barbers.
//
//   load/run.sh 1      (see that script; it seeds, resets and calls k6)
//
// Scenarios:
//   warmup  20 s at  50 iterations/s   lets the JVM's JIT compiler warm up; NOT counted in the results
//   steady 120 s at 100 iterations/s   the measured part
// Each iteration: GET slots for a random barber and day; 1 in 5 also POST a hold on one of the free slots
// and, if it was granted, POST confirm. Expected 409s (slot just taken) are not errors.

import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const PASSWORD = __ENV.LOAD_PASSWORD;
const CUSTOMERS = 200;
const DAYS_AHEAD = 30;
const HOLD_SHARE = 0.2;
// SMOKE=1: a few seconds at a low rate, only to check the script works. Never record smoke numbers.
const SMOKE = __ENV.SMOKE === '1';

// 409 = "slot taken" / "hold limit" under contention: a correct answer, not a failure.
http.setResponseCallback(http.expectedStatuses(200, 201, 409));

export const options = {
  setupTimeout: '180s',
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  scenarios: {
    warmup: {
      executor: 'constant-arrival-rate',
      rate: SMOKE ? 5 : 50, timeUnit: '1s', duration: SMOKE ? '3s' : '20s',
      preAllocatedVUs: SMOKE ? 5 : 50, maxVUs: 200,
    },
    steady: {
      executor: 'constant-arrival-rate',
      rate: SMOKE ? 10 : 100, timeUnit: '1s', duration: SMOKE ? '5s' : '120s', startTime: SMOKE ? '3s' : '20s',
      preAllocatedVUs: SMOKE ? 10 : 100, maxVUs: 200,
    },
  },
  // Thresholds here are generous on purpose: they exist so k6 prints these sub-metrics in its summary.
  thresholds: {
    'http_req_failed{scenario:steady}': ['rate<0.01'],
    'http_req_duration{scenario:steady}': ['p(95)<2000'],
    'http_req_duration{scenario:steady,name:slots}': ['p(95)<2000'],
    'http_req_duration{scenario:steady,name:hold}': ['p(95)<2000'],
    'http_req_duration{scenario:steady,name:confirm}': ['p(95)<2000'],
    'http_reqs{scenario:steady}': ['count>0'],
    'checks{scenario:steady}': ['rate>0.99'],
  },
};

export function setup() {
  if (!PASSWORD) {
    throw new Error('Set LOAD_PASSWORD (load/run.sh does this)');
  }
  const json = { headers: { 'Content-Type': 'application/json' } };

  // One token per load customer (logins use BCrypt on purpose, so they're done here, not in the measured part).
  const tokens = [];
  for (let i = 1; i <= CUSTOMERS; i++) {
    const email = `load-customer-${String(i).padStart(3, '0')}@load.local`;
    const res = http.post(`${BASE}/api/v1/auth/login`, JSON.stringify({ email, password: PASSWORD }), json);
    if (res.status !== 200) {
      throw new Error(`login failed for ${email}: ${res.status} ${res.body}`);
    }
    tokens.push(res.json('accessToken'));
  }

  const auth = { headers: { Authorization: `Bearer ${tokens[0]}` } };
  const targets = [];
  for (const shop of http.get(`${BASE}/api/v1/shops`, auth).json()) {
    if (!shop.name.startsWith('Load Shop')) continue;
    const serviceId = http.get(`${BASE}/api/v1/shops/${shop.id}/services`, auth).json()[0].id;
    for (const barber of http.get(`${BASE}/api/v1/shops/${shop.id}/barbers`, auth).json()) {
      targets.push({ barberId: barber.id, serviceId });
    }
  }
  if (targets.length !== 50) {
    throw new Error(`expected 50 load barbers, found ${targets.length}; run load/seed.sql first`);
  }

  const days = [];
  for (let d = 1; d <= DAYS_AHEAD; d++) {
    days.push(new Date(Date.now() + d * 86400000).toISOString().slice(0, 10));
  }
  return { tokens, targets, days };
}

function pick(list) {
  return list[Math.floor(Math.random() * list.length)];
}

export default function (data) {
  const token = data.tokens[(__VU - 1) % data.tokens.length];
  const auth = { Authorization: `Bearer ${token}` };
  const target = pick(data.targets);
  const day = pick(data.days);

  const slots = http.get(
    `${BASE}/api/v1/barbers/${target.barberId}/slots?serviceId=${target.serviceId}&date=${day}`,
    { headers: auth, tags: { name: 'slots' } });
  check(slots, { 'slots 200': (r) => r.status === 200 });

  if (Math.random() >= HOLD_SHARE || slots.status !== 200) {
    return;
  }
  const free = slots.json('slots');
  if (!free || free.length === 0) {
    return;
  }

  const hold = http.post(`${BASE}/api/v1/holds`,
    JSON.stringify({ barberId: target.barberId, serviceId: target.serviceId, start: pick(free).start }),
    {
      headers: { ...auth, 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() },
      tags: { name: 'hold' },
    });
  check(hold, { 'hold 201 or 409': (r) => r.status === 201 || r.status === 409 });

  if (hold.status === 201) {
    const confirm = http.post(`${BASE}/api/v1/bookings/${hold.json('bookingId')}/confirm`, null,
      { headers: { ...auth, 'Idempotency-Key': crypto.randomUUID() }, tags: { name: 'confirm' } });
    check(confirm, { 'confirm 200': (r) => r.status === 200 });
  }
}
