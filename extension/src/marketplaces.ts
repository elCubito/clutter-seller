export type Marketplace = 'OLX' | 'VINTED';

export const MARKETPLACE_LABELS: Record<Marketplace, string> = { OLX: 'OLX', VINTED: 'Vinted' };

const DOMAINS: Record<Marketplace, string> = { OLX: 'olx.pl', VINTED: 'vinted.pl' };

/** Tells which marketplace a page belongs to, if any. */
export function marketplaceOf(url: string | undefined): Marketplace | null {
  if (!url || !URL.canParse(url)) {
    return null;
  }
  const { protocol, hostname } = new URL(url);
  if (protocol !== 'https:') {
    return null;
  }
  for (const [marketplace, domain] of Object.entries(DOMAINS)) {
    if (hostname === domain || hostname.endsWith(`.${domain}`)) {
      return marketplace as Marketplace;
    }
  }
  return null;
}
