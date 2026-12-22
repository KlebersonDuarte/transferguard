import { Injectable } from '@angular/core';
import Keycloak from 'keycloak-js';

export type Role = 'customer' | 'operator';

const MIN_VALIDITY_SECONDS = 30;

@Injectable({ providedIn: 'root' })
export class Session {
  private readonly keycloak = new Keycloak({
    url: 'http://127.0.0.1:8180',
    realm: 'transferguard',
    clientId: 'transferguard-console',
  });

  get userName(): string {
    return this.keycloak.idTokenParsed?.['given_name'] ?? '';
  }

  async start(): Promise<void> {
    await this.keycloak.init({
      onLoad: 'login-required',
      pkceMethod: 'S256',
      checkLoginIframe: false,
    });
  }

  hasRole(role: Role): boolean {
    return this.keycloak.tokenParsed?.['roles']?.includes(role) ?? false;
  }

  async token(): Promise<string> {
    try {
      await this.keycloak.updateToken(MIN_VALIDITY_SECONDS);
    } catch (failure) {
      if (this.keycloak.authenticated) {
        throw failure;
      }
      await this.keycloak.login();
    }
    return this.keycloak.token ?? '';
  }

  signOut(): Promise<void> {
    return this.keycloak.logout({ redirectUri: location.origin + '/' });
  }
}
