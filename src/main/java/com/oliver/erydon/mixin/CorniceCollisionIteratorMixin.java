package com.oliver.erydon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.LoadedInteractionView;
import com.oliver.erydon.block.CorniceSlopePlacement;
import com.oliver.erydon.block.LightBlock;
import com.oliver.erydon.block.SlopeVerticalBlock;
import com.oliver.erydon.block.SlopeVerticalShallowBroadBlock;
import com.oliver.erydon.block.SlopeVerticalShallowNarrowBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayDeque;
import java.util.AbstractMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/** Discover attached overhangs through slope cells vanilla already visits; never expand every collision query. */
@Mixin(BlockCollisions.class)
public abstract class CorniceCollisionIteratorMixin<T> {
    @Shadow @Final private AABB box;
    @Shadow @Final private VoxelShape entityShape;
    @Shadow @Final private CollisionGetter collisionGetter;
    @Shadow @Final private CollisionContext context;
    @Shadow @Final private boolean onlySuffocatingBlocks;
    @Shadow @Final private BiFunction<BlockPos.MutableBlockPos, VoxelShape, T> resultProvider;
    @Unique private ArrayDeque<Map.Entry<BlockPos, BlockState>> erydon$corniceOwners;
    @Unique private Set<Long> erydon$queuedCornices;
    @Unique private BlockPos.MutableBlockPos erydon$extraPos;

    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/world/level/block/Block;)Z"))
    private boolean erydon$admitCorniceCorners(BlockState state, Block block, Operation<Boolean> original) {
        return original.call(state, block) || block == Blocks.MOVING_PISTON
                && (CorniceAssembly.isOwner(state) || state.getBlock() instanceof LightBlock);
    }

    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/BlockGetter;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState erydon$discoverAttachedOwners(BlockGetter chunk, BlockPos supportPos, Operation<BlockState> original) {
        BlockState support = original.call(chunk, supportPos);
        Block block = support.getBlock();
        if (!CorniceSlopePlacement.candidate(support)) return support;
        if (supportPos.getY() + 1 <= box.minY || supportPos.getY() + .25 >= box.maxY) return support;
        // Lighting and other asynchronous ServerWorld readers must not request additional chunks.
        if (collisionGetter instanceof ServerLevel server && !server.getServer().isSameThread()) return support;
        for (Direction outward : Direction.Plane.HORIZONTAL) {
            if (CorniceSlopePlacement.shapeFor(support, outward) == null) continue;
            BlockPos owner = supportPos.relative(outward);
            if (erydon$insideVanillaRange(owner)) continue;
            int chunkX = SectionPos.blockToSectionCoord(owner.getX());
            int chunkZ = SectionPos.blockToSectionCoord(owner.getZ());
            BlockGetter ownerChunk = collisionGetter instanceof ServerLevel server
                    ? server.getChunkSource().getChunkNow(chunkX, chunkZ)
                    : collisionGetter.getChunkForCollisions(chunkX, chunkZ);
            if (ownerChunk == null) continue;
            BlockState state = ownerChunk.getBlockState(owner);
            if (!CorniceAssembly.isOwner(state) || onlySuffocatingBlocks && !state.isSuffocating(ownerChunk, owner)) continue;
            boolean attached = false;
            for (BlockState part : CorniceAssembly.contents(ownerChunk, owner).cornices()) {
                if (part.getValue(CorniceBlock.SHAPE).isAngled()
                        && CorniceSlopePlacement.supportPos(part, owner).equals(supportPos)
                        && CorniceSlopePlacement.matches(support, part)) attached = true;
            }
            if (!attached) continue;
            if (erydon$corniceOwners == null) {
                erydon$corniceOwners = new ArrayDeque<>();
                erydon$queuedCornices = new HashSet<>();
                erydon$extraPos = new BlockPos.MutableBlockPos();
            }
            if (erydon$queuedCornices.add(owner.asLong()))
                erydon$corniceOwners.add(new AbstractMap.SimpleImmutableEntry<>(owner, state));
        }
        return support;
    }

    @Inject(method = "computeNext", at = @At("HEAD"), cancellable = true)
    private void erydon$emitQueuedOwners(CallbackInfoReturnable<T> callback) {
        T extra = erydon$nextOwner();
        if (extra != null) callback.setReturnValue(extra);
    }

    @WrapOperation(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/BlockCollisions;endOfData()Ljava/lang/Object;"))
    private T erydon$ownersBeforeEnd(BlockCollisions<T> iterator, Operation<T> original) {
        // Calling vanilla endOfData first would mark AbstractIterator DONE and hide a queued result.
        T extra = erydon$nextOwner();
        return extra != null ? extra : original.call(iterator);
    }

    @Unique private boolean erydon$insideVanillaRange(BlockPos owner) {
        return owner.getX() >= Mth.floor(box.minX - 1e-7) - 1
                && owner.getX() <= Mth.floor(box.maxX + 1e-7) + 1
                && owner.getY() >= Mth.floor(box.minY - 1e-7) - 1
                && owner.getY() <= Mth.floor(box.maxY + 1e-7) + 1
                && owner.getZ() >= Mth.floor(box.minZ - 1e-7) - 1
                && owner.getZ() <= Mth.floor(box.maxZ + 1e-7) + 1;
    }

    @Unique private T erydon$nextOwner() {
        if (erydon$corniceOwners == null) return null;
        while (!erydon$corniceOwners.isEmpty()) {
            var extra = erydon$corniceOwners.removeFirst();
            BlockPos owner = extra.getKey();
            VoxelShape shape = extra.getValue().getCollisionShape(LoadedInteractionView.of(collisionGetter), owner, context)
                    .move(owner.getX(), owner.getY(), owner.getZ());
            if (!shape.isEmpty() && Shapes.joinIsNotEmpty(shape, entityShape, BooleanOp.AND)) {
                erydon$extraPos.set(owner.getX(), owner.getY(), owner.getZ());
                return resultProvider.apply(erydon$extraPos, shape);
            }
        }
        return null;
    }
}
