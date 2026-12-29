import { generatePassword } from './password';

describe('generatePassword', () => {
  it('has the requested length and only unambiguous characters', () => {
    const password = generatePassword(24);
    expect(password).toHaveLength(24);
    expect(password).toMatch(/^[a-km-zA-HJ-NP-Z2-9]+$/);
  });

  it('always contains a letter and a digit', () => {
    for (let i = 0; i < 300; i++) {
      const password = generatePassword(8);
      expect(password).toMatch(/[A-Za-z]/);
      expect(password).toMatch(/\d/);
    }
  });

  it('does not repeat', () => {
    const seen = new Set(Array.from({ length: 200 }, () => generatePassword()));
    expect(seen.size).toBe(200);
  });
});
