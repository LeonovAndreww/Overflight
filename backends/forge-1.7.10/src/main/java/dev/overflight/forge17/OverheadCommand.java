package dev.overflight.forge17;

import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;

/**
 * A command given with "run", waiting for its aircraft. It runs with the name and the rights of whoever gave it, but
 * from the place it was given at: a player is somewhere else by then.
 */
final class OverheadCommand implements ICommandSender {

    private final ICommandSender giver;
    private final ChunkCoordinates at;
    private final int dimension;
    private final String command;

    OverheadCommand(ICommandSender giver, String command) {
        this.giver = giver;
        this.at = new ChunkCoordinates(giver.getPlayerCoordinates());
        this.dimension = giver.getEntityWorld().provider.dimensionId;
        this.command = command;
    }

    void run() {
        // A console or a command block has not moved, and the game treats them in their own ways.
        boolean moved = giver instanceof EntityPlayer || !at.equals(giver.getPlayerCoordinates());
        MinecraftServer.getServer().getCommandManager().executeCommand(moved ? this : giver, command);
    }

    @Override
    public String getCommandSenderName() {
        return giver.getCommandSenderName();
    }

    @Override
    public IChatComponent func_145748_c_() {
        return giver.func_145748_c_();
    }

    @Override
    public void addChatMessage(IChatComponent message) {
        giver.addChatMessage(message);
    }

    @Override
    public boolean canCommandSenderUseCommand(int permissionLevel, String name) {
        return giver.canCommandSenderUseCommand(permissionLevel, name);
    }

    @Override
    public ChunkCoordinates getPlayerCoordinates() {
        return new ChunkCoordinates(at);
    }

    /** Looked up each time: Forge may have unloaded the dimension and loaded it anew. */
    @Override
    public World getEntityWorld() {
        return MinecraftServer.getServer().worldServerForDimension(dimension);
    }
}
