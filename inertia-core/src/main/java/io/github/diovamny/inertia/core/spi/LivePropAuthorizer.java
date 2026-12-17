package io.github.diovamny.inertia.core.spi;

import io.github.diovamny.inertia.core.model.LiveChannel;

/**
 * Authorization hook for non-public live-prop channels.
 *
 * <p>Public channels need no authorization, so a {@code false} result only
 * matters for {@code private}, {@code presence} and
 * {@code encrypted-private} channels. Applications implement this to answer
 * "may this connection subscribe to / publish on this channel?" (per user,
 * per tenant, per resource).</p>
 */
@FunctionalInterface
public interface LivePropAuthorizer {

    /**
     * Whether the connection is allowed to use the channel.
     *
     * @param channel the channel being subscribed to or published on
     * @param socketId the socket id of the connection, or {@code null} when
     *                 the transport does not track it
     * @return {@code true} to allow, {@code false} to deny
     */
    boolean isAuthorized(LiveChannel channel, String socketId);
}
