package com.oliver.erydon.client.model;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

final class AxiomFallbackQuads {
    private AxiomFallbackQuads() {
    }

    static List<BakedQuad> collect(BakedModel model, Direction requestedFace, RandomSource random) {
        return collect(model, 0, requestedFace, random);
    }

    static List<BakedQuad> collectColumn(BakedModel model, int degrees, Direction requestedFace, RandomSource random) {
        if (degrees == 0) return collect(model, requestedFace, random);
        if (degrees != 45) throw new IllegalArgumentException("Unexpected column orientation: " + degrees);
        // Rotated geometry may overhang the block and must never be neighbour-culled.
        // Return it once in the unculled bucket, matching the Fabric render path.
        if (requestedFace != null) return List.of();
        List<BakedQuad> result = new ArrayList<>();
        for (BakedQuad quad : collect(model, null, random)) {
            result.add(rotateColumnDiagonal(quad));
        }
        return result;
    }

    static BakedQuad rotateColumnDiagonal(BakedQuad quad) {
        int[] data = quad.getVertices().clone();
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 8;
            float x = Float.intBitsToFloat(data[offset]) - 0.5F;
            float z = Float.intBitsToFloat(data[offset + 2]) - 0.5F;
            data[offset] = Float.floatToRawIntBits(0.5F + WorldAlignedYRotation.diagonalX(x, z));
            data[offset + 2] = Float.floatToRawIntBits(0.5F + WorldAlignedYRotation.diagonalZ(x, z));
            int normal = data[offset + 7];
            float nx = (byte) normal / 127.0F;
            float nz = (byte) (normal >> 16) / 127.0F;
            int rx = Math.round(WorldAlignedYRotation.diagonalX(nx, nz) * 127.0F) & 255;
            int rz = Math.round(WorldAlignedYRotation.diagonalZ(nx, nz) * 127.0F) & 255;
            data[offset + 7] = (normal & 0xFF00FF00) | rx | (rz << 16);
        }
        Direction source = quad.getDirection();
        Direction face = source == null ? null : Direction.getNearest(
                WorldAlignedYRotation.diagonalX(source.getStepX(), source.getStepZ()),
                source.getStepY(),
                WorldAlignedYRotation.diagonalZ(source.getStepX(), source.getStepZ()));
        return HorizontalUvLock.projectFlatHorizontal(new BakedQuad(
                data, quad.getTintIndex(), face, quad.getSprite(), quad.isShade()));
    }

    static List<BakedQuad> collect(BakedModel model, int degrees, Direction requestedFace, RandomSource random) {
        return collect(model, 0, degrees, requestedFace, random);
    }

    static List<BakedQuad> collect(BakedModel model, int xDegrees, int yDegrees, Direction requestedFace, RandomSource random) {
        if (model == null) {
            return List.of();
        }

        List<BakedQuad> quads = new ArrayList<>();
        add(quads, model, xDegrees, yDegrees, requestedFace, random);
        return quads;
    }

    static void add(List<BakedQuad> quads, BakedModel model, int degrees, Direction requestedFace, RandomSource random) {
        add(quads, model, 0, degrees, requestedFace, random, false);
    }

    static void add(List<BakedQuad> quads,
                    BakedModel model,
                    int degrees,
                    Direction requestedFace,
                    RandomSource random,
                    boolean lockHorizontalUv) {
        add(quads, model, 0, degrees, requestedFace, random, lockHorizontalUv);
    }

    static void add(List<BakedQuad> quads, BakedModel model, int xDegrees, int yDegrees, Direction requestedFace, RandomSource random) {
        add(quads, model, xDegrees, yDegrees, requestedFace, random, false);
    }

    private static void add(List<BakedQuad> quads,
                            BakedModel model,
                            int xDegrees,
                            int yDegrees,
                            Direction requestedFace,
                            RandomSource random,
                            boolean lockHorizontalUv) {
        add(quads, model, xDegrees, yDegrees, requestedFace, random, lockHorizontalUv, null);
    }

    static void addWithState(List<BakedQuad> quads, BakedModel model, BlockState state,
                             int degrees, Direction requestedFace, RandomSource random, boolean lockHorizontalUv) {
        add(quads, model, 0, degrees, requestedFace, random, lockHorizontalUv, state);
    }

    private static void add(List<BakedQuad> quads, BakedModel model, int xDegrees, int yDegrees,
                             Direction requestedFace, RandomSource random, boolean lockHorizontalUv, BlockState state) {
        if (model == null) {
            return;
        }

        BlockModelRotation rotation = BlockModelRotation.by(xDegrees, yDegrees);
        int yTurns = Math.floorMod(yDegrees / 90, 4);
        if (requestedFace == null) {
            addSourceQuads(quads, model, null, rotation, yTurns, lockHorizontalUv, random, state);
            for (Direction face : Direction.values()) {
                addSourceQuads(quads, model, face, rotation, yTurns, lockHorizontalUv, random, state);
            }
            return;
        }

        addSourceQuads(quads, model, inverseMapFace(requestedFace, rotation), rotation,
                yTurns, lockHorizontalUv, random, state);
    }

    static List<BakedQuad> filterByFace(List<BakedQuad> quads, Direction requestedFace) {
        if (requestedFace == null) {
            return quads;
        }

        List<BakedQuad> filtered = new ArrayList<>();
        for (BakedQuad quad : quads) {
            if (quad.getDirection() == requestedFace) {
                filtered.add(quad);
            }
        }
        return filtered;
    }

    private static void addSourceQuads(List<BakedQuad> quads,
                                       BakedModel model,
                                       Direction sourceFace,
                                       BlockModelRotation rotation,
                                       int yTurns,
                                       boolean lockHorizontalUv,
                                       RandomSource random,
                                       BlockState state) {
        for (BakedQuad quad : model.getQuads(state, sourceFace, random)) {
            BakedQuad transformed = rotation == BlockModelRotation.X0_Y0
                    ? quad
                    : rotate(quad, rotation, yTurns, lockHorizontalUv);
            if (quads instanceof ArchQuadSources.Sources sources) {
                sources.add(transformed, sourceFace == null ? null
                        : rotation.actualRotation().rotate(sourceFace));
            } else {
                quads.add(transformed);
            }
        }
    }

    private static BakedQuad rotate(BakedQuad quad,
                                    BlockModelRotation rotation,
                                    int yTurns,
                                    boolean lockHorizontalUv) {
        int[] data = quad.getVertices().clone();
        Matrix4f matrix = rotation.getRotation().getMatrix();
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 8;
            Vector3f position = new Vector3f(
                    Float.intBitsToFloat(data[offset]) - 0.5F,
                    Float.intBitsToFloat(data[offset + 1]) - 0.5F,
                    Float.intBitsToFloat(data[offset + 2]) - 0.5F);
            matrix.transformPosition(position);
            data[offset] = Float.floatToRawIntBits(position.x + 0.5F);
            data[offset + 1] = Float.floatToRawIntBits(position.y + 0.5F);
            data[offset + 2] = Float.floatToRawIntBits(position.z + 0.5F);
        }

        if (lockHorizontalUv && quad.getDirection() != null && quad.getDirection().getAxis() == Direction.Axis.Y) {
            HorizontalUvLock.apply(data, quad.getSprite(), quad.getDirection(), yTurns);
        }

        Direction face = quad.getDirection() == null ? null : rotation.actualRotation().rotate(quad.getDirection());
        return new BakedQuad(data, quad.getTintIndex(), face, quad.getSprite(), quad.isShade());
    }

    private static Direction inverseMapFace(Direction face, BlockModelRotation rotation) {
        if (face == null) {
            return face;
        }

        for (Direction candidate : Direction.values()) {
            if (rotation.actualRotation().rotate(candidate) == face) {
                return candidate;
            }
        }
        return face;
    }
}
