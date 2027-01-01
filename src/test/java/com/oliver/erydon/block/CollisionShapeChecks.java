package com.oliver.erydon.block;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

/** Compare the resolved movement shape with the original physical geometry. */
public final class CollisionShapeChecks {
    private CollisionShapeChecks() { }

    public static void check(VoxelShape original, VoxelShape collision) {
        if (original.toAabbs().size() <= 50) {
            // FerriteCore can intern a geometrically identical VoxelShape during cache initialization.
            // ERYDON itself must still return the original simple shape without any approximation.
            if (original != collision && (!FabricLoader.getInstance().isModLoaded("ferritecore")
                    || CollisionShapeBudget.limit(original) != original
                    || !original.toAabbs().equals(collision.toAabbs())
                    || Shapes.joinIsNotEmpty(original, collision, BooleanOp.NOT_SAME))) {
                throw new AssertionError("Simple collision lost its shared shape or changed geometry");
            }
            return;
        }
        if (collision.toAabbs().size() > 50 || collision.isEmpty()
                || !collision.bounds().equals(original.bounds())
                || Shapes.joinIsNotEmpty(original, collision, BooleanOp.ONLY_FIRST)) {
            throw new AssertionError("Collision exceeded 50 boxes, changed bounds or lost solid geometry");
        }
    }
}
