import { parseTags } from './ticket-create';

describe('parseTags', () => {
  it('splits on commas and trims', () => {
    expect(parseTags('vpn, remote work ,outlook')).toEqual(['vpn', 'remote work', 'outlook']);
  });

  it('drops empty entries and duplicates regardless of case', () => {
    expect(parseTags('vpn,, VPN , ,Vpn,mail')).toEqual(['vpn', 'mail']);
  });

  it('returns an empty list for blank input', () => {
    expect(parseTags('')).toEqual([]);
    expect(parseTags(' , ,')).toEqual([]);
  });
});
