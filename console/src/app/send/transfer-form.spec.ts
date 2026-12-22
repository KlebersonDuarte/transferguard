import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Account } from '../api/model';
import { TransferForm } from './transfer-form';

const ACCOUNT: Account = {
  number: '100001',
  status: 'ACTIVE',
  currency: 'BRL',
  balanceCents: 10_000,
  reservedCents: 0,
  availableCents: 10_000,
};

describe('TransferForm', () => {
  let fixture: ComponentFixture<TransferForm>;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TransferForm);
    fixture.componentRef.setInput('accounts', [ACCOUNT]);
    await fixture.whenStable();
  });

  function type(id: string, value: string): void {
    const input: HTMLInputElement = fixture.nativeElement.querySelector('#' + id);
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function send() {
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    return http.match('/api/v1/transfers');
  }

  it('sends the amount in cents', () => {
    type('destination', ' 100002 ');
    type('amount', '150,5');

    const [request] = send();

    expect(request.request.body).toEqual({
      sourceAccountNumber: '100001',
      destinationAccountNumber: '100002',
      amountCents: 15_050,
    });
  });

  it('repeats the key after an outage and changes it with the content', () => {
    type('destination', '100002');
    type('amount', '10');
    const keys = [];

    for (const amount of [null, null, '11']) {
      if (amount) {
        type('amount', amount);
      }
      const [request] = send();
      keys.push(request.request.headers.get('Idempotency-Key'));
      request.error(new ProgressEvent('error'));
    }

    expect(keys[1]).toBe(keys[0]);
    expect(keys[2]).not.toBe(keys[0]);
  });

  it('ignores a second click while sending', () => {
    type('destination', '100002');
    type('amount', '10');

    expect(send()).toHaveLength(1);
    expect(send()).toHaveLength(0);
  });

  it('sends nothing while a field is invalid', async () => {
    type('destination', 'bruno');
    type('amount', '1,500');

    expect(send()).toHaveLength(0);
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('using only digits');
    expect(fixture.nativeElement.textContent).toContain('amount above zero');
  });
});
