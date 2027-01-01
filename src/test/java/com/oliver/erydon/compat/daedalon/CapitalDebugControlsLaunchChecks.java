package com.oliver.erydon.compat.daedalon;

import com.oliver.erydon.util.BlockStateTagHelper;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.LevelAccessor;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.DebugStickItem;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.border.WorldBorder;
import com.mojang.authlib.GameProfile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import java.nio.file.Files;
import java.nio.file.Path;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Real block properties exercise legacy helper ownership and remembered control selection. */
public final class CapitalDebugControlsLaunchChecks {
    private static final IntegerProperty X=IntegerProperty.create("offset_x",0,1),Y=IntegerProperty.create("offset_y",0,1),Z=IntegerProperty.create("offset_z",0,1);
    private static final EnumProperty<Size> SIZE=EnumProperty.create("size",Size.class);
    private static final EnumProperty<Orientation> ORIENTATION=EnumProperty.create("capital_orientation",Orientation.class);
    private enum Size implements StringRepresentable { STANDARD,DOUBLE; public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); } }
    private enum Orientation implements StringRepresentable { STRAIGHT,DIAGONAL,STRAIGHT_90,DIAGONAL_135; public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); } }
    private static final class Capital extends Block {
        Capital() { super(Properties.ofFullCopy(Blocks.STONE)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(SIZE,ORIENTATION); }
    }
    private static final class Part extends Block {
        Part() { super(Properties.ofFullCopy(Blocks.STONE)); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(X,Y,Z); }
    }
    /** No server fields are needed by the debug-stick control entry point. */
    private static final class Player extends ServerPlayer {
        private Component message;
        private boolean sneaking;
        private boolean spectator;
        private ItemStack held;
        private Player(MinecraftServer server,ServerLevel world,GameProfile profile) { super(server,world,profile,net.minecraft.server.level.ClientInformation.createDefault()); }
        @Override public boolean canUseGameMasterBlocks() { return true; }
        @Override public boolean isSecondaryUseActive() { return false; }
        @Override public boolean isShiftKeyDown() { return sneaking; }
        @Override public boolean isSpectator() { return spectator; }
        @Override public ItemStack getItemInHand(InteractionHand hand) { return held==null ? ItemStack.EMPTY : held; }
        @Override public void displayClientMessage(Component message,boolean overlay) { this.message=message; }
        @Override public void sendSystemMessage(Component message,boolean overlay) { this.message=message; }
    }
    public static void run() throws Exception {
        if(Boolean.getBoolean("erydon.capitalCompat.legacyProof")) verifyLegacyHandlerOrdering();
        // With a real companion mod loaded, its registration owns these IDs.
        if(BuiltInRegistries.BLOCK.containsKey(ResourceLocation.fromNamespaceAndPath("daedalon","capital_part"))) return;
        var part=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("daedalon","capital_part"),new Part());
        var capital=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("daedalon","compat_probe_capital"),new Capital());
        var unrelated=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("daedalon","compat_probe_plinth"),new Capital());
        require(!CapitalDebugControls.handles(unrelated.defaultBlockState()),"Non-capitals must retain companion controls");
        Map<BlockPos,BlockState> states=new HashMap<>();
        WorldBorder border=new WorldBorder();
        boolean[] outsideHeight={false};
        LevelAccessor world=(LevelAccessor)Proxy.newProxyInstance(CapitalDebugControlsLaunchChecks.class.getClassLoader(),new Class<?>[]{LevelAccessor.class},(proxy,method,args) -> {
            if(method.getName().equals("getBlockState")) return states.getOrDefault(args[0],Blocks.AIR.defaultBlockState());
            if(method.getName().equals("setBlock")) { states.put((BlockPos)args[0],(BlockState)args[1]); return true; }
            if(method.getName().equals("isOutsideBuildHeight")) return outsideHeight[0];
            if(method.getName().equals("getWorldBorder")) return border;
            throw new AssertionError("Unexpected fixture world call "+method.getName());
        });
        BlockPos anchor=BlockPos.ZERO;
        var unsafeField=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        var player=(Player)((sun.misc.Unsafe)unsafeField.get(null)).allocateInstance(Player.class);
        var use=DebugStickItem.class.getDeclaredMethod("handleInteraction",net.minecraft.world.entity.player.Player.class,BlockState.class,LevelAccessor.class,BlockPos.class,boolean.class,ItemStack.class);
        use.setAccessible(true);
        int checked=0;
        for(int y=0;y<2;y++) for(int x=0;x<2;x++) for(int z=0;z<2;z++) for(var offset:List.of(X,Y,Z)) {
            states.clear();
            states.put(anchor,capital.defaultBlockState().setValue(SIZE,Size.DOUBLE));
            for(int py=0;py<2;py++) for(int px=0;px<2;px++) for(int pz=0;pz<2;pz++)
                if(px+py+pz>0) states.put(anchor.offset(px,py,pz),part.defaultBlockState().setValue(X,px).setValue(Y,py).setValue(Z,pz));
            BlockPos clicked=anchor.offset(x,y,z);
            BlockState clickedState=states.get(clicked);
            if(x+y+z>0) { clickedState=clickedState.setValue(offset,1-clickedState.getValue(offset)); states.put(clicked,clickedState); }
            var target=CapitalDebugControls.target(world,clicked,clickedState);
            require(target!=null && target.pos().equals(anchor),"Corrupt offsets selected a different capital");
            String remembered=offset.getName();
            var stick=Items.DEBUG_STICK.getDefaultInstance();
            net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stick,
                    nbt -> nbt.putString(CapitalDebugControls.REMEMBERED_PROPERTY, offset.getName()));
            BlockStateTagHelper.selectProperty(stick, part, offset);
            for(String expected:List.of("capital_orientation","size","capital_orientation","size")) {
                var selected=CapitalDebugControls.select(target.state(),remembered,false,false);
                require(selected.getName().equals(expected),"Selection exposed internal offsets");
                remembered=selected.getName();
                require((Boolean)use.invoke(Items.DEBUG_STICK,player,world.getBlockState(clicked),world,clicked,false,stick),"Mixed-in property selection failed");
                require(expected.equals(BlockStateTagHelper.customData(stick).getString(CapitalDebugControls.REMEMBERED_PROPERTY)),"A companion handler ran before ERYDON and exposed offsets");
            }
            var size=CapitalDebugControls.select(target.state(),"size",true,false);
            var small=CapitalDebugControls.cycle(target.state(),size,false);
            require(small.getValue(SIZE)==Size.STANDARD && CapitalDebugControls.cycle(small,size,false).getValue(SIZE)==Size.DOUBLE,"Size stopped cycling");
            require((Boolean)use.invoke(Items.DEBUG_STICK,player,world.getBlockState(clicked),world,clicked,true,stick),"Mixed-in size update failed");
            require(states.get(anchor).getValue(SIZE)==Size.STANDARD,"Mixed-in size update did not edit its anchor");
            require((Boolean)use.invoke(Items.DEBUG_STICK,player,states.get(anchor),world,anchor,true,stick),"Mixed-in size regrowth failed");
            require(states.get(anchor).getValue(SIZE)==Size.DOUBLE,"Mixed-in size cycling stopped after shrinking");
            states.remove(anchor);
            if(x+y+z>0) require(CapitalDebugControls.target(world,clicked,clickedState)==null,"Orphan helper borrowed a missing anchor");
            checked++;
        }
        int blocked=0;
        var stick=Items.DEBUG_STICK.getDefaultInstance();
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stick,
                nbt -> nbt.putString(CapitalDebugControls.REMEMBERED_PROPERTY, "size"));
        var hit=new BlockHitResult(Vec3.atCenterOf(anchor),Direction.UP,anchor,false);
        for(int y=0;y<2;y++) for(int x=0;x<2;x++) for(int z=0;z<2;z++) {
            if(x+y+z==0) continue;
            states.clear();
            states.put(anchor,capital.defaultBlockState().setValue(SIZE,Size.STANDARD));
            BlockPos occupied=anchor.offset(x,y,z);
            states.put(occupied,Blocks.STONE.defaultBlockState());
            Map<BlockPos,BlockState> before=Map.copyOf(states);
            player.sneaking=true;
            player.held=ItemStack.EMPTY;
            player.message=null;
            require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,false,InteractionHand.MAIN_HAND,hit)==InteractionResult.FAIL,
                    "Blocked empty-hand resize must be handled on the server");
            require(states.equals(before),"Blocked empty-hand resize changed its footprint");
            requireBlockedWarning(player.message);
            player.message=null;
            require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,true,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS
                    && player.message==null,"Client must let the server handle the warning");
            player.spectator=true;
            require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,false,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS
                    && player.message==null,"Spectators cannot resize and must not receive a warning");
            player.spectator=false;
            player.held=stick;
            require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,false,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS
                    && player.message==null,"Held items must retain their normal interaction");
            player.held=ItemStack.EMPTY;
            player.sneaking=false;
            require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,false,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS
                    && player.message==null,"Normal empty-hand use must remain unchanged");
            player.message=null;
            require((Boolean)use.invoke(Items.DEBUG_STICK,player,states.get(anchor),world,anchor,true,stick),"Blocked resize must be handled");
            require(states.equals(before),"Blocked resize changed its anchor or obstructing blocks");
            requireBlockedWarning(player.message);
            states.remove(occupied);
            player.sneaking=true;
            player.message=null;
            require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,false,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS
                    && player.message==null,"Successful empty-hand growth must remain owned by Daedalon");
            require(states.get(anchor).getValue(SIZE)==Size.STANDARD,"Compatibility callback must not resize a clear capital itself");
            player.sneaking=false;
            require((Boolean)use.invoke(Items.DEBUG_STICK,player,states.get(anchor),world,anchor,true,stick),"Unblocked resize failed");
            require(states.get(anchor).getValue(SIZE)==Size.DOUBLE,"Clearing the obstruction must keep the same control usable");
            player.sneaking=true;
            player.message=null;
            require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,false,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS
                    && player.message==null,"Successful shrinking must remain owned by Daedalon");
            player.sneaking=false;
            blocked++;
        }
        states.clear(); states.put(anchor,capital.defaultBlockState().setValue(SIZE,Size.STANDARD));
        outsideHeight[0]=true;
        use.invoke(Items.DEBUG_STICK,player,states.get(anchor),world,anchor,true,stick);
        require(states.get(anchor).getValue(SIZE)==Size.STANDARD,"Height limit must prevent growth");
        outsideHeight[0]=false;
        double previousSize=border.getSize(); border.setSize(1);
        use.invoke(Items.DEBUG_STICK,player,states.get(anchor),world,anchor,true,stick);
        require(states.get(anchor).getValue(SIZE)==Size.STANDARD,"World border must prevent growth");
        border.setSize(previousSize);
        player.sneaking=true;
        states.put(anchor,unrelated.defaultBlockState());
        player.message=null;
        require(CapitalDebugControls.warnBlockedEmptyHandResize(player,world,false,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS
                && player.message==null,"Non-capitals must retain normal empty-hand interaction");
        System.out.println("ERYDON_CAPITAL_CONTROLS_OK: "+checked+" corrupt-offset/selection/size cases");
        System.out.println("ERYDON_CAPITAL_BLOCKED_OK: "+blocked+" occupied cells warn through empty-hand and debug-stick resizing without changing the footprint; height/world borders protected");
    }
    private static void requireBlockedWarning(Component message) {
        require(message!=null && message.getContents() instanceof TranslatableContents text
                && text.getKey().equals("message.erydon.companion_capital_size_blocked"),
                "Blocked resize did not send its localized warning");
    }
    private static void verifyLegacyHandlerOrdering() throws Exception {
        ClassNode node=new ClassNode();
        new ClassReader(Files.readAllBytes(Path.of(".mixin.out/class/net/minecraft/world/item/DebugStickItem.class"))).accept(node,0);
        int own=-1,legacy=-1;
        for(var method:node.methods) if(method.name.equals("handleInteraction")) {
            int index=0;
            for(var instruction:method.instructions) {
                if(instruction instanceof MethodInsnNode call) {
                    if(call.name.contains("erydon$companionCapitalControls")) own=index;
                    if(call.name.contains("daedalon$useOrderedRememberedProperty")) legacy=index;
                }
                index++;
            }
        }
        require(own>=0 && legacy>=0 && own<legacy,"ERYDON must intercept capital helpers before the installed companion's handler: "+own+" / "+legacy);
        System.out.println("ERYDON_LEGACY_CAPITAL_ORDER_OK: ERYDON handler "+own+" precedes installed Daedalon handler "+legacy);
    }
    private static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
}
