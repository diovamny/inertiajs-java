import fs from 'node:fs';
import path from 'node:path';

// Concatenates the documentation pages that matter most for AI answer engines
// into docs-site/public/llms-full.txt. Run automatically before every docs
// build so the LLM corpus never drifts from the published site.
const root = process.cwd();
const docsDir = path.join(root, 'docs-site');
const output = path.join(docsDir, 'public', 'llms-full.txt');

const pages = [
  'guide/introduction.md',
  'guide/how-it-works.md',
  'guide/faq.md',
  'guide/spring-boot.md',
  'guide/quarkus.md',
  'guide/props.md',
  'guide/live-props.md',
  'guide/forms.md',
  'guide/validation.md',
  'guide/ssr.md',
  'guide/native-image.md',
  'reference/configuration.md',
];

const header = `# Inertia.js Java Adapter — Complete Documentation (llms-full.txt)

> The most complete, TCK-certified server-side Inertia.js v3 adapter for Java
> (Spring Boot 4.x and Quarkus 3.x). This file concatenates the key
> documentation pages in plain Markdown for LLMs, AI agents, and developer
> assistants.
>
> Canonical site: https://diovamny.github.io/inertiajs-java/
> Repository: https://github.com/diovamny/inertiajs-java
> License: MIT
`;

function stripFrontmatter(source) {
  if (!source.startsWith('---')) {
    return source;
  }
  const closing = source.indexOf('\n---', 3);
  if (closing === -1) {
    return source;
  }
  const bodyStart = source.indexOf('\n', closing + 4);
  return bodyStart === -1 ? '' : source.slice(bodyStart + 1);
}

const sections = pages.map((page) => {
  const file = path.join(docsDir, page);
  const body = stripFrontmatter(fs.readFileSync(file, 'utf8'))
    .replace(/\r\n/g, '\n')
    .trim();
  return `# File: docs-site/${page}\n\n${body}`;
});

const content = `${header}\n---\n\n${sections.join('\n\n---\n\n')}\n`;

fs.mkdirSync(path.dirname(output), { recursive: true });
fs.writeFileSync(output, content, 'utf8');
console.log(
  `Generated ${path.relative(root, output)} `
  + `(${Buffer.byteLength(content)} bytes, ${pages.length} pages).`,
);
