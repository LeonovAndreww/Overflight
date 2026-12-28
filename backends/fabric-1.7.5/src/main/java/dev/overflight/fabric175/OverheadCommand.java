package dev.overflight.fabric175;

import net.minecraft.command.CommandSource;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * A command given with "run", waiting for its aircraft. It runs with the name and the rights of whoever gave it, but
 * from the place it was given at: a player is somewhere else by then.
 */
final class OverheadCommand implements CommandSource {

    private final CommandSource giver;
    private final BlockPos at;
    private final int dimension;
    private final String command;

    OverheadCommand(CommandSource giver, String command) {
        this.giver = giver;
        this.at = new BlockPos(giver.getPosition());
        this.dimension = giver.getWorld().dimension.dimensionType;
        this.command = command;
    }

    void run() {
        // A console or a command block has not moved, and the game treats them in their own ways.
        boolean moved = giver instanceof PlayerEntity || !at.equals(giver.getPosition());
        MinecraftServer.getServer().getCommandManager().execute(moved ? this : giver, command);
    }

    @Override
    public String getTranslationKey() {
        return giver.getTranslationKey();
    }

    @Override
    public Text getName() {
        return giver.getName();
    }

    @Override
    public void sendMessage(Text message) {
        giver.sendMessage(message);
    }

    @Override
    public boolean canUseCommand(int permissionLevel, String name) {
        return giver.canUseCommand(permissionLevel, name);
    }

    @Override
    public BlockPos getPosition() {
        return new BlockPos(at);
    }

    /** Looked up each time: the server owns its worlds, a waiting command does not. */
    @Override
    public World getWorld() {
        return MinecraftServer.getServer().getWorld(dimension);
    }
}
