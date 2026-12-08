package org.ae2bc.placer;

import appeng.core.definitions.AEBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import org.ae2bc.registry.ItemRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

class ComponentPlacerChargerTest {
    @Test
    void frequencyModeLetsTheExtendedChargerHandleTheBlockWithoutUsingTheCard() {
        Fixture fixture = new Fixture();
        PlayerInteractEvent.RightClickBlock event = fixture.event(InteractionHand.MAIN_HAND);
        ComponentPlacerItem.onRightClickBlock(event);
        Assertions.assertFalse(event.isCanceled());
        Assertions.assertEquals(Event.Result.ALLOW, event.getUseBlock());
        Assertions.assertEquals(Event.Result.DENY, event.getUseItem());
    }

    @Test
    void sneakingAndOffhandDoNotOverrideTheNativeCardInteraction() {
        Fixture fixture = new Fixture();
        for (InteractionHand hand : InteractionHand.values()) {
            Mockito.when(fixture.player.isSecondaryUseActive()).thenReturn(true);
            PlayerInteractEvent.RightClickBlock event = fixture.event(hand);
            ComponentPlacerItem.onRightClickBlock(event);
            Assertions.assertFalse(event.isCanceled());
            Assertions.assertEquals(Event.Result.DEFAULT, event.getUseItem());
        }
        Mockito.when(fixture.player.isSecondaryUseActive()).thenReturn(false);
        PlayerInteractEvent.RightClickBlock offhand = fixture.event(InteractionHand.OFF_HAND);
        ComponentPlacerItem.onRightClickBlock(offhand);
        Assertions.assertEquals(Event.Result.DEFAULT, offhand.getUseItem());
    }

    @Test
    void otherBlocksAndItemsKeepNativeBehaviorAndDeniedInteractionsStayDenied() {
        Fixture fixture = new Fixture();
        for (BlockState state : List.of(AEBlocks.CHARGER.block().defaultBlockState(), Blocks.CHEST.defaultBlockState())) {
            Mockito.when(fixture.level.getBlockState(BlockPos.ZERO)).thenReturn(state);
            PlayerInteractEvent.RightClickBlock event = fixture.event(InteractionHand.MAIN_HAND);
            ComponentPlacerItem.onRightClickBlock(event);
            Assertions.assertEquals(Event.Result.DEFAULT, event.getUseItem());
        }
        Mockito.when(fixture.player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(new ItemStack(Items.STICK));
        PlayerInteractEvent.RightClickBlock other = fixture.event(InteractionHand.MAIN_HAND);
        ComponentPlacerItem.onRightClickBlock(other);
        Assertions.assertFalse(other.isCanceled());

        PlayerInteractEvent.RightClickBlock denied = fixture.event(InteractionHand.MAIN_HAND);
        denied.setUseBlock(Event.Result.DENY);
        Mockito.clearInvocations(fixture.level);
        ComponentPlacerItem.onRightClickBlock(denied);
        Assertions.assertEquals(Event.Result.DENY, denied.getUseBlock());
        Mockito.verify(fixture.level, Mockito.never()).getBlockState(Mockito.any());
    }

    private static final class Fixture {
        private final Player player = Mockito.mock(Player.class);
        private final Level level = Mockito.mock(Level.class);
        private final ItemStack stack = new ItemStack(ItemRegistry.COMPONENT_PLACER.get());

        private Fixture() {
            ComponentPlacerData.frequencyMode(this.stack, true);
            Mockito.when(this.player.level()).thenReturn(this.level);
            Mockito.when(this.player.getItemInHand(Mockito.any())).thenReturn(this.stack);
            Mockito.when(this.player.getMainHandItem()).thenAnswer(call -> this.player.getItemInHand(InteractionHand.MAIN_HAND));
            Mockito.when(this.player.getOffhandItem()).thenReturn(ItemStack.EMPTY);
            BlockState state = Mockito.mock(BlockState.class);
            Mockito.when(state.getBlockHolder()).thenReturn(Holder.Reference.createStandAlone(
                    BuiltInRegistries.BLOCK.asLookup(), ResourceKey.create(
                            Registries.BLOCK, new ResourceLocation("extendedae", "ex_charger"))));
            Mockito.when(this.level.getBlockState(BlockPos.ZERO)).thenReturn(state);
        }

        private PlayerInteractEvent.RightClickBlock event(InteractionHand hand) {
            BlockHitResult hit = new BlockHitResult(Vec3.ZERO, Direction.UP, BlockPos.ZERO, false);
            return new PlayerInteractEvent.RightClickBlock(this.player, hand, BlockPos.ZERO, hit);
        }
    }
}
