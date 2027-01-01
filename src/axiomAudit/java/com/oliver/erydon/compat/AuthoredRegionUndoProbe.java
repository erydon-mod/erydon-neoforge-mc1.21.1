package com.oliver.erydon.compat;

import com.moulberry.axiom.collections.PositionSet;
import com.moulberry.axiom.restrictions.AxiomPermission;
import com.moulberry.axiom.restrictions.AxiomPermissionSet;
import com.moulberry.axiom.restrictions.ClientRestrictions;
import com.moulberry.axiom.utils.RegionHelper;
import com.moulberry.axiom.world_modification.Dispatcher;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;

import java.util.EnumSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Native Axiom fill and undo, including the controls of cells replaced by ordinary stone. */
public final class AuthoredRegionUndoProbe {
    private AuthoredRegionUndoProbe() {}

    public static CompletableFuture<Void> start(Minecraft client, BlockPos origin) {
        var permissions = ClientRestrictions.permissions;
        var read = AxiomPermission.CHUNK_REQUESTBLOCKENTITY;
        if (!permissions.contains(read)) {
            return CompletableFuture.failedFuture(new AssertionError("Audit client must start with block data read permission"));
        }
        var allowed = EnumSet.allOf(AxiomPermission.class);
        allowed.removeIf(permission -> permission == AxiomPermission.ALL || permission == read || !permissions.contains(permission));
        var restricted = new AxiomPermissionSet(allowed, EnumSet.complementOf(allowed));
        return CompletableFuture.runAsync(() -> ClientRestrictions.permissions = restricted, client)
                .thenComposeAsync(ignored -> fillAndUndo(client, origin, false), client)
                .whenCompleteAsync((ignored, error) -> ClientRestrictions.permissions = permissions, client)
                .thenComposeAsync(ignored -> fillAndUndo(client, origin, true), client);
    }

    private static CompletableFuture<Void> fillAndUndo(Minecraft client, BlockPos origin, boolean restoreControls) {
        var server = client.getSingleplayerServer();
        var world = server.getLevel(client.level.dimension());
        var cells = AuthoredSettingsFixture.fixture();
        var selection = new PositionSet();
        for (BlockPos offset : cells.keySet()) {
            BlockPos pos = origin.offset(offset);
            selection.add(pos.getX(), pos.getY(), pos.getZ());
        }
        BooleanSupplier restored = () -> cells.entrySet().stream().allMatch(entry ->
                client.level.getBlockState(origin.offset(entry.getKey())).is(entry.getValue().getBlock()));
        var deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
        return server.submit(() -> AuthoredSettingsFixture.seed(world, origin))
                .thenComposeAsync(ignored -> await(client, restored, deadline), client)
                .thenComposeAsync(ignored -> {
                    int before = Dispatcher.getHistoryPosition(false);
                    RegionHelper.pushPositionSetRegionChange(selection, Blocks.STONE.defaultBlockState(), origin,
                            "Authored settings fill", 0);
                    return await(client, () -> Dispatcher.getHistoryPosition(false) > before && cells.keySet().stream()
                                    .allMatch(offset -> client.level.getBlockState(origin.offset(offset)).is(Blocks.STONE)), deadline)
                            .thenCompose(done -> server.submit(() -> AuthoredSettingsFixture.verifyCleared(world, origin)))
                            .thenComposeAsync(done -> {
                                Dispatcher.setHistoryPosition(before);
                                return await(client, () -> Dispatcher.getHistoryPosition(false) == before && restored.getAsBoolean(), deadline);
                            }, client);
                }, client).thenCompose(ignored -> server.submit(() -> {
                    if (restoreControls) AuthoredSettingsFixture.verify(world, origin, Rotation.NONE);
                    else AuthoredSettingsFixture.verifyRestoredWithoutControls(world, origin);
                    System.out.println("ERYDON_AXIOM_FILL_UNDO_OK readPermission=" + restoreControls + " cells=" + cells.size());
                }));
    }

    private static CompletableFuture<Void> await(Minecraft client, BooleanSupplier ready, long deadline) {
        if (ready.getAsBoolean()) return CompletableFuture.completedFuture(null);
        if (System.nanoTime() > deadline) return CompletableFuture.failedFuture(new AssertionError("Axiom fill/undo timed out"));
        return CompletableFuture.runAsync(() -> {}, CompletableFuture.delayedExecutor(150, TimeUnit.MILLISECONDS, client))
                .thenCompose(ignored -> await(client, ready, deadline));
    }
}
