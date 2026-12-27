import { ItemCondition, Marketplace, PackageSize } from './items-api';

export const CONDITION_LABELS: Record<ItemCondition, string> = {
  NEW_WITH_TAGS: 'Nowy z metką',
  NEW_WITHOUT_TAGS: 'Nowy bez metki',
  VERY_GOOD: 'Bardzo dobry',
  GOOD: 'Dobry',
  SATISFACTORY: 'Zadowalający',
  DAMAGED: 'Uszkodzony',
};

export const PACKAGE_LABELS: Record<PackageSize, string> = {
  SMALL: 'Mała',
  MEDIUM: 'Średnia',
  LARGE: 'Duża',
};

export const MARKETPLACES: readonly Marketplace[] = ['OLX', 'VINTED'];

export const MARKETPLACE_LABELS: Record<Marketplace, string> = { OLX: 'OLX', VINTED: 'Vinted' };
