import { registerServerHeadContract } from './server-head.support';

registerServerHeadContract({
  client: 'Vue',
  path: '/features/live-props',
  login: true,
  expectedTitle: 'Live Props - Inertia Kitchen Sink',
  expectedDescription: 'Real-time inventory demo',
});
