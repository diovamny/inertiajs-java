import { registerServerHeadContract } from './server-head.support';

registerServerHeadContract({
  client: 'Svelte',
  path: '/e2e-probe/server-head',
  expectedTitle: 'Server Head | Svelte',
  expectedDescription: 'Server head probe (Svelte)',
});
