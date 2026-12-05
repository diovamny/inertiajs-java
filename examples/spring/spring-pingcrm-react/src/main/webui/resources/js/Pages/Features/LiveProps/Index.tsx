import { Head, router, usePage } from '@inertiajs/react'
import type { PageProps } from '@/types'

interface LivePropsPageProps extends PageProps {
  stockCount: number
  channelName: string
  channelType: string
  throttleMs: number
}

function liveBase(): string {
  return window.location.pathname.replace(/\/simulate\/?$/, '').replace(/\/+$/, '')
}

export default function LivePropsIndex() {
  const { props } = usePage<LivePropsPageProps>()
  const simulate = () => router.post(liveBase() + '/simulate', {}, { preserveScroll: true })

  return (
    <div className="mx-auto max-w-3xl p-8">
      <Head title="Live Props" />
      <h1 className="mb-2 text-3xl font-bold">Live Props</h1>
      <p className="mb-4 text-gray-600">Live prop stockCount, throttled to 2000 ms.</p>

      <div className="mb-6 flex items-center gap-4">
        <span data-testid="live-stock-count" className="text-3xl font-semibold">
          {props.stockCount}
        </span>
        <button
          data-testid="simulate-stock-update"
          className="rounded bg-blue-600 px-4 py-2 text-white"
          onClick={simulate}
        >
          Simulate stock update
        </button>
      </div>

      <dl className="rounded bg-white p-4 shadow">
        <dt className="text-sm text-gray-500">Channel</dt>
        <dd data-testid="live-channel-name" className="mb-2">{props.channelName}</dd>
        <dt className="text-sm text-gray-500">Channel type</dt>
        <dd data-testid="live-channel-type" className="mb-2">{props.channelType}</dd>
        <dt className="text-sm text-gray-500">Throttle</dt>
        <dd data-testid="live-throttle">{props.throttleMs} ms</dd>
      </dl>
    </div>
  )
}
