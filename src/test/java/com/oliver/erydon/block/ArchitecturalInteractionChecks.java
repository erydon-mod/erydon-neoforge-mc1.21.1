package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.ClipContext;

import java.util.Map;

/** Directional hits, missing cells, and broad-phase movement around authored architecture. */
final class ArchitecturalInteractionChecks {
    private static final BlockPos ORIGIN = BlockPos.ZERO;
    private ArchitecturalInteractionChecks() { }

    static void run() {
        var marker = new Marker(EntityType.MARKER, null);
        var sash = new WindowFrenchGeorgianBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion().dynamicShape())
                .defaultBlockState()
                .setValue(WindowFrenchGeorgianBlock.FACING, Direction.NORTH).setValue(WindowFrenchGeorgianBlock.OPEN, true)
                .setValue(WindowFrenchGeorgianBlock.HINGE, net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT);
        var windowView = CopingPlacementLaunchProbe.view(Map.of(ORIGIN, sash, ORIGIN.above(), sash, ORIGIN.below(), sash));
        require(WindowFrenchGeorgianBlock.layout(sash, windowView, ORIGIN).equals(
                WindowFrenchGeorgianBlock.layout(WindowFrenchGeorgianBlock.Piece.LOWER_SINGLE, false)),
                "French passage should be a lower sash with no sill");
        var leaf = windowView.clip(new ClipContext(new Vec3(.5, .5, .8), new Vec3(1.2, .5, .8),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
        require(leaf.getType() == HitResult.Type.BLOCK && leaf.getDirection() == Direction.WEST
                && Math.abs(leaf.getLocation().x - .875) < 1e-7, "French sash did not report its open leaf face");
        var open = windowView.clip(new ClipContext(new Vec3(.5,.5,1.2), new Vec3(.5,.5,-.2),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
        require(open.getType() == HitResult.Type.MISS, "French passage intercepted the crosshair");
        var sill = new WindowArchBlock(Block.Properties.ofFullCopy(Blocks.STONE)).defaultBlockState()
                .setValue(WindowArchBlock.PIECE, WindowArchBlock.Piece.LOWER_GLASS).setValue(WindowArchBlock.FACING, Direction.NORTH)
                .setValue(WindowArchBlock.OPEN, true).setValue(WindowArchBlock.SILL, true).setValue(WindowArchBlock.SILL_ENABLED, true);
        windowView = CopingPlacementLaunchProbe.view(Map.of(ORIGIN, sill));
        var sillHit = windowView.clip(new ClipContext(new Vec3(.5, .4, 1.001), new Vec3(.5, 0, 1.001),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
        require(sillHit.getType() == HitResult.Type.BLOCK && sillHit.getDirection() == Direction.UP
                && sillHit.getBlockPos().equals(ORIGIN), "Arch window sill missed its projecting top face");
        var column = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "control_probe_column_square")).defaultBlockState()
                .setValue(ColumnBlock.PART, ColumnBlock.ColumnPart.PLINTH);
        Vec3 above = new Vec3(-.08, 1.5, .51), below = new Vec3(-.08, -.5, .51);
        for (var orientation : ColumnBlock.Orientation.values()) {
            var state = column.setValue(ColumnBlock.BASE_ORIENTATION, orientation);
            var view = CopingPlacementLaunchProbe.view(Map.of(ORIGIN, state));
            var hit = view.clip(new ClipContext(above, below, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, marker));
            boolean diagonal = orientation == ColumnBlock.Orientation.DIAGONAL;
            require((hit.getType() == HitResult.Type.BLOCK) == diagonal, "Wrong rotated plinth hit " + orientation);
            if (diagonal) require(hit.getBlockPos().equals(ORIGIN), "Projecting column selected the air cell");
            require(CorniceCollisionLaunchChecks.collisionOwners(Map.of(ORIGIN, state),
                    new AABB(-.081, .02, .50, -.079, .04, .52)).contains(ORIGIN) == diagonal, "Wrong plinth movement");
        }
        var large = new DoubleCircularColumnBlock(Block.Properties.ofFullCopy(Blocks.STONE)).defaultBlockState();
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            var cell = large.setValue(DoubleCircularColumnBlock.X, x).setValue(DoubleCircularColumnBlock.Z, z);
            double cornerX = x == 0 ? .02 : .98, cornerZ = z == 0 ? .02 : .98;
            var cap = cell.setValue(DoubleCircularColumnBlock.SECTION, DoubleCircularColumnBlock.Section.CAPITAL_UPPER);
            require(contains(cap, cornerX, .96, cornerZ), "Capital top corner missing");
            var view = CopingPlacementLaunchProbe.view(Map.of(ORIGIN, cap));
            var hit = view.clip(new ClipContext(new Vec3(cornerX, 1.2, cornerZ), new Vec3(cornerX, .9, cornerZ),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
            require(hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP
                            && cap.getInteractionShape(view, ORIGIN).isEmpty(), "Large capital replaced its clicked top face");
            require(!contains(cap.setValue(ColumnBlock.CAPITAL, ColumnBlock.CapitalStyle.NONE), cornerX, .96, cornerZ),
                    "Bare large capital retained its head");
            var base = cell.setValue(DoubleCircularColumnBlock.SECTION, DoubleCircularColumnBlock.Section.BASE_LOWER);
            require(contains(base, cornerX, .02, cornerZ)
                            && !contains(base.setValue(ColumnBlock.BASE, ColumnBlock.BaseStyle.NARROW), cornerX, .02, cornerZ),
                    "Large narrow base retained the full plinth");
            require(contains(cell, x == 0 ? .999 : .001, .5, z == 0 ? .999 : .001),
                    "Missing support on the centre seam of a lone quadrant");
        }
        var georgian = new SurroundBlock(Block.Properties.ofFullCopy(Blocks.STONE)).defaultBlockState()
                .setValue(SurroundBlock.FACING, Direction.NORTH);
        for (var section : new SurroundBlock.Section[]{
                SurroundBlock.Section.PLINTH_HEARTH_STUB_LH, SurroundBlock.Section.PLINTH_HEARTH_STUB_RH}) {
            var state = georgian.setValue(SurroundBlock.SECTION, section);
            require(contains(state, 1.5/16, .6/16, 8.7/16) && contains(state, 14.5/16, .6/16, 8.7/16),
                    "Georgian hearth stub lost the opposite end of its authored shelf");
        }
        for (String style : new String[]{"byzantine", "gothic_ornate"}) {
            var surround = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "probe_surround_" + style),
                    new HandedSurroundBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                double x = style.equals("byzantine") ? 2.1/16 : 1.1/16, z = 1.1/16;
                for (Direction d = Direction.NORTH; d != facing; d = d.getClockWise()) {
                    double nextX = 1-z; z = x; x = nextX;
                }
                var state = surround.defaultBlockState().setValue(SurroundBlock.FACING, facing);
                require(!contains(state.setValue(SurroundBlock.SECTION, SurroundBlock.Section.SHAFT_LH), x, .50625, z)
                                && contains(state.setValue(SurroundBlock.SECTION, SurroundBlock.Section.SHAFT_RH), x, .50625, z),
                        "Handed jamb switched or lost its offset " + style + "/" + facing);
            }
        }
        for (boolean gothic : new boolean[]{false, true}) {
            var block = gothic ? new ArchGothicBlock(Block.Properties.ofFullCopy(Blocks.STONE))
                    : new ArchModernBlock(Block.Properties.ofFullCopy(Blocks.STONE));
            double x = (gothic ? 11.75 : 13.25) / 16, y = (gothic ? 9.75 : 7.75) / 16;
            for (Direction facing : Direction.Plane.HORIZONTAL) for (boolean reflected : new boolean[]{false, true}) {
                var state = block.defaultBlockState().setValue(ArchRomanesqueBlock.ARRANGEMENT, ArchRomanesqueBlock.Arrangement.TOP_LARGE)
                        .setValue(ArchRomanesqueBlock.FACING, facing).setValue(ArchRomanesqueBlock.REFLECTED, reflected);
                Vec3 from = rotateFromNorth(new Vec3(reflected ? 1-x : x, y, -1), facing);
                Vec3 to = rotateFromNorth(new Vec3(reflected ? 1-x : x, y, 2), facing);
                var view = CopingPlacementLaunchProbe.view(Map.of(ORIGIN, state));
                require(block.getOcclusionShape(state, view, ORIGIN).clip(from, to, ORIGIN) != null,
                        "Former crown culling profile unexpectedly changed");
                var through = view.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, marker));
                require(through.getType() == HitResult.Type.MISS
                                && state.getCollisionShape(view, ORIGIN).clip(from, to, ORIGIN) == null,
                        "Arch aperture retained an axis-aligned corner between its rotated stones");
            }
        }
        var arch = new ArchRomanesqueBlock(Block.Properties.ofFullCopy(Blocks.STONE)).defaultBlockState()
                .setValue(ArchRomanesqueBlock.FACING, Direction.NORTH)
                .setValue(ArchRomanesqueBlock.ARRANGEMENT, ArchRomanesqueBlock.Arrangement.TRIPLE_ROW2_R_COLUMN);
        require(contains(arch, 1.01, -.1, 1.016), "Authored right Romanesque projection missing");
        var archCell = Map.of(ORIGIN, arch);
        var archHit = CopingPlacementLaunchProbe.view(archCell).clip(new ClipContext(
                new Vec3(1.01, -.1, 1.5), new Vec3(1.01, -.1, 1.01),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
        require(archHit.getType() == HitResult.Type.BLOCK && archHit.getBlockPos().equals(ORIGIN), "Romanesque owner missed");
        require(CorniceCollisionLaunchChecks.collisionOwners(archCell,
                new AABB(1.005,-.11,1.01,1.012,-.09,1.02)).contains(ORIGIN), "Movement crossed lower Romanesque projection");
        for (var profile : AlcoveBlock.GeometryProfile.values()) {
            var alcove = new AlcoveBlock(Block.Properties.ofFullCopy(Blocks.STONE), 3, profile);
            var center = alcove.defaultBlockState().setValue(AlcoveBlock.PART, AlcoveBlock.AlcovePart.MIDDLE)
                    .setValue(AlcoveBlock.SPAN, AlcoveBlock.AlcoveSpan.TRIPLE_CENTER).setValue(AlcoveBlock.FACING, Direction.SOUTH);
            require(contains(center, .5, .5, .06) && !contains(center, .5, .5, .413),
                    "Partial alcove back or opening wrong for " + profile);
            require(!contains(center, -.95, .5, .5) && !contains(center, 1.98, .5, .5),
                    "An isolated middle alcove generated its missing outer jambs");
            if (profile == AlcoveBlock.GeometryProfile.GEORGIAN) {
                var left = center.setValue(AlcoveBlock.PART, AlcoveBlock.AlcovePart.TOP).setValue(AlcoveBlock.SPAN, AlcoveBlock.AlcoveSpan.LEFT);
                var corner = new AABB(1.002, 1.075, 1.02, 1.004, 1.08, 1.03);
                require(CorniceCollisionLaunchChecks.collisionOwners(Map.of(ORIGIN, left), corner).contains(ORIGIN),
                        "Movement crossed the three-axis crest");
                var view = CopingPlacementLaunchProbe.view(Map.of(ORIGIN, left));
                var hit = view.clip(new ClipContext(new Vec3(1.003, 1.075, 1.5), new Vec3(1.003, 1.075, 1.01),
                        ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
                require(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(ORIGIN),
                        "Picking missed the crest from outside all three owning coordinates");
            }
        }
        System.out.println("ERYDON_ARCHITECTURAL_INTERACTION_OK columns=single,large alcoves=all surrounds=bothHanded allFacings=true");
    }

    private static boolean contains(BlockState state, double x, double y, double z) {
        var shape = ((com.oliver.erydon.mixin.AuthoredCollisionAccessor) state.getBlock()).erydon$authoredCollision(state, EmptyBlockGetter.INSTANCE, ORIGIN, CollisionContext.empty());
        return shape.toAabbs().stream().anyMatch(box -> box.contains(x, y, z));
    }

    private static Vec3 rotateFromNorth(Vec3 p, Direction facing) {
        for (Direction d = Direction.NORTH; d != facing; d = d.getClockWise()) {
            p = new Vec3(1-p.z, p.y, p.x);
        }
        return p;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
