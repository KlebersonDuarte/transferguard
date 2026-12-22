import { Component, inject } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { Session } from './auth/session';
import { Rosette } from './note/rosette';

@Component({
  selector: 'app-root',
  imports: [Rosette, RouterLink, RouterOutlet],
  template: `
    <header>
      <div class="bar">
        <a class="brand" routerLink="/">
          <app-rosette seed="TransferGuard" [lines]="5" />
          TransferGuard
        </a>
        <div class="account">
          <span>{{ session.userName }}</span>
          <button type="button" (click)="session.signOut()">Sign out</button>
        </div>
      </div>
    </header>
    <main>
      <router-outlet />
    </main>
  `,
  styleUrl: './app.css',
})
export class App {
  protected readonly session = inject(Session);
}
