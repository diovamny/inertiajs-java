import fs from 'node:fs';
import path from 'node:path';

// Guards the SEO/GEO contract of the generated documentation site. Runs after
// every production build so a broken sitemap, missing crawler file or lost
// structured-data tag fails CI instead of silently degrading search visibility.
const dist = path.join(process.cwd(), 'docs-site', '.vitepress', 'dist');
const site = 'https://diovamny.github.io/inertiajs-java/';

const failures = [];

function check(name, condition) {
  if (!condition) {
    failures.push(name);
  }
}

function read(relativePath) {
  const file = path.join(dist, relativePath);
  check(`${relativePath} exists`, fs.existsSync(file));
  return fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : '';
}

const sitemap = read('sitemap.xml');
check('sitemap uses the /inertiajs-java/ base path', sitemap.includes(`${site}guide/`));
check('sitemap lists the FAQ page', sitemap.includes(`${site}guide/faq.html`));
check('sitemap does not drop the base path', !sitemap.includes('https://diovamny.github.io/guide/'));

const robots = read('robots.txt');
check('robots.txt allows AI crawlers', robots.includes('GPTBot'));
check('robots.txt points at the sitemap', robots.includes(`${site}sitemap.xml`));

const llms = read('llms.txt');
check('llms.txt exists', llms.includes('# Inertia.js Java Adapter'));
check('llms.txt links the full corpus', llms.includes(`${site}llms-full.txt`));

const llmsFull = read('llms-full.txt');
check(
  'llms-full.txt contains the FAQ',
  llmsFull.includes('# Frequently Asked Questions'),
);

const home = read('index.html');
check('home declares a canonical URL', home.includes(`rel="canonical" href="${site}"`));
check(
  'home ships SoftwareSourceCode JSON-LD',
  home.includes('"@type":"SoftwareSourceCode"'),
);
check('home ships Open Graph metadata', home.includes('property="og:title"'));
check('home ships Twitter Card metadata', home.includes('name="twitter:card"'));
check('footer uses the MIT license', home.includes('Released under the MIT License'));

const faq = read('guide/faq.html');
check(
  'FAQ declares a canonical URL',
  faq.includes(`rel="canonical" href="${site}guide/faq.html"`),
);
check('FAQ ships FAQPage JSON-LD', faq.includes('"@type":"FAQPage"'));
check(
  'FAQ title uses the site template',
  faq.includes('<title>Frequently Asked Questions | Inertia.js Java Adapter</title>'),
);

if (failures.length > 0) {
  console.error(`SEO/GEO checks failed (${failures.length}):`);
  for (const failure of failures) {
    console.error(` - ${failure}`);
  }
  process.exit(1);
}

console.log('SEO/GEO checks OK.');
