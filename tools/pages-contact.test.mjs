import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';

const root = resolve(import.meta.dirname, '..');
const expectedEmail = ['wyrtensi', 'gmail.com'].join('@');
const forbiddenLiterals = [
  expectedEmail,
  ['mailto', 'wyrtensi'].join(':'),
  ['@', 'gmail.com'].join('')
];

function decodeShiftedCodesFromSource(source) {
  const arrMatch = source.match(/\[(\s*\d+(?:\s*,\s*\d+){17}\s*)\]/);
  assert.ok(arrMatch, 'Expected 18-element numeric code array in source');
  const codes = arrMatch[1].split(',').map((n) => Number(n.trim()));
  return String.fromCharCode(...codes.map((n) => n - 7));
}

test('pages.js and feedback assets never contain raw rights-holder email literals', async () => {
  const files = [
    resolve(root, 'docs/assets/pages.js'),
    resolve(root, 'docs/feedback/feedback.js'),
    resolve(root, 'docs/feedback/index.html')
  ];
  for (const file of files) {
    const content = await readFile(file, 'utf8');
    const lower = content.toLowerCase();
    for (const literal of forbiddenLiterals) {
      assert.equal(
        lower.includes(literal),
        false,
        `${file} must not contain raw literal "${literal}"`
      );
    }
  }
});

test('pages.js and feedback.js shifted char codes decode to the rights-holder contact', async () => {
  const pagesJs = await readFile(resolve(root, 'docs/assets/pages.js'), 'utf8');
  const feedbackJs = await readFile(resolve(root, 'docs/feedback/feedback.js'), 'utf8');

  assert.equal(decodeShiftedCodesFromSource(pagesJs), expectedEmail);
  assert.equal(decodeShiftedCodesFromSource(feedbackJs), expectedEmail);
});

test('pages.css includes user-select text, progressive details transition, and reduced-motion rules', async () => {
  const css = await readFile(resolve(root, 'docs/assets/pages.css'), 'utf8');
  assert.match(css, /user-select:\s*text/);
  assert.match(css, /prefers-reduced-motion/);
  assert.match(css, /::details-content/);
  assert.match(css, /#f4f3ef/i);
  assert.match(css, /#15161a/i);
  assert.match(css, /#cb491d/i);
  assert.match(css, /#f66c3f/i);
});
