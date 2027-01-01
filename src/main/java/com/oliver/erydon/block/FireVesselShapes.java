package com.oliver.erydon.block;

import com.google.gson.JsonObject;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.ArrayList;

/** One pair per model, shared by every stone. Flame and oil can be picked but carry no weight. */
record FireVesselShapes(VoxelShape body, VoxelShape outline) {
    static FireVesselShapes load(String name) {
        String model = "light/fire/" + name;
        VoxelShape body = AuthoredModelShape.load(model, part ->
                !isFlame(part) && part.getAsJsonObject("faces").size() > 1);
        VoxelShape flame = AuthoredModelShape.load(model, FireVesselShapes::isFlame);
        VoxelShape oil = AuthoredModelShape.load(model, part -> part.getAsJsonObject("faces").size() == 1);
        return new FireVesselShapes(body, Shapes.or(body, flame, oilSurface(oil)));
    }

    private static boolean isFlame(JsonObject part) { return part.get("name").getAsString().equals("fire"); }

    // The one-sided oil sprite is round inside its square UV rectangle. Keep the corners open.
    private static VoxelShape oilSurface(VoxelShape decal) {
        var bounds = decal.bounds();
        var center = bounds.getCenter();
        double radiusX = bounds.getXsize() / 2, radiusZ = bounds.getZsize() / 2;
        int rows = (int) Math.ceil(bounds.getZsize() * 32);
        var boxes = new ArrayList<double[]>(rows);
        for (int row = 0; row < rows; row++) {
            double z0 = bounds.minZ + row * bounds.getZsize() / rows;
            double z1 = bounds.minZ + (row + 1) * bounds.getZsize() / rows;
            double distance = Math.max(0, Math.max(z0 - center.z, center.z - z1)) / radiusZ;
            double width = radiusX * Math.sqrt(Math.max(0, 1 - distance * distance));
            boxes.add(new double[]{center.x - width, bounds.maxY - 1.0 / 512, z0,
                    center.x + width, bounds.maxY, z1});
        }
        return AlcoveVoxelShapes.fromBoxes(boxes);
    }

    FireVesselShapes rotateClockwise() {
        return new FireVesselShapes(AuthoredModelShape.rotateClockwise(body), AuthoredModelShape.rotateClockwise(outline));
    }
}
