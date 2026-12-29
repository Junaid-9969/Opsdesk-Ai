import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

function sourceFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    if (statSync(path).isDirectory()) {
      return sourceFiles(path);
    }
    return /\.(ts|html)$/.test(name) && !name.endsWith('.spec.ts') ? [path] : [];
  });
}

/** Guards conventions that the TypeScript compiler cannot check. */
describe('app conventions', () => {
  const root = join(process.cwd(), 'src', 'app');
  const files = sourceFiles(root);

  it('finds the sources', () => {
    expect(files.length).toBeGreaterThan(50);
  });

  it('every template with a native <select> uses SelectValueDirective, so the shown option matches the bound value', () => {
    const offenders: string[] = [];
    for (const file of files) {
      const text = readFileSync(file, 'utf8');
      if (!text.includes('<select')) {
        continue;
      }
      // A template file (.html) belongs to the component .ts next to it.
      const owner = file.endsWith('.html') ? readFileSync(file.replace(/\.html$/, '.ts'), 'utf8') : text;
      if (!owner.includes('SelectValueDirective')) {
        offenders.push(file.replace(root, 'src/app'));
      }
    }
    expect(offenders).toEqual([]);
  });

  it('every <select> binds its value with [value] (that is what the directive keeps in sync)', () => {
    const offenders = files.filter((file) => !file.endsWith('select-value.ts') && /<select(?![^>]*\[value\])[^>]*>/.test(readFileSync(file, 'utf8')));
    expect(offenders.map((f) => f.replace(root, 'src/app'))).toEqual([]);
  });
});
