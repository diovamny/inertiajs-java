<script>
  import { router, usePage } from '@inertiajs/svelte'

  let page = usePage()
  let stockCount = $derived(page.props?.stockCount ?? 0)
  let channelName = $derived(page.props?.channelName ?? '')
  let channelType = $derived(page.props?.channelType ?? '')
  let throttleMs = $derived(page.props?.throttleMs ?? 0)

  function liveBase() {
    return window.location.pathname.replace(/\/simulate\/?$/, '').replace(/\/+$/, '')
  }

  function simulate() {
    router.post(liveBase() + '/simulate', {}, { preserveScroll: true })
  }
</script>

<div class="mx-auto max-w-3xl p-8">
  <h1 class="mb-2 text-3xl font-bold">Live Props</h1>
  <p class="mb-4 text-gray-600">Live prop stockCount, throttled to 2000 ms.</p>

  <div class="mb-6 flex items-center gap-4">
    <span data-testid="live-stock-count" class="text-3xl font-semibold">{stockCount}</span>
    <button
      data-testid="simulate-stock-update"
      class="rounded bg-blue-600 px-4 py-2 text-white"
      onclick={simulate}
    >
      Simulate stock update
    </button>
  </div>

  <dl class="rounded bg-white p-4 shadow">
    <dt class="text-sm text-gray-500">Channel</dt>
    <dd data-testid="live-channel-name" class="mb-2">{channelName}</dd>
    <dt class="text-sm text-gray-500">Channel type</dt>
    <dd data-testid="live-channel-type" class="mb-2">{channelType}</dd>
    <dt class="text-sm text-gray-500">Throttle</dt>
    <dd data-testid="live-throttle">{throttleMs} ms</dd>
  </dl>
</div>
