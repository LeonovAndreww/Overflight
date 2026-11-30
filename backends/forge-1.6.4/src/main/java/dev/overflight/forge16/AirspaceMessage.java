package dev.overflight.forge16;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;

import net.minecraft.network.packet.Packet250CustomPayload;

import dev.overflight.core.traffic.AirspaceLog;

/**
 * What a server tells its clients about the sky: only the request for a hand-placed flight (type, place, heading),
 * from which each client builds the same flight. Ambient traffic follows from the dimension and the clock and never
 * travels. The request carries the server tick it was issued at, so a player who logs in later and gets it replayed
 * builds the same flights as everyone who saw it live. Travels as a custom payload on {@link AirspaceNet#CHANNEL}.
 */
public final class AirspaceMessage {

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

    /** Null for a payload that does not parse. */
    public static AirspaceMessage read(byte[] data) {
        if (data == null) {
            return null;
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        AirspaceMessage message = new AirspaceMessage();
        try {
            message.action = in.readInt();
            message.typeId = in.readUTF();
            message.overX = in.readDouble();
            message.overZ = in.readDouble();
            message.flightLevel = in.readInt();
            message.headingDeg = in.readDouble();
            message.condition = in.readInt();
            message.count = in.readInt();
            message.formation = in.readUTF();
            try {
                message.issuedTick = in.readLong();
            } catch (EOFException e) {
                message.issuedTick = NO_TICK;
            }
            return message;
        } catch (IOException e) {
            return null;
        }
    }

    public Packet250CustomPayload toPacket() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        try {
            out.writeInt(action);
            out.writeUTF(typeId);
            out.writeDouble(overX);
            out.writeDouble(overZ);
            out.writeInt(flightLevel);
            out.writeDouble(headingDeg);
            out.writeInt(condition);
            out.writeInt(count);
            out.writeUTF(formation);
            out.writeLong(issuedTick);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return new Packet250CustomPayload(AirspaceNet.CHANNEL, bytes.toByteArray());
    }
}
