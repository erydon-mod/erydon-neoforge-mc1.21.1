package com.oliver.erydon.block.entity;

import com.oliver.erydon.block.ArchLayerBlock;
import com.oliver.erydon.block.ArchLayerBlock.Cell;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachmentBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.BlockPos;

/**
 * Four local cell coordinates avoid multiplying every full arch arrangement by
 * eight depths. Only structural edits write them. No ticker or entity renderer.
 */
public final class ArchLayerBlockEntity extends BlockEntity implements RenderAttachmentBlockEntity {
    private volatile Cell cell;
    private volatile Snapshot snapshot;
    private record Snapshot(Cell cell, BlockState owner, BlockState model) {}

    public ArchLayerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.archLayer(), pos, state);
    }

    public boolean assigned() { return cell != null; }

    public void setCell(Cell next) {
        if (next.equals(cell)) return;
        cell = next;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public BlockState sourceState(BlockState state) {
        var current = cell;
        var cached = snapshot;
        if (cached != null && current == cached.cell && state == cached.owner) return cached.model;
        var model = ((ArchLayerBlock) state.getBlock()).sourceState(state, current == null ? Cell.SINGLE : current);
        snapshot = new Snapshot(current, state, model);
        return model;
    }

    @Override public Object getRenderAttachmentData() { return sourceState(getBlockState()); }

    @Override protected void saveAdditional(CompoundTag nbt, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        var current = cell;
        if (current != null) nbt.putIntArray("Cell", new int[]{current.width(), current.height(), current.x(), current.row()});
    }

    @Override public void loadAdditional(CompoundTag nbt, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(nbt, registries);
        int[] data = nbt.getIntArray("Cell");
        Cell saved = data.length == 4 ? new Cell(data[0], data[1], data[2], data[3]) : null;
        cell = saved != null && saved.valid() ? saved : null;
        if (level != null && level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
}
