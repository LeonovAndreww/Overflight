package dev.overflight.neoforge;

import dev.overflight.core.traffic.AirspaceLog;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * What a server tells its clients about the sky.
 *
 * Ambient traffic needs none of this -- it follows from the dimension and the
 * game clock, which every client already has. Only aircraft someone asked for by
 * hand have to travel, and then only as the request itself: a type, a place and
 * a heading, from which each client builds the same flight. Positions are never
 * sent, and nothing is streamed. The request carries the server game tick it
 * was issued at, so a player who joins later and gets it replayed builds the
 * same flights as everyone who saw it live.
 */
public record AirspacePayload(
        int action,
        String typeId,
        double overX,
        double overZ,
        int flightLevel,
        double headingDeg,
        int condition,
        int count,
        String formation,
        long issuedTick) implements CustomPacketPayload {

    public static final int ACTION_SPAWN = 0;
    public static final int ACTION_CLEAR = 1;
    /** Issue tick of a payload from a server too old to send one: use the client's own clock. */
    public static final long NO_TICK = -1L;

    // createType() takes a path and puts it under minecraft:, so a mod has to
    // build the identifier itself or end up with a colon inside the path.
    // "airspace_v2" since the payload gained the issue tick: here a payload is decoded
    // as part of the packet, and a 0.2.0 client would be disconnected for the bytes it
    // does not read. Under the new name it simply never hears the request, as if it had
    // no Overflight, instead of being thrown off the server.
    public static final CustomPacketPayload.Type<AirspacePayload> TYPE =
            new CustomPacketPayload.Type<>(
                    ResourceLocation.fromNamespaceAndPath(OverflightCommon.MOD_ID, "airspace_v2"));

    public static final StreamCodec<FriendlyByteBuf, AirspacePayload> CODEC =
            CustomPacketPayload.codec(AirspacePayload::write, AirspacePayload::new);

    private AirspacePayload(FriendlyByteBuf buffer) {
        this(buffer.readVarInt(), buffer.readUtf(64), buffer.readDouble(), buffer.readDouble(),
                buffer.readVarInt(), buffer.readDouble(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readUtf(16),
                buffer.isReadable() ? buffer.readVarLong() : NO_TICK);
    }

    private void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(action);
        buffer.writeUtf(typeId, 64);
        buffer.writeDouble(overX);
        buffer.writeDouble(overZ);
        buffer.writeVarInt(flightLevel);
        buffer.writeDouble(headingDeg);
        buffer.writeVarInt(condition);
        buffer.writeVarInt(count);
        buffer.writeUtf(formation, 16);
        buffer.writeVarLong(issuedTick);
    }

    public static AirspacePayload spawn(AirspaceLog.Request request) {
        return new AirspacePayload(ACTION_SPAWN, request.typeId, request.overX, request.overZ,
                request.flightLevel, request.headingDeg, request.condition, request.count,
                request.formation, request.issuedTick);
    }

    public static AirspacePayload clearAll() {
        return new AirspacePayload(ACTION_CLEAR, "", 0.0, 0.0, 0, 0.0, 0, 0, "", NO_TICK);
    }

    @Override
    public CustomPacketPayload.Type<AirspacePayload> type() {
        return TYPE;
    }
}
