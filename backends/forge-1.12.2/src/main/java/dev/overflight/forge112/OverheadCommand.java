package dev.overflight.forge112;

import javax.annotation.Nullable;

import net.minecraft.command.CommandResultStats;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.world.World;

/**
 * A command given with "run", waiting for its aircraft. It runs with the name and the rights of whoever gave it, but
 * from the place it was given at: a player is somewhere else by then.
 */
final class OverheadCommand implements ICommandSender {

    private final MinecraftServer server;
    private final ICommandSender giver;
    private final BlockPos at;
    private final Vec3d exactlyAt;
    private final int dimension;
    private final String command;

    OverheadCommand(MinecraftServer server, ICommandSender giver, String command) {
        this.server = server;
        this.giver = giver;
        this.at = giver.getPosition().toImmutable();
        this.exactlyAt = giver.getPositionVector();
        this.dimension = giver.getEntityWorld().provider.getDimension();
        this.command = command;
    }

    void run() {
        // A console or a command block has not moved, and the game treats them in their own ways. /execute leaves the
        // position alone but follows its player to another dimension.
        boolean moved = giver instanceof EntityPlayer || !at.equals(giver.getPosition())
            || giver.getEntityWorld().provider.getDimension() != dimension;
        server.getCommandManager().executeCommand(moved ? this : giver, command);
    }

    @Override
    public String getName() {
        return giver.getName();
    }

    @Override
    public ITextComponent getDisplayName() {
        return giver.getDisplayName();
    }

    @Override
    public void sendMessage(ITextComponent message) {
        giver.sendMessage(message);
    }

    @Override
    public boolean canUseCommand(int permissionLevel, String name) {
        return giver.canUseCommand(permissionLevel, name);
    }

    @Override
    public BlockPos getPosition() {
        return at;
    }

    @Override
    public Vec3d getPositionVector() {
        return exactlyAt;
    }

    /** Looked up each time: Forge may have unloaded the dimension and loaded it anew. */
    @Override
    public World getEntityWorld() {
        return server.getWorld(dimension);
    }

    @Nullable
    @Override
    public Entity getCommandSenderEntity() {
        return giver.getCommandSenderEntity();
    }

    @Override
    public boolean sendCommandFeedback() {
        return giver.sendCommandFeedback();
    }

    /** Dropped: the order's own results were counted when it was given. */
    @Override
    public void setCommandStat(CommandResultStats.Type type, int amount) {}

    @Override
    public MinecraftServer getServer() {
        return server;
    }
}
