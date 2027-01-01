package com.oliver.erydon.client.model;

import com.oliver.erydon.client.pom.ColumnMeshNormalTransport;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ColumnMeshProjectionTest {
    @Test void preparedProjectionMatchesPerQuadSelectionAcrossTagsAndPassiveFamilies() {
        for (String path : new String[]{"aganite_column_circular_double", "aganite_column_circular_pilaster",
                "aganite_ektabron", "aganite_cornice_georgian", "aganite_coping_georgian",
                "aganite_coping_georgian_grand", "aganite_slope", "aganite_block", "aganite_stairs_spiral_large"}) {
            for (String namespace : new String[]{"erydon", "other"}) {
                ResourceLocation block = ResourceLocation.fromNamespaceAndPath(namespace, path);
                var prepared = SynapheiaProjection.forBlock(block);
                for (var lighting : Direction.values()) for (var plane : Direction.values()) {
                    for (int tag : new int[]{0, -1, ColumnMeshNormalTransport.tag() | 7,
                            ColumnMeshNormalTransport.tag(plane), CopingTexturePlane.tag(plane),
                            CopingTexturePlane.corniceTag(plane)}) {
                        for (var authored : new Direction[]{null, lighting.getOpposite()}) {
                            assertEquals(SynapheiaRepeatBakedModel.repeatProjectionFace(block, lighting, authored, tag),
                                    SynapheiaProjection.face(block, prepared, lighting, authored, tag));
                        }
                    }
                }
            }
        }
    }

    @Test void columnsKeepTheirSourcePlaneAcrossLightingFaceTies() {
        for (String path : new String[]{"aganite_column_circular_double", "aganite_aged_column_circular_double"}) {
            ResourceLocation column = ResourceLocation.fromNamespaceAndPath("erydon", path);
            for (Direction lighting : Direction.values()) for (Direction plane : Direction.values()) {
                assertEquals(plane, SynapheiaRepeatBakedModel.repeatProjectionFace(
                        column, lighting, lighting.getOpposite(), ColumnMeshNormalTransport.tag(plane)));
            }
        }
    }

    @Test void foreignFamiliesAndMalformedTagsRetainOrdinaryProjection() {
        for (ResourceLocation id : new ResourceLocation[]{ResourceLocation.fromNamespaceAndPath("minecraft", "stone"),
                ResourceLocation.fromNamespaceAndPath("other", "aganite_column_circular_double"),
                ResourceLocation.fromNamespaceAndPath("erydon", "aganite_column_circular"),
                ResourceLocation.fromNamespaceAndPath("erydon", "aganite_block")}) {
            for (Direction plane : Direction.values()) {
                assertEquals(Direction.NORTH, SynapheiaRepeatBakedModel.repeatProjectionFace(
                        id, Direction.NORTH, Direction.UP, ColumnMeshNormalTransport.tag(plane)));
            }
        }
        ResourceLocation column = ResourceLocation.fromNamespaceAndPath("erydon", "aganite_column_circular_double");
        for (int tag : new int[]{0, ColumnMeshNormalTransport.tag(), ColumnMeshNormalTransport.tag() | 7,
                ColumnMeshNormalTransport.tag() | 8, 0x0DAE0000, 0x0DAF0000,
                CopingTexturePlane.tag(Direction.UP), CopingTexturePlane.corniceTag(Direction.UP)}) {
            assertEquals(Direction.NORTH, SynapheiaRepeatBakedModel.repeatProjectionFace(
                    column, Direction.NORTH, Direction.UP, tag));
        }
    }

    @Test void copingAndCorniceTexturePlanesRemainIndependent() {
        for (Direction plane : Direction.values()) {
            assertEquals(plane, SynapheiaRepeatBakedModel.repeatProjectionFace(
                    ResourceLocation.fromNamespaceAndPath("erydon", "aganite_coping_georgian"), Direction.NORTH, Direction.NORTH,
                    CopingTexturePlane.tag(plane)));
            assertEquals(plane, SynapheiaRepeatBakedModel.repeatProjectionFace(
                    ResourceLocation.fromNamespaceAndPath("erydon", "aganite_cornice_georgian"), Direction.NORTH, Direction.NORTH,
                    CopingTexturePlane.corniceTag(plane)));
        }
    }
}
