package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Real neighbour updates distinguish a supporting room corner from a paid cornice return. */
final class CorniceInnerCornerLaunchChecks {
    private static final BlockPos OWNER = new BlockPos(0, 7, 0);
    private static final List<String> STYLES = List.of("modern", "georgian", "byzantine", "gothic");
    private CorniceInnerCornerLaunchChecks() { }

    static void runNative() {
        int layouts = 0, angled = 0;
        for (String style : STYLES) for (Direction first : Direction.Plane.HORIZONTAL) {
            CorniceBlock block = cornice(style);
            Direction second = first.getCounterClockWise();
            BlockPos firstRun = OWNER.relative(second.getOpposite());
            BlockPos secondRun = OWNER.relative(first.getOpposite());
            BlockState source = block.defaultBlockState().setValue(CorniceBlock.FACING, first);
            var states = walls(first, second);
            states.put(OWNER, source);
            requireStraight(update(block, states), first, "Bare room corner invented a cornice return");

            // Full walls, including a completely enclosed cell, are not cornice continuations.
            states.put(firstRun, Blocks.STONE.defaultBlockState());
            states.put(secondRun, Blocks.STONE.defaultBlockState());
            requireStraight(update(block, states), first, "Solid support was mistaken for cornice");
            states.remove(firstRun); states.remove(secondRun);

            states.put(firstRun, source);
            requireStraight(update(block, states), first, "A terminating run grew around the room corner");
            states.put(secondRun, source); // Wrong attachment cannot provide the perpendicular arm.
            requireStraight(update(block, states), first, "Wrong-facing cornice provided a return");
            states.put(secondRun, cornice(style.equals("modern") ? "georgian" : "modern")
                    .defaultBlockState().setValue(CorniceBlock.FACING, second));
            requireStraight(update(block, states), first, "An incompatible cornice profile provided a return");

            states.put(secondRun, source.setValue(CorniceBlock.FACING, second));
            requireInner(update(block, states), first);
            states.remove(secondRun);
            requireStraight(update(block, states), first, "Removing the perpendicular run retained an inner corner");
            states.put(secondRun, source.setValue(CorniceBlock.FACING, second));
            requireInner(update(block, states), first);
            states.remove(firstRun);
            requireStraight(update(block, states), second, "Removing the canonical arm lost the surviving attachment");
            states.remove(secondRun);
            requireStraight(update(block, states), second, "An isolated endpoint changed its remaining wall");

            // The existing convex-corner resolver still joins its two real neighbouring arms.
            states.clear();
            states.put(OWNER, source);
            states.put(OWNER.relative(first).relative(second), Blocks.STONE.defaultBlockState());
            states.put(OWNER.relative(first), source.setValue(CorniceBlock.FACING, second));
            states.put(OWNER.relative(second), source);
            BlockState outer = update(block, states);
            require(outer.getValue(CorniceBlock.SHAPE) == CorniceBlock.CorniceShape.OUTER_CORNER
                    && outer.getValue(CorniceBlock.FACING) == first, "Interior continuation changed convex-corner selection");

            for (var shape : CorniceBlock.CorniceShape.values()) {
                if (!shape.isAngled()) continue;
                BlockState saved = source.setValue(CorniceBlock.SHAPE, shape);
                require(block.resolveState(saved, access(Map.of()), OWNER, first) == saved,
                        "Automatic interior selection replaced a saved angled/half-support attachment");
                angled++;
            }
            layouts++;
        }
        require(layouts == 16, "Incomplete cornice style/facing matrix");
        System.out.println("ERYDON_CORNICE_INNER_CONTINUATION_OK: layouts=" + layouts
                + " bareWalls=straight oneArm=straight bothArms=inner addRemove=both preservedAngledStates=" + angled
                + " convexCorners=unchanged");
    }

