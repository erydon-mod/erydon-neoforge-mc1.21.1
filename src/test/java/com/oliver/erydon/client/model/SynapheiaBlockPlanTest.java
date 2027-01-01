package com.oliver.erydon.client.model;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SynapheiaBlockPlanTest {
    @Test
    void compiledPlansMatchTheOrderedSnapshotLookups() {
        ResourceLocation block = id("erydon", "aganite_aged_block");
        ResourceLocation matchedSource = id("erydon", "block/aganite_aged_block");
        ResourceLocation genericSource = id("erydon", "block/aganite_aged_trim");
        SynapheiaManifest.Rule matchedRepeat = rule(
                "matched-repeat", SynapheiaManifest.Method.REPEAT, block,
                Set.of(Direction.UP), Set.of(matchedSource), 36);
        SynapheiaManifest.Rule broadRepeat = rule(
                "broad-repeat", SynapheiaManifest.Method.REPEAT, block,
                Set.of(Direction.values()), Set.of(), 36);
        SynapheiaManifest.Rule overlay = rule(
                "overlay", SynapheiaManifest.Method.OVERLAY_CTM, block,
                Set.of(Direction.UP), Set.of(matchedSource), 47);

        SynapheiaService.Snapshot snapshot = SynapheiaService.publish(
                new SynapheiaManifest.Prepared(
                        List.of(matchedRepeat, broadRepeat, overlay), "test", 1, 2, 1, 1L));
        SynapheiaBlockPlan plan = snapshot.planFor(block);

        assertNotNull(plan);
        assertTrue(plan.hasRepeat());
        assertTrue(plan.hasOverlay());
        assertFalse(plan.hasSourceShapedOverlay());
        assertSame(snapshot.repeatRuleFor(block, Direction.UP, matchedSource),
                plan.repeatRule(Direction.UP, matchedSource));
        assertSame(snapshot.repeatRuleFor(block, Direction.NORTH, genericSource),
                plan.repeatRule(Direction.NORTH, genericSource));
        assertNull(plan.repeatRule(Direction.UP, matchedRepeat.tiles().get(0)));
        assertEquals(snapshot.overlayRulesFor(block, Direction.UP, matchedSource),
                plan.overlayRules(Direction.UP, matchedSource));
        assertEquals(snapshot.overlayRulesFor(block, Direction.NORTH, matchedSource),
                plan.overlayRules(Direction.NORTH, matchedSource));
        assertSame(snapshot.repeatRuleForProjectedGeometry(block, Direction.UP),
                plan.repeatRuleForProjectedGeometry(Direction.UP));
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.plansByBlock().put(id("minecraft", "stone"), plan));
    }

    @Test
    void singleRepeatPlanMatchesTheCommonDirectPath() {
        ResourceLocation block = id("erydon", "aganite_block");
        ResourceLocation source = id("erydon", "block/aganite_block");
        SynapheiaManifest.Rule repeat = rule(
                "single-repeat", SynapheiaManifest.Method.REPEAT, block,
                Set.of(Direction.values()), Set.of(), 36);
        SynapheiaService.Snapshot snapshot = SynapheiaService.publish(
                new SynapheiaManifest.Prepared(List.of(repeat), "test", 1, 1, 0, 1L));
        SynapheiaBlockPlan plan = snapshot.planFor(block);

        assertNotNull(plan);
        assertSame(snapshot.repeatRuleFor(block, Direction.SOUTH, source),
                plan.repeatRule(Direction.SOUTH, source));
        assertNull(plan.repeatRule(Direction.SOUTH, repeat.tiles().get(12)));
        assertFalse(plan.hasOverlay());
    }

    @Test
    void blocksWithTheSameRulesShareCompiledPlanData() {
        ResourceLocation first = id("erydon", "nerium_trim_bronze_stairs");
        ResourceLocation second = id("erydon", "nerium_trim_bronze_slope");
        SynapheiaManifest.Rule template = rule(
                "shared-overlay", SynapheiaManifest.Method.OVERLAY_CTM, first,
                Set.of(Direction.values()), Set.of(), 47);
        SynapheiaManifest.Rule shared = new SynapheiaManifest.Rule(
                template.resourceId(), template.sourcePack(), template.method(),
                template.tiles(), template.faces(), Set.of(first, second),
                template.matchTiles(), template.overlayShape(), template.overlayConnection(),
                template.innerSeams(), template.priority());

        SynapheiaService.Snapshot snapshot = SynapheiaService.publish(
                new SynapheiaManifest.Prepared(List.of(shared), "test", 1, 0, 1, 1L));

        assertTrue(snapshot.planFor(first).sharesRuleDataWith(snapshot.planFor(second)));
    }

    @Test
    void sourceShapedOverlayIsFlaggedWithoutChangingUnitFaceDefaults() {
        ResourceLocation block = id("erydon", "nerium_trim_bronze_stairs");
        SynapheiaManifest.Rule unitOverlay = rule(
                "unit-overlay", SynapheiaManifest.Method.OVERLAY_CTM, block,
                Set.of(Direction.values()), Set.of(), 47);
        SynapheiaManifest.Rule sourceOverlay = new SynapheiaManifest.Rule(
                unitOverlay.resourceId(), unitOverlay.sourcePack(), unitOverlay.method(),
                unitOverlay.tiles(), unitOverlay.faces(), unitOverlay.blocks(),
                unitOverlay.matchTiles(), SynapheiaManifest.OverlayShape.SOURCE,
                unitOverlay.innerSeams(), unitOverlay.priority());

        assertFalse(SynapheiaBlockPlan.compile(block, List.of(unitOverlay))
                .hasSourceShapedOverlay());
        assertTrue(SynapheiaBlockPlan.compile(block, List.of(sourceOverlay))
                .hasSourceShapedOverlay());
    }

    @Test
    void generatedSlopeFacesMatchOverlaysAgainstTheirAuthoredParticleTexture() {
        ResourceLocation slope = id("erydon", "nerium_trim_bronze_slope");
        ResourceLocation authoredTexture = id("erydon", "block/nerium_block_bronzetrim");
        ResourceLocation emittedRepeatTile = id("minecraft", "optifine/ctm/nerium/17");
        SynapheiaManifest.Rule overlay = rule(
                "slope-overlay", SynapheiaManifest.Method.OVERLAY_CTM, slope,
                Set.of(Direction.UP), Set.of(authoredTexture), 47);
        SynapheiaBlockPlan plan = SynapheiaBlockPlan.compile(slope, List.of(overlay));

        ResourceLocation matchedSource = SynapheiaRepeatBakedModel.resolveOverlaySourceSprite(
                slope, emittedRepeatTile, authoredTexture);

        assertEquals(authoredTexture, matchedSource);
        assertEquals(List.of(overlay), plan.overlayRules(Direction.UP, matchedSource));
        assertEquals(emittedRepeatTile, SynapheiaRepeatBakedModel.resolveOverlaySourceSprite(
                id("erydon", "nerium_trim_bronze_stairs"),
                emittedRepeatTile, authoredTexture));
    }

    @Test
    void ruleConnectedOverlaysJoinListedShapesButNotOtherMotifs() {
        ResourceLocation fullBlock = id("erydon", "nerium_block_bronzetrim");
        ResourceLocation stairs = id("erydon", "nerium_trim_bronze_stairs");
        ResourceLocation guilloche = id("erydon", "nerium_block_bronzeguilloche");
        SynapheiaManifest.Rule groupedOverlay = new SynapheiaManifest.Rule(
                id("minecraft", "synapheia/erydon/nerium/trim_overlay.properties"),
                "test", SynapheiaManifest.Method.OVERLAY_CTM,
                IntStream.range(0, 47)
                        .mapToObj(index -> id("minecraft", "optifine/ctm/trim/" + index))
                        .toList(),
                Set.of(Direction.values()), Set.of(fullBlock, stairs), Set.of(),
                SynapheiaManifest.OverlayShape.SOURCE,
                SynapheiaManifest.OverlayConnection.RULE, true, 20);

        assertTrue(SynapheiaRepeatBakedModel.overlayBlocksConnect(
                groupedOverlay, fullBlock, stairs));
        assertFalse(SynapheiaRepeatBakedModel.overlayBlocksConnect(
                groupedOverlay, fullBlock, guilloche));

        SynapheiaManifest.Rule exactBlockOverlay = new SynapheiaManifest.Rule(
                groupedOverlay.resourceId(), groupedOverlay.sourcePack(), groupedOverlay.method(),
                groupedOverlay.tiles(), groupedOverlay.faces(), groupedOverlay.blocks(),
                groupedOverlay.matchTiles(), groupedOverlay.overlayShape(),
                SynapheiaManifest.OverlayConnection.BLOCK,
                groupedOverlay.innerSeams(), groupedOverlay.priority());
        assertFalse(SynapheiaRepeatBakedModel.overlayBlocksConnect(
                exactBlockOverlay, fullBlock, stairs));
        assertTrue(SynapheiaRepeatBakedModel.overlayBlocksConnect(
                exactBlockOverlay, fullBlock, fullBlock));
    }

    private static SynapheiaManifest.Rule rule(String name,
                                                SynapheiaManifest.Method method,
                                                ResourceLocation block,
                                                Set<Direction> faces,
                                                Set<ResourceLocation> matchTiles,
                                                int tileCount) {
        List<ResourceLocation> tiles = IntStream.range(0, tileCount)
                .mapToObj(index -> id("minecraft", "optifine/ctm/" + name + "/" + index))
                .toList();
        return new SynapheiaManifest.Rule(
                id("minecraft", "synapheia/erydon/" + name + "/rule.properties"),
                "test", method, tiles, faces, Set.of(block), matchTiles, true, 10);
    }

    private static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }
}
