import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { countTransfers, newTransfer, signIn, submit } from './transfers.js';

const TOTAL = Number(__ENV.TRANSFERS);
const TRANSFERS_PER_USER = 50;
const MAX_PAUSE_SECONDS = 6;
const RETRY_SECONDS = 1;
const MAX_ATTEMPTS = 180;

export const options = {
  scenarios: {
    chaos: {
      executor: 'shared-iterations',
      iterations: TOTAL,
      vus: Math.ceil(TOTAL / TRANSFERS_PER_USER),
      maxDuration: '12m',
    },
  },
  thresholds: { checks: ['rate==1'] },
};

export function setup() {
  const tokens = signIn();
  return { tokens, before: countTransfers(tokens) };
}

function submitUntilAccepted(tokens, transfer) {
  let response = submit(tokens, transfer);
  for (let attempt = 1; attempt < MAX_ATTEMPTS && !accepted(response); attempt++) {
    sleep(RETRY_SECONDS);
    response = submit(tokens, transfer);
  }
  return response;
}

function accepted({ status }) {
  return status === 200 || status === 202;
}

export default function ({ tokens }) {
  const transfer = newTransfer(exec.scenario.iterationInTest);
  const first = submitUntilAccepted(tokens, transfer);
  const repeated = submitUntilAccepted(tokens, transfer);
  check(first, { 'request is accepted': accepted });
  check(repeated, {
    'repetition returns the same transfer': (response) =>
      accepted(response) && response.json('id') === first.json('id'),
  });
  sleep(Math.random() * MAX_PAUSE_SECONDS);
}

export function teardown({ tokens, before }) {
  const created = countTransfers(tokens) - before;
  check(created, { 'each request created one transfer': (count) => count === TOTAL });
}
