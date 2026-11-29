package dev.overflight.fabric;

import dev.overflight.core.traffic.AirspaceLog;
import net.minecraft.network.FriendlyByteBuf;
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
public final class AirspacePayload {

    private final int action;
    private final String typeId;
    private final double overX;
    private final double overZ;
    private final int flightLevel;
    private final double headingDeg;
    private final int condition;
    private final int count;
    private final String formation;
    private final long issuedTick;

    public AirspacePayload(int action,
            String typeId,
            double overX,
            double overZ,
            int flightLevel,
            double headingDeg,
            int condition,
            int count,
            String formation,
            long issuedTick) {
        this.action = action;
        this.typeId = typeId;
        this.overX = overX;
        this.overZ = overZ;
        this.flightLevel = flightLevel;
        this.headingDeg = headingDeg;
        this.condition = condition;
        this.count = count;
        this.formation = formation;
        this.issuedTick = issuedTick;
    }

    public int action() {
        return action;
    }

    public String typeId() {
        return typeId;
    }

    public double overX() {
        return overX;
    }

    public double overZ() {
        return overZ;
    }

    public int flightLevel() {
        return flightLevel;
    }

    public double headingDeg() {
        return headingDeg;
    }

    public int condition() {
        return condition;
    }

    public int count() {
        return count;
    }

    public String formation() {
        return formation;
    }

    public long issuedTick() {
        return issuedTick;
    }

    public static final int ACTION_SPAWN = 0;
    public static final int ACTION_CLEAR = 1;
    /** Issue tick of a payload from a server too old to send one: use the client's own clock. */
    public static final long NO_TICK = -1L;

    /** The channel the payload travels on: 1.16.5 has no payload types, only identifiers. */
    public static final ResourceLocation TYPE =
            new ResourceLocation(OverflightCommon.MOD_ID, "airspace");

    public static AirspacePayload read(FriendlyByteBuf buffer) {
        return new AirspacePayload(buffer);
    }

    public FriendlyByteBuf toBuffer() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        write(buffer);
        return buffer;
    }

    private AirspacePayload(FriendlyByteBuf buffer) {
        this(buffer.readVarInt(), buffer.readUtf(64), buffer.readDouble(), buffer.readDouble(),
                buffer.readVarInt(), buffer.readDouble(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readUtf(16),
                buffer.isReadable() ? buffer.readVarLong() : NO_TICK);
    }

    void write(FriendlyByteBuf buffer) {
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
}
