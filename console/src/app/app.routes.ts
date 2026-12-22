import { Routes } from '@angular/router';
import { requireRole } from './auth/role.guard';

export const routes: Routes = [
  {
    path: '',
    pathMatch: 'full',
    canActivate: [requireRole('customer')],
    title: 'Send money | TransferGuard',
    loadComponent: () => import('./send/send-page').then((m) => m.SendPage),
  },
  {
    path: 'transfers/:id',
    canActivate: [requireRole('customer')],
    title: 'Transfer | TransferGuard',
    loadComponent: () => import('./transfer/transfer-page').then((m) => m.TransferPage),
  },
  {
    path: 'statement/:account',
    canActivate: [requireRole('customer')],
    title: 'Statement | TransferGuard',
    loadComponent: () => import('./statement/statement-page').then((m) => m.StatementPage),
  },
  {
    path: 'operations',
    canActivate: [requireRole('operator')],
    title: 'Operations | TransferGuard',
    loadComponent: () => import('./operations/operations-page').then((m) => m.OperationsPage),
  },
  {
    path: 'no-access',
    title: 'No access | TransferGuard',
    loadComponent: () => import('./auth/no-access-page').then((m) => m.NoAccessPage),
  },
  { path: '**', redirectTo: '' },
];
