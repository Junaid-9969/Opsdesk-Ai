const LETTERS = 'abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ';
const DIGITS = '23456789';
const ALPHABET = LETTERS + DIGITS;

function randomIndex(max: number): number {
  // rejection sampling keeps every character equally likely (no modulo bias)
  const limit = Math.floor(0x1_0000_0000 / max) * max;
  const buffer = new Uint32Array(1);
  do {
    crypto.getRandomValues(buffer);
  } while (buffer[0] >= limit);
  return buffer[0] % max;
}

/**
 * A random temporary password without look-alike characters (no 0/O, 1/l/I), always containing a letter and a digit.
 * Generated in the browser with the Web Crypto API and shown once to the administrator who hands it over.
 */
export function generatePassword(length = 16): string {
  const chars: string[] = [];
  for (let i = 0; i < length; i++) {
    chars.push(ALPHABET[randomIndex(ALPHABET.length)]);
  }
  if (!/[a-zA-Z]/.test(chars.join(''))) {
    chars[0] = LETTERS[randomIndex(LETTERS.length)];
  }
  if (!/\d/.test(chars.join(''))) {
    chars[chars.length - 1] = DIGITS[randomIndex(DIGITS.length)];
  }
  return chars.join('');
}
