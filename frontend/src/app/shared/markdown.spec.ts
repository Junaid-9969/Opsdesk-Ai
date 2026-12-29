import { escapeHtml, renderMarkdown } from './markdown';

describe('renderMarkdown', () => {
  it('shows raw HTML as text instead of rendering it', () => {
    const html = renderMarkdown('<script>alert(1)</script> and <img src=x onerror=alert(1)>');
    expect(html).not.toContain('<script');
    expect(html).not.toContain('<img');
    expect(html).toContain('&lt;script&gt;');
  });

  it('turns http and https links into safe anchors', () => {
    const html = renderMarkdown('See [the guide](https://example.com/help?a=1&b=2).');
    expect(html).toContain('<a href="https://example.com/help?a=1&amp;b=2" target="_blank" rel="noopener noreferrer">the guide</a>');
  });

  it('does not create anchors for javascript:, data: or relative targets', () => {
    for (const source of ['[x](javascript:alert(1))', '[x](data:text/html,<b>hi</b>)', '[x](/admin/users)', '[x](//evil.test)']) {
      expect(renderMarkdown(source)).not.toContain('<a ');
    }
  });

  it('cannot break out of the href attribute', () => {
    const html = renderMarkdown('[x](https://a.test/"onmouseover="alert(1))');
    expect(html).not.toMatch(/<a [^>]*\sonmouseover=/);
    expect(html).toContain('&quot;');
  });

  it('renders headings one level lower so the page keeps a single h1', () => {
    expect(renderMarkdown('# Title\n## Sub')).toBe('<h2>Title</h2>\n<h3>Sub</h3>');
  });

  it('renders bullet and numbered lists', () => {
    expect(renderMarkdown('- one\n- two')).toBe('<ul>\n<li>one</li>\n<li>two</li>\n</ul>');
    expect(renderMarkdown('1. first\n2) second')).toBe('<ol>\n<li>first</li>\n<li>second</li>\n</ol>');
  });

  it('joins the lines of a paragraph and separates paragraphs by blank lines', () => {
    expect(renderMarkdown('first line\nsecond line\n\nnext')).toBe('<p>first line second line</p>\n<p>next</p>');
  });

  it('keeps fenced code literal and escaped', () => {
    const html = renderMarkdown('```\n<b>**not bold**</b>\n```');
    expect(html).toBe('<pre><code>&lt;b&gt;**not bold**&lt;/b&gt;</code></pre>');
  });

  it('renders bold, italic and inline code, and leaves markers inside code alone', () => {
    expect(renderMarkdown('**bold** and *italic* and `a **b** c`')).toBe('<p><strong>bold</strong> and <em>italic</em> and <code>a **b** c</code></p>');
  });

  it('copes with empty and missing input', () => {
    expect(renderMarkdown('')).toBe('');
    expect(renderMarkdown(undefined as unknown as string)).toBe('');
  });
});

describe('escapeHtml', () => {
  it('escapes the five dangerous characters', () => {
    expect(escapeHtml(`<a href="x" onclick='y'>&</a>`)).toBe('&lt;a href=&quot;x&quot; onclick=&#39;y&#39;&gt;&amp;&lt;/a&gt;');
  });
});
