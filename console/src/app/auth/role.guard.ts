import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { Role, Session } from './session';

export function requireRole(role: Role): CanActivateFn {
  return () => {
    const session = inject(Session);
    if (session.hasRole(role)) {
      return true;
    }
    return inject(Router).parseUrl(homeOf(session));
  };
}

function homeOf(session: Session): string {
  if (session.hasRole('customer')) {
    return '/';
  }
  return session.hasRole('operator') ? '/operations' : '/no-access';
}
