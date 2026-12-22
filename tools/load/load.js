import { check } from 'k6';
import exec from 'k6/execution';
import { newTransfer, signIn, submit } from './transfers.js';

const arrivals = (rate, duration, startTime) => ({
  executor: 'constant-arrival-rate',
  rate,
  duration,
  startTime,
  preAllocatedVUs: 50,
  maxVUs: 200,
});

export const options = {
  scenarios: {
    warmup: arrivals(25, '20s', '0s'),
    measured: arrivals(Number(__ENV.RATE || 50), __ENV.DURATION || '60s', '20s'),
  },
  thresholds: {
    'http_req_duration{scenario:measured}': ['p(95)<300'],
    'checks{scenario:measured}': ['rate==1'],
    'dropped_iterations{scenario:measured}': ['count==0'],
  },
  summaryTrendStats: ['med', 'p(95)', 'p(99)', 'max'],
};

export const setup = signIn;

export default function (tokens) {
  const sequence = exec.scenario.iterationInTest;
  const response = submit(tokens, newTransfer(sequence));
  check(response, { 'request is accepted': ({ status }) => status === 202 });
}
