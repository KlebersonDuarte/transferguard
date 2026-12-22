import http from 'k6/http';

const TRANSFERS = 'http://transfer-service:8082/api/v1/transfers';
const TOKENS = 'http://keycloak:8080/realms/transferguard/protocol/openid-connect/token';

export const CUSTOMERS = [
  { name: 'ana', account: '100001' },
  { name: 'bruno', account: '100002' },
  { name: 'carla', account: '100003' },
  { name: 'diego', account: '100004' },
];

const ABOVE_RISK_LIMIT = 500001;
const DECLINED_EVERY = 20;

export function signIn() {
  return CUSTOMERS.map(({ name }) => {
    const response = http.post(TOKENS, {
      grant_type: 'password',
      client_id: 'transferguard-cli',
      username: name,
      password: __ENV.DEMO_PASSWORD,
    });
    if (response.status !== 200) {
      throw new Error(`Sign-in failed for ${name}: ${response.status}`);
    }
    return response.json('access_token');
  });
}

export function newTransfer(sequence) {
  const customer = sequence % CUSTOMERS.length;
  const destination = (customer + 1) % CUSTOMERS.length;
  const risky = sequence % DECLINED_EVERY === DECLINED_EVERY - 1;
  return {
    customer,
    key: `load-${Date.now()}-${sequence}`,
    body: JSON.stringify({
      sourceAccountNumber: CUSTOMERS[customer].account,
      destinationAccountNumber: CUSTOMERS[destination].account,
      amountCents: risky ? ABOVE_RISK_LIMIT : 1 + (sequence % 100),
    }),
  };
}

export function submit(tokens, transfer) {
  return http.post(TRANSFERS, transfer.body, {
    headers: {
      Authorization: `Bearer ${tokens[transfer.customer]}`,
      'Content-Type': 'application/json',
      'Idempotency-Key': transfer.key,
    },
    timeout: '10s',
  });
}

export function countTransfers(tokens) {
  return tokens.reduce((total, token) => {
    const response = http.get(`${TRANSFERS}?size=1`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    return total + response.json('totalElements');
  }, 0);
}
