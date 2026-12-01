import { registerServerHeadContract } from './server-head.support';

registerServerHeadContract({
  client: 'React',
  path: '/e2e-probe/server-head',
  expectedTitle: 'Server Head | React - Ping CRM',
  expectedDescription: 'Server head probe (React)',
});
