package dev.overflight.forge112;

import dev.overflight.core.traffic.AirspaceLog;
import io.netty.buffer.ByteBuf;

import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;

/**
 * What a server tells its clients about the sky: only the request for a hand-placed flight (type, place, heading),
 * from which each client builds the same flight. Ambient traffic follows from the dimension and the clock and never
 * travels. The request carries the server tick it was issued at, so a player who logs in later and gets it replayed
 * builds the same flights as everyone who saw it live.
 */
public class AirspaceMessage implements IMessage {

    public static final int ACTION_SPAWN = 0;
    public static final int ACTION_CLEAR = 1;
    /** Issue tick of a message from a server too old to send one: the client uses its own clock. */
    public static final long NO_TICK = -1L;

    public int action;
    public String typeId = "";
    public double overX;
    public double overZ;
    public int flightLevel;
    public double headingDeg;
    public int condition;
    public int count = 1;
    public String formation = "line";
    /** Total world time on the server when the operator asked, or {@link #NO_TICK}. */
    public long issuedTick = NO_TICK;

    /** Required by the network wrapper. */
    public AirspaceMessage() {}

    public static AirspaceMessage clearAll() {
        AirspaceMessage message = new AirspaceMessage();
        message.action = ACTION_CLEAR;
        return message;
    }

    /** A logged request, as it is replayed to a player who logs in later. */
    public static AirspaceMessage spawn(AirspaceLog.Request request) {
        AirspaceMessage message = new AirspaceMessage();
        message.action = ACTION_SPAWN;
        message.typeId = request.typeId;
        message.overX = request.overX;
        message.overZ = request.overZ;
        message.flightLevel = request.flightLevel;
        message.headingDeg = request.headingDeg;
        message.condition = request.condition;
        message.count = request.count;
        message.formation = request.formation;
        message.issuedTick = request.issuedTick;
        return message;
    }

    public AirspaceLog.Request toRequest() {
        return new AirspaceLog.Request(typeId, overX, overZ, flightLevel, headingDeg, condition, count, formation,
            issuedTick);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        action = buf.readInt();
        typeId = ByteBufUtils.readUTF8String(buf);
        overX = buf.readDouble();
        overZ = buf.readDouble();
        flightLevel = buf.readInt();
        headingDeg = buf.readDouble();
        condition = buf.readInt();
        count = buf.readInt();
        formation = ByteBufUtils.readUTF8String(buf);
        issuedTick = buf.isReadable() ? buf.readLong() : NO_TICK;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(action);
        ByteBufUtils.writeUTF8String(buf, typeId);
        buf.writeDouble(overX);
        buf.writeDouble(overZ);
        buf.writeInt(flightLevel);
        buf.writeDouble(headingDeg);
        buf.writeInt(condition);
        buf.writeInt(count);
        ByteBufUtils.writeUTF8String(buf, formation);
        buf.writeLong(issuedTick);
    }
}
