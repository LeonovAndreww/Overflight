package dev.overflight.fabric175;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import dev.overflight.core.traffic.AirspaceLog;

/**
 * What a server tells its clients about the sky: only the request for a hand-placed flight (type, place, heading),
 * from which each client builds the same flight. Ambient traffic follows from the dimension and the clock and never
 * travels. The request carries the server tick it was issued at, so a player who logs in later and gets it replayed
 * builds the same flights as everyone who saw it live.
 *
 * It travels as a plain custom payload; a client without the mod ignores the channel.
 */
public final class AirspaceMessage {

    public static final String CHANNEL = "overflight";
    public static final int ACTION_SPAWN = 0;
    public static final int ACTION_CLEAR = 1;

    public final int action;
    /** What was asked for; null when the sky is being cleared. */
    public final AirspaceLog.Request request;

    private AirspaceMessage(int action, AirspaceLog.Request request) {
        this.action = action;
        this.request = request;
    }

    static AirspaceMessage clearAll() {
        return new AirspaceMessage(ACTION_CLEAR, null);
    }

    static AirspaceMessage spawn(AirspaceLog.Request request) {
        return new AirspaceMessage(ACTION_SPAWN, request);
    }

    byte[] toBytes() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(action);
            if (request != null) {
                out.writeUTF(request.typeId);
                out.writeDouble(request.overX);
                out.writeDouble(request.overZ);
                out.writeInt(request.flightLevel);
                out.writeDouble(request.headingDeg);
                out.writeInt(request.condition);
                out.writeInt(request.count);
                out.writeUTF(request.formation);
                out.writeLong(request.issuedTick);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e); // a byte array does not fail to be written to
        }
        return bytes.toByteArray();
    }

    /** Reads a payload; throws if it is cut short or not one of ours. */
    static AirspaceMessage fromBytes(byte[] payload) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        int action = in.readByte();
        if (action == ACTION_CLEAR) {
            return clearAll();
        }
        if (action != ACTION_SPAWN) {
            throw new IOException("unknown action " + action);
        }
        // Java evaluates arguments left to right, which is the order they were written in.
        return spawn(new AirspaceLog.Request(in.readUTF(), in.readDouble(), in.readDouble(), in.readInt(),
            in.readDouble(), in.readInt(), in.readInt(), in.readUTF(), in.readLong()));
    }
}
