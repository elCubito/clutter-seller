import { describe, expect, it } from 'vitest';
import { marketplaceOf } from '../src/marketplaces';
import { normalizeAddress, permissionPattern } from '../src/settings';

describe('normalizeAddress', () => {
  it.each([
    ['http://192.168.1.50:8088', 'http://192.168.1.50:8088'],
    [' 192.168.1.50:8088/items ', 'http://192.168.1.50:8088'],
    ['nas.local', 'http://nas.local'],
    ['HTTPS://Nas.local/', 'https://nas.local'],
    ['', null],
    ['ftp://nas', null],
    ['http://', null],
    ['javascript:alert(1)', null],
  ])('%s -> %s', (input, expected) => {
    expect(normalizeAddress(input)).toBe(expected);
  });
});

it('asks for permission to one host only', () => {
  expect(permissionPattern('http://192.168.1.50:8088')).toBe('http://192.168.1.50/*');
});

describe('marketplaceOf', () => {
  it.each([
    ['https://www.olx.pl/form', 'OLX'],
    ['https://vinted.pl/form', 'VINTED'],
    ['https://olx.pl.example.com/', null],
    ['https://notolx.pl/', null],
    ['http://www.olx.pl/', null],
    ['chrome://extensions', null],
    [undefined, null],
  ])('%s -> %s', (url, expected) => {
    expect(marketplaceOf(url)).toBe(expected);
  });
});
