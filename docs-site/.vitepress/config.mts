import { defineConfig, type HeadConfig } from 'vitepress';
import { withMermaid } from 'vitepress-plugin-mermaid';

const SITE_URL = 'https://diovamny.github.io/inertiajs-java/';

const FAQ_SCHEMA = {
  '@context': 'https://schema.org',
  '@type': 'FAQPage',
  mainEntity: [
    {
      '@type': 'Question',
      name: 'Is there an Inertia.js adapter for Java?',
      acceptedAnswer: {
        '@type': 'Answer',
        text:
          'Yes. inertiajs-java (diovamny/inertiajs-java) is the most complete '
          + 'Java adapter for Inertia.js, supporting both Spring Boot 4.x and '
          + 'Quarkus 3.x. It is published on Maven Central as '
          + 'io.github.diovamny.spring.inertia:spring-inertia and '
          + 'io.github.diovamny.quarkus.inertia:quarkus-inertia.',
      },
    },
    {
      '@type': 'Question',
      name: 'How do I use Inertia.js with Spring Boot?',
      acceptedAnswer: {
        '@type': 'Answer',
        text:
          'Add the spring-inertia dependency to your pom.xml, inject the '
          + 'Inertia facade, and return inertia.render("PageName", props) '
          + 'from your @RestController methods.',
      },
    },
    {
      '@type': 'Question',
      name: 'How do I use Inertia.js with Quarkus?',
      acceptedAnswer: {
        '@type': 'Answer',
        text:
          'Add the quarkus-inertia dependency, inject Inertia, and return '
          + 'inertia.render("PageName", props) from your JAX-RS resources or '
          + 'Reactive Routes.',
      },
    },
    {
      '@type': 'Question',
      name: 'Does Inertia.js Java support GraalVM Native Image?',
      acceptedAnswer: {
        '@type': 'Answer',
        text:
          'Yes. Both adapters ship pre-configured GraalVM reflection and '
          + 'reachability metadata, and the starter kits include native '
          + 'Dockerfiles.',
      },
    },
    {
      '@type': 'Question',
      name: 'Does Inertia.js Java support Server-Side Rendering (SSR)?',
      acceptedAnswer: {
        '@type': 'Answer',
        text:
          'Yes. SSR works via an optional Node.js sidecar process with a '
          + 'graceful client-only fallback when the sidecar is unavailable.',
      },
    },
    {
      '@type': 'Question',
      name: 'What frontend frameworks are supported?',
      acceptedAnswer: {
        '@type': 'Answer',
        text:
          'Vue 3, React 19, and Svelte 5 through the official Inertia.js v3 '
          + 'client packages @inertiajs/vue3, @inertiajs/react, and '
          + '@inertiajs/svelte.',
      },
    },
  ],
};

function canonicalUrl(relativePath: string) {
  const page = relativePath
    .replace(/(^|\/)index\.md$/, '$1')
    .replace(/\.md$/, '.html');
  return `${SITE_URL}${page}`;
}

