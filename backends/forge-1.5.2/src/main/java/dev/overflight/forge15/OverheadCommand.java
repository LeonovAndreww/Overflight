package dev.overflight.forge15;

import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;

/**
 * A command given with "run", waiting for its aircraft. It runs with the name and the rights of whoever gave it, but
 * from the place it was given at: a player is somewhere else by then.
 */
final class OverheadCommand implements ICommandSender {

    private final ICommandSender giver;
    private final ChunkCoordinates at;
    private final String command;

    OverheadCommand(ICommandSender giver, String command) {
        this.giver = giver;
        this.at = new ChunkCoordinates(giver.getPlayerCoordinates());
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
    public void sendChatToPlayer(String message) {
        giver.sendChatToPlayer(message);
    }

    @Override
    public boolean canCommandSenderUseCommand(int permissionLevel, String name) {
        return giver.canCommandSenderUseCommand(permissionLevel, name);
    }

    @Override
    public ChunkCoordinates getPlayerCoordinates() {
        return new ChunkCoordinates(at);
    }

    @Override
    public String translateString(String key, Object... args) {
        return giver.translateString(key, args);
    }
}
