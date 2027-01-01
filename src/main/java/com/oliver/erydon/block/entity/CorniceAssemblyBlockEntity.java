package com.oliver.erydon.block.entity;

import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.block.CoverBlock;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachmentBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;

/** No ticker or per-frame renderer: chunks consume the immutable contents attachment. */
public final class CorniceAssemblyBlockEntity extends BlockEntity implements RenderAttachmentBlockEntity {
    private volatile CorniceAssembly.Contents contents = CorniceAssembly.EMPTY;
    private volatile Snapshot snapshot;
    private record Snapshot(CorniceAssembly.Contents local, BlockState basis, CorniceAssembly.Contents world) { }

    public CorniceAssemblyBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.corniceAssembly(), pos, state);
    }

    public CorniceAssembly.Contents contents() { return contents; }

    public CorniceAssembly.Contents worldContents(BlockState state) {
        CorniceAssembly.Contents local = contents;
        Snapshot cached = snapshot;
        if (cached != null && cached.local == local && cached.basis == state) return cached.world;
        CorniceAssembly.Contents result = CorniceAssembly.toWorld(local, state);
        snapshot = new Snapshot(local, state, result);
        return result;
    }

    public void setContents(CorniceAssembly.Contents worldBasis) {
        CorniceAssembly.Contents replacement = CorniceAssembly.toLocal(worldBasis, getBlockState());
        if (replacement.equals(contents)) return;
        contents = replacement;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override public Object getRenderAttachmentData() { return worldContents(getBlockState()); }

    @Override protected void saveAdditional(CompoundTag nbt, net.minecraft.core.HolderLookup.Provider registries) {
        super.saveAdditional(nbt, registries);
        nbt.putInt("Version", 1);
        ListTag cornices = new ListTag();
        for (BlockState part : contents.cornices()) cornices.add(NbtUtils.writeBlockState(part));
        nbt.put("Cornices", cornices);
        if (contents.cover() != null) nbt.put("Cover", NbtUtils.writeBlockState(contents.cover()));
    }

    @Override public void loadAdditional(CompoundTag nbt, net.minecraft.core.HolderLookup.Provider registries) {
        super.loadAdditional(nbt, registries);
        ArrayList<BlockState> parts = new ArrayList<>();
        ListTag list = nbt.getList("Cornices", Tag.TAG_COMPOUND);
        for (int index = 0; index < Math.min(list.size(), CorniceAssembly.MAX_CORNICES); index++) {
            BlockState part = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), list.getCompound(index));
            if (part.getBlock() instanceof CorniceBlock) parts.add(part);
        }
        BlockState cover = nbt.contains("Cover", Tag.TAG_COMPOUND)
                ? NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), nbt.getCompound("Cover")) : null;
        contents = new CorniceAssembly.Contents(parts, cover != null && cover.getBlock() instanceof CoverBlock ? cover : null);
        if (level != null && level.isClientSide) CorniceAssembly.redraw(level, worldPosition);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
}
