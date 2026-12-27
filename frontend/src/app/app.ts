import { Component } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  template: `
    <header>
      <nav aria-label="Główna">
        <a routerLink="/items" routerLinkActive="active" ariaCurrentWhenActive="page">Przedmioty</a>
        <a routerLink="/new" routerLinkActive="active" ariaCurrentWhenActive="page">+ Nowy</a>
        <a routerLink="/forms" routerLinkActive="active" ariaCurrentWhenActive="page">Formularze</a>
        <a routerLink="/listings" routerLinkActive="active" ariaCurrentWhenActive="page"
          >Moje ogłoszenia</a
        >
      </nav>
    </header>
    <main>
      <router-outlet />
    </main>
  `,
  styles: `
    header {
      background: var(--surface);
      border-bottom: 1px solid var(--line);
    }
    nav,
    main {
      max-width: 1100px;
      margin: 0 auto;
      padding: 0 1rem;
    }
    nav {
      display: flex;
      gap: 0.25rem;
      overflow-x: auto;
    }
    nav a {
      padding: 0.9rem 0.8rem;
      color: var(--text);
      font-weight: 600;
      text-decoration: none;
      white-space: nowrap;
      border-bottom: 3px solid transparent;
    }
    nav a.active {
      color: var(--accent);
      border-color: currentColor;
    }
    main {
      padding-block: 1.25rem 3rem;
    }
  `,
})
export class App {}
