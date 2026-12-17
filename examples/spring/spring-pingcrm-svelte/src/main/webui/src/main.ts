import './app.css';
import { createInertiaApp } from '@inertiajs/svelte';

createInertiaApp({
  // serverHead contract: head strings published by the adapter are applied
  // verbatim by the official client on client-side visits.
  serverHead: true,
  resolve: (name) => {
    const pages = import.meta.glob('./lib/Pages/**/*.svelte', { eager: true });
    const page = pages[`./lib/Pages/${name}.svelte`];
    if (!page) throw new Error(`Page not found: ${name}`);
    return page;
  },
});