    /** Single mouldings remain automatic when a cover shares their owner cell. */
    static void runShared() {
        int single = 0, neighbour = 0, paid = 0;
        var carrier = CorniceAssemblyLaunchChecks.assemblyBlock();
        BlockState cover = CorniceAssemblyLaunchChecks.coverBlock().defaultBlockState()
                .setValue(CoverBlock.ATTACH, Direction.UP).setValue(CoverBlock.SIZE, CoverBlock.CoverSize.SMALL)
                .setValue(CoverBlock.FINISH, CoverBlock.CoverFinish.GLOSS).setValue(CoverBlock.LIGHT, CoverBlock.CoverLight.BRIGHT);
        for (String style : STYLES) for (Direction first : Direction.Plane.HORIZONTAL) {
            CorniceBlock block = cornice(style);
            Direction second = first.getCounterClockWise();
            BlockPos firstRun = OWNER.relative(second.getOpposite()), secondRun = OWNER.relative(first.getOpposite());
            BlockState a = block.defaultBlockState().setValue(CorniceBlock.FACING, first);
            BlockState b = a.setValue(CorniceBlock.FACING, second);
            var world = CorniceAssemblyLaunchChecks.world();
            world.states.putAll(walls(first, second));
            world.states.put(OWNER.above(), Blocks.STONE.defaultBlockState());
            require(CorniceAssembly.add(world, OWNER, a) && CorniceAssembly.add(world, OWNER, cover),
                    "Could not create single covered cornice fixture");
            world.states.put(firstRun, a); world.states.put(secondRun, b);
            carrier.tick(world.getBlockState(OWNER), world, OWNER, RandomSource.create(0));
            requireInner(CorniceAssembly.contents(world, OWNER).cornices().get(0), first);
            require(cover.equals(CorniceAssembly.contents(world, OWNER).cover()), "Shape update changed paid cover settings");
            world.states.remove(firstRun);
            carrier.tick(world.getBlockState(OWNER), world, OWNER, RandomSource.create(0));
            requireStraight(CorniceAssembly.contents(world, OWNER).cornices().get(0), second,
                    "Covered corner did not retain the surviving straight arm");
            require(cover.equals(CorniceAssembly.contents(world, OWNER).cover()), "Corner demotion lost its paid cover");
            single++;

            world = CorniceAssemblyLaunchChecks.world();
            world.states.putAll(walls(first, second)); world.states.put(OWNER, a);
            for (var entry : Map.of(firstRun, a, secondRun, b).entrySet()) {
                world.states.put(entry.getKey().relative(entry.getValue().getValue(CorniceBlock.FACING)), Blocks.STONE.defaultBlockState());
                world.states.put(entry.getKey().above(), Blocks.STONE.defaultBlockState());
                require(CorniceAssembly.add(world, entry.getKey(), entry.getValue())
                        && CorniceAssembly.add(world, entry.getKey(), cover), "Could not create shared neighbouring arm");
            }
            BlockState connected = block.updateShape(world.getBlockState(OWNER), first,
                    world.getBlockState(OWNER.relative(first)), world, OWNER, OWNER.relative(first));
            requireInner(connected, first);
            neighbour++;

            world = CorniceAssemblyLaunchChecks.world();
            world.states.putAll(walls(first, second)); world.states.put(OWNER.above(), Blocks.STONE.defaultBlockState());
            require(CorniceAssembly.add(world, OWNER, a) && CorniceAssembly.add(world, OWNER, b)
                    && CorniceAssembly.add(world, OWNER, cover), "Could not create two paid cardinal arms");
            var original = CorniceAssembly.contents(world, OWNER);
            world.states.put(firstRun, a); world.states.put(secondRun, b);
            carrier.tick(world.getBlockState(OWNER), world, OWNER, RandomSource.create(0));
            require(original.equals(CorniceAssembly.contents(world, OWNER)),
                    "Automatic inner corners duplicated or merged independent paid mouldings");
            paid++;
        }
        require(single == 16 && neighbour == 16 && paid == 16, "Incomplete shared inner-corner matrix");
        System.out.println("ERYDON_CORNICE_SHARED_INNER_CONTINUATION_OK: coveredSingleRuns=" + single
                + " sharedNeighbourArms=" + neighbour + " multiPaidAttachments=" + paid + " coverSettings=preserved");
    }

    private static HashMap<BlockPos, BlockState> walls(Direction first, Direction second) {
        var states = new HashMap<BlockPos, BlockState>();
        states.put(OWNER.relative(first), Blocks.STONE.defaultBlockState());
        states.put(OWNER.relative(second), Blocks.STONE.defaultBlockState());
        return states;
    }

    private static BlockState update(CorniceBlock block, Map<BlockPos, BlockState> states) {
        BlockState previous = states.get(OWNER);
        Direction side = previous.getValue(CorniceBlock.FACING);
        BlockState result = block.updateShape(previous, side,
                states.getOrDefault(OWNER.relative(side), Blocks.AIR.defaultBlockState()), access(states), OWNER, OWNER.relative(side));
        states.put(OWNER, result);
        return result;
    }

    private static CorniceBlock cornice(String style) {
        return (CorniceBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cornice_" + style));
    }
    private static void requireStraight(BlockState state, Direction wall, String message) {
        require(state.getValue(CorniceBlock.SHAPE) == CorniceBlock.CorniceShape.STRAIGHT
                && state.getValue(CorniceBlock.FACING) == wall, message + ": " + state);
    }
    private static void requireInner(BlockState state, Direction facing) {
        require(state.getValue(CorniceBlock.SHAPE) == CorniceBlock.CorniceShape.INNER_CORNER
                && state.getValue(CorniceBlock.FACING) == facing, "Two actual cornice arms failed to form their inner corner: " + state);
    }
    private static LevelAccessor access(Map<BlockPos, BlockState> states) {
        return (LevelAccessor) Proxy.newProxyInstance(LevelAccessor.class.getClassLoader(), new Class<?>[]{LevelAccessor.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getBlockState" -> states.getOrDefault(args[0], Blocks.AIR.defaultBlockState());
                    case "getFluidState" -> states.getOrDefault(args[0], Blocks.AIR.defaultBlockState()).getFluidState();
                    case "getHeight" -> 384;
                    case "getMinBuildHeight" -> -64;
                    case "getBlockEntity", "scheduleTick" -> null;
                    default -> {
                        if (method.isDefault()) yield InvocationHandler.invokeDefault(proxy, method, args);
                        throw new UnsupportedOperationException(method.toString());
                    }
                });
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
