import { Routes } from '@angular/router';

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
    loadComponent: () => import('./items/item-page').then((m) => m.ItemPage),
  },
  { path: '**', redirectTo: 'items' },
];
