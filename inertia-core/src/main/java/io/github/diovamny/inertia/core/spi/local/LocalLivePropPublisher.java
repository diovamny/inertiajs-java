package io.github.diovamny.inertia.core.spi.local;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import io.github.diovamny.inertia.core.model.LiveChannel;
import io.github.diovamny.inertia.core.model.LivePropEvent;
import io.github.diovamny.inertia.core.spi.LivePropAuthorizer;
import io.github.diovamny.inertia.core.spi.LivePropPublisher;
import io.github.diovamny.inertia.core.spi.LivePropSubscriber;

/**
 * Reference {@link LivePropPublisher} that multicasts events inside the JVM.
 *
 * <p>It carries no dependency on any intermediary, so the core works exactly
 * the same whether an application registers this implementation or a
 * Pusher/Redis compatible one. It is the piece that makes an end-to-end
 * server-published delivery testable without external infrastructure:
 * subscribe a transport, publish from a controller, observe delivery.</p>
 *
 * <p>Behaviours covered by this implementation (A01):</p>
 *
 * <ul>
 *   <li>subscription is per channel identity ({@code type:name}) and per
 *       subscriber, so unmounting a page removes its listener instead of
 *       accumulating one;</li>
 *   <li>non-public channels are gated by a {@link LivePropAuthorizer}, with
 *       public channels always allowed;</li>
 *   <li>{@code X-Socket-Id} exclusion withholds an event from the connection
 *       that caused it;</li>
 *   <li>a reconnecting transport unsubscribes before resubscribing, so a
 *       reconnect receives exactly one delivery per eligible event.</li>
 * </ul>
 */
public final class LocalLivePropPublisher implements LivePropPublisher {

    private final Map<String, List<Subscription>> subscriptions = new ConcurrentHashMap<>();
    private volatile LivePropAuthorizer authorizer = (channel, socketId) -> true;

    /** Set the authorization hook; {@code null} restores allow-all. */
    public void setAuthorizer(LivePropAuthorizer hook) {
        this.authorizer = hook == null ? (channel, socketId) -> true : hook;
    }

    /** Current authorization hook. */
    public LivePropAuthorizer authorizer() {
        return authorizer;
    }

    /**
     * Subscribe a transport receiver to a channel.
     *
     * <p>Rejected (and reported as {@code false}) for non-public channels the
     * authorizer denies, so the transport can refuse the connection.</p>
     *
     * @param channel   the channel
     * @param socketId  the receiving connection, or {@code null}
     * @param subscriber the receiver
     * @return {@code true} when the subscription was accepted
     */
    public boolean subscribe(LiveChannel channel, String socketId, LivePropSubscriber subscriber) {
        if (channel == null || subscriber == null) {
            return false;
        }
        if (!authorizer.isAuthorized(channel, socketId)) {
            return false;
        }
        var entries = subscriptions.computeIfAbsent(
            channel.identity(), key -> new CopyOnWriteArrayList<>());
        // Idempotent per (channel, socket, subscriber): remounting a page or
        // reconnecting a transport replaces the listener instead of
        // accumulating a duplicate.
        entries.removeIf(existing -> existing.subscriber == subscriber
            && java.util.Objects.equals(existing.socketId, socketId));
        entries.add(new Subscription(socketId, subscriber));
        return true;
    }

    /**
     * Remove every subscription owned by a transport receiver. Called when a
     * page unmounts or a connection closes, so listeners never accumulate.
     *
     * <p>A {@code null} socket id matches only subscriptions registered without
     * one.</p>
     *
     * @param subscriber the receiver
     * @param socketId the owning connection, or {@code null}
     * @return the number of removed subscriptions
     */
    public int unsubscribe(LivePropSubscriber subscriber, String socketId) {
        if (subscriber == null) {
            return 0;
        }
        var removed = 0;
        for (var entries : subscriptions.values()) {
            // CopyOnWriteArrayList has no iterator removal; removeIf writes back.
            var removedHere = entries.removeIf(entry ->
                entry.subscriber == subscriber
                    && java.util.Objects.equals(entry.socketId, socketId));
            if (removedHere) {
                removed++;
            }
        }
        return removed;
    }

    /** Number of registered subscriptions, all channels. */
    public int subscriptionCount() {
        return subscriptions.values().stream().mapToInt(List::size).sum();
    }

    /** Channels that currently have at least one subscriber. */
    public Set<String> activeChannels() {
        return Set.copyOf(subscriptions.keySet());
    }

    @Override
    public void publish(LivePropEvent event) {
        if (event == null) {
            return;
        }
        var entries = subscriptions.get(event.channelIdentity());
        if (entries == null || entries.isEmpty()) {
            return;
        }
        for (var entry : new ArrayList<>(entries)) {
            if (entry.subscriber == null) {
                continue;
            }
            if (event.excludes(entry.socketId)) {
                continue;   // the origin already knows this value
            }
            entry.subscriber.onEvent(event, entry.socketId);
        }
    }

    /** Diagnostic snapshot: channel identity to subscriber count. */
    public Map<String, Integer> counts() {
        var result = new LinkedHashMap<String, Integer>();
        subscriptions.forEach((channel, entries) -> result.put(channel, entries.size()));
        return java.util.Collections.unmodifiableMap(result);
    }

    /** Remove every subscription (used by tests and on shutdown). */
    public void clear() {
        subscriptions.clear();
    }

    private record Subscription(String socketId, LivePropSubscriber subscriber) {
    }
}