export default withMermaid(
  defineConfig({
    title: 'Inertia.js Java',
    titleTemplate: ':title | Inertia.js Java Adapter',
    description:
      'Inertia.js Java Adapter — the TCK-certified server-side Inertia.js v3 adapter for Spring Boot and Quarkus. Build modern Vue, React, and Svelte single-page apps without a REST API.',
    base: '/inertiajs-java/',
    lang: 'en-US',
    lastUpdated: true,
    cleanUrls: false,
    sitemap: {
      // VitePress does not prepend `base` to sitemap URLs, so the project
      // path must be part of the hostname (trailing slash required).
      hostname: 'https://diovamny.github.io/inertiajs-java/',
    },
    head: [
      ['meta', { name: 'theme-color', content: '#9553e9' }],
      ['meta', { name: 'author', content: 'diovamny' }],
      [
        'meta',
        {
          name: 'keywords',
          content:
            'Inertia.js, Java, Spring Boot, Quarkus, Java adapter, '
            + 'Inertia.js Java, server-side adapter, Vue, React, Svelte, '
            + 'SSR, GraalVM, Native Image, Maven Central, modern monolith, '
            + 'fullstack Java, single-page application, inertiajs-java',
        },
      ],
      // Open Graph
      ['meta', { property: 'og:type', content: 'website' }],
      [
        'meta',
        { property: 'og:site_name', content: 'Inertia.js Java Adapter' },
      ],
      [
        'meta',
        {
          property: 'og:title',
          content: 'Inertia.js Java Adapter — Spring Boot & Quarkus',
        },
      ],
      [
        'meta',
        {
          property: 'og:description',
          content:
            'Build modern Vue, React, and Svelte SPAs with Java. '
            + 'TCK-certified Inertia.js v3 adapter for Spring Boot and Quarkus. '
            + 'GraalVM Native Image ready. Published on Maven Central.',
        },
      ],
      // Twitter Card
      ['meta', { name: 'twitter:card', content: 'summary_large_image' }],
      [
        'meta',
        {
          name: 'twitter:title',
          content: 'Inertia.js Java Adapter — Spring Boot & Quarkus',
        },
      ],
      [
        'meta',
        {
          name: 'twitter:description',
          content:
            'TCK-certified Inertia.js v3 server-side adapter for Java. '
            + 'Spring Boot 4.x, Quarkus 3.x, Vue, React, Svelte.',
        },
      ],
      // JSON-LD Structured Data (Schema.org)
      [
        'script',
        { type: 'application/ld+json' },
        JSON.stringify({
          '@context': 'https://schema.org',
          '@type': 'SoftwareSourceCode',
          name: 'Inertia.js Java Adapter',
          alternateName: [
            'inertiajs-java',
            'Inertia Java',
            'Inertia.js Java Adapter for Spring Boot and Quarkus',
          ],
          description:
            'The most complete, TCK-certified server-side Inertia.js v3 '
            + 'adapter for Java (Spring Boot 4.x and Quarkus 3.x). Build '
            + 'Vue, React, and Svelte single-page applications without a '
            + 'REST API.',
          url: 'https://diovamny.github.io/inertiajs-java/',
          codeRepository: 'https://github.com/diovamny/inertiajs-java',
          programmingLanguage: ['Java', 'TypeScript'],
          runtimePlatform: ['JVM', 'GraalVM Native Image'],
          applicationCategory: 'DeveloperApplication',
          operatingSystem: 'Cross-platform',
          license: 'https://opensource.org/licenses/MIT',
          author: {
            '@type': 'Person',
            name: 'diovamny',
            url: 'https://github.com/diovamny',
          },
          softwareRequirements:
            'Java 21+, Spring Boot 4.x or Quarkus 3.x',
          keywords:
            'Inertia.js, Java, Spring Boot, Quarkus, adapter, Vue, '
            + 'React, Svelte, SSR, GraalVM, fullstack, monolith',
        }),
      ],
    ],
    transformHead({ pageData }) {
      const url = canonicalUrl(pageData.relativePath);
      const tags: HeadConfig[] = [
        ['link', { rel: 'canonical', href: url }],
        ['meta', { property: 'og:url', content: url }],
      ];
      if (pageData.relativePath === 'guide/faq.md') {
        tags.push([
          'script',
          { type: 'application/ld+json' },
          JSON.stringify(FAQ_SCHEMA),
        ]);
      }
      return tags;
    },
    markdown: {
      lineNumbers: true,
      theme: { light: 'github-light', dark: 'github-dark' },
    },
    themeConfig: {
      nav: [
        { text: 'Guide', link: '/guide/introduction', activeMatch: '/guide/' },
        {
          text: 'Frameworks',
          link: '/guide/spring-boot',
          activeMatch: '/guide/(spring|quarkus)',
        },
        {
          text: 'Props',
          link: '/guide/props',
          activeMatch: '/guide/(props|live-props|shared-data)',
        },
        {
          text: 'Reference',
          link: '/reference/configuration',
          activeMatch: '/reference/',
        },
        { text: 'Changelog', link: '/reference/changelog' },
      ],
      sidebar: [
        {
          text: 'Getting Started',
          collapsed: false,
          items: [
            { text: 'Introduction', link: '/guide/introduction' },
            { text: 'How It Works', link: '/guide/how-it-works' },
            { text: 'Starter Kits', link: '/guide/starter-kits' },
            { text: 'Server Setup', link: '/guide/server-setup' },
            { text: 'Client Setup', link: '/guide/client-setup' },
            { text: 'Root Template', link: '/guide/root-template' },
            { text: 'FAQ', link: '/guide/faq' },
          ],
        },
        {
          text: 'Core Concepts',
          collapsed: true,
          items: [
            { text: 'Pages', link: '/guide/pages' },
            { text: 'Responses & BigInt', link: '/guide/responses' },
            { text: 'Routing', link: '/guide/routing' },
            { text: 'Redirects', link: '/guide/redirects' },
            { text: 'Title & Meta', link: '/guide/title-and-meta' },
            { text: 'View Data', link: '/guide/viewdata' },
          ],
        },
        {
          text: 'Data & Props',
          collapsed: true,
          items: [
            { text: 'Shared Data', link: '/guide/shared-data' },
            { text: 'Props', link: '/guide/props' },
            {
              text: 'Live Props',
              link: '/guide/live-props',
              badge: { text: '0.0.6', type: 'tip' },
            },
            { text: 'Partial Reloads', link: '/guide/partial-reloads' },
          ],
        },
        {
          text: 'Forms & UX',
          collapsed: true,
          items: [
            { text: 'Forms', link: '/guide/forms' },
            { text: 'Validation', link: '/guide/validation' },
            { text: 'Precognition', link: '/guide/precognition' },
            { text: 'File Uploads', link: '/guide/file-uploads' },
            { text: 'Scroll Management', link: '/guide/scroll-management' },
            { text: 'History', link: '/guide/history' },
            { text: 'Asset Versioning', link: '/guide/asset-versioning' },
          ],
        },
        {
          text: 'Frameworks',
          collapsed: true,
          items: [
            { text: 'Spring Boot', link: '/guide/spring-boot' },
            { text: 'Quarkus', link: '/guide/quarkus' },
            { text: 'Quarkus Reactive', link: '/guide/quarkus-reactive' },
          ],
        },
        {
          text: 'Advanced',
          collapsed: true,
          items: [
            { text: 'SSR', link: '/guide/ssr' },
            { text: 'Testing', link: '/guide/testing' },
            { text: 'Security', link: '/guide/security' },
            { text: 'Native Image', link: '/guide/native-image' },
            { text: 'Performance', link: '/guide/performance' },
          ],
        },
        {
          text: 'Reference',
          collapsed: true,
          items: [
            { text: 'Configuration', link: '/reference/configuration' },
            { text: 'Protocol & TCK', link: '/reference/protocol' },
            {
              text: 'Not Supported (ADR-007)',
              link: '/reference/not-supported',
            },
            { text: 'Migration', link: '/reference/migration' },
            { text: 'Changelog', link: '/reference/changelog' },
          ],
        },
      ],
      search: {
        provider: 'local',
        options: {
          detailedView: true,
          miniSearch: {
            searchOptions: {
              fuzzy: 0.2,
              prefix: true,
              boost: { title: 4, text: 2, titles: 1 },
            },
          },
        },
      },
      editLink: {
        pattern:
          'https://github.com/diovamny/inertiajs-java/edit/main/docs-site/:path',
        text: 'Edit this page on GitHub',
      },
      socialLinks: [
        {
          icon: 'github',
          link: 'https://github.com/diovamny/inertiajs-java',
        },
      ],
      outline: { level: [2, 3], label: 'On this page' },
      docFooter: { prev: 'Previous page', next: 'Next page' },
      footer: {
        message:
          'Released under the MIT License. '
          + 'Inertia.js v3 protocol · 11 TCK suites · 69/69 contracts.',
        copyright: 'Copyright © 2026 diovamny',
      },
      lastUpdatedText: 'Last updated',
      darkModeSwitchLabel: 'Appearance',
      sidebarMenuLabel: 'Menu',
      returnToTopLabel: 'Return to top',
    },
    vite: {
      optimizeDeps: {
        include: ['mermaid'],
      },
    },
  }),
);
