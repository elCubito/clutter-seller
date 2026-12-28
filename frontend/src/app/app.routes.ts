import { Routes } from '@angular/router';
import type { ItemPage } from './items/item-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'items' },
  {
    path: 'new',
    title: 'Nowy przedmiot',
    loadComponent: () => import('./new-item/new-item').then((m) => m.NewItem),
  },
  {
    path: 'items',
    title: 'Przedmioty',
    loadComponent: () => import('./items/item-list').then((m) => m.ItemList),
  },
  {
    path: 'items/:id',
    title: 'Przedmiot',
    canDeactivate: [(page: ItemPage) => page.confirmLeaving()],
    loadComponent: () => import('./items/item-page').then((m) => m.ItemPage),
  },
  {
    path: 'forms',
    title: 'Formularze',
    loadComponent: () => import('./forms/forms').then((m) => m.Forms),
  },
  {
    path: 'listings',
    title: 'Moje ogłoszenia',
    loadComponent: () => import('./listings/my-listings').then((m) => m.MyListings),
  },
  { path: '**', redirectTo: 'items' },
];
