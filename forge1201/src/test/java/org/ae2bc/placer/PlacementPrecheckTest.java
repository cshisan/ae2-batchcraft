package org.ae2bc.placer;

import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.component.ComponentPlacerRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.List;

class PlacementPrecheckTest {
    @Test
    void placementWithoutCraftingCardSkipsTheMaterialPrecheckWalk() {
        ServerLevel level = Mockito.mock(ServerLevel.class);
        ServerPlayer player = Mockito.mock(ServerPlayer.class);
        Mockito.when(player.level()).thenReturn(level);
        Mockito.when(level.dimension()).thenReturn(Level.OVERWORLD);
        ItemStack stack = new ItemStack(ItemRegistry.COMPONENT_PLACER.get());
        ComponentPlacerData.selection(stack, new ComponentPlacerSelection(
                Level.OVERWORLD.location(), BlockPos.ZERO, BlockPos.ZERO.east()));
        ItemStackData.setGenericStack(stack, ComponentPlacerRegistry.CABLE, new GenericStack(AEItemKey.of(AEParts.GLASS_CABLE.stack(AEColor.TRANSPARENT)), 1));
        ItemStackData.setGenericStack(stack, ComponentPlacerRegistry.PART, new GenericStack(AEItemKey.of(ItemRegistry.PP2MP_OUTPUT.get().getDefaultInstance()), 1));
        ComponentPlacerMenuHost host = Mockito.mock(
                ComponentPlacerMenuHost.class, Mockito.withSettings().mockMaker(MockMakers.INLINE));
        Mockito.when(host.getItemStack()).thenReturn(stack);
        PlacementService.Result result = PlacementService.place(player, host);
        Assertions.assertEquals(2, result.placementFailed());
        Mockito.verify(level, Mockito.times(1)).isLoaded(BlockPos.ZERO);
        Mockito.verify(level, Mockito.times(1)).isLoaded(BlockPos.ZERO.east());
        Mockito.verify(host, Mockito.never()).getLinkStatus();
    }

    @Test
    void onePassCountsEmptyReusableAndSidePartLocationsAndKeepsPermissionChecks() {
        ServerLevel level = Mockito.mock(ServerLevel.class);
        ServerPlayer player = Mockito.mock(ServerPlayer.class);
        ItemStack cableStack = AEParts.GLASS_CABLE.stack(AEColor.TRANSPARENT);
        ItemStack partStack = ItemRegistry.PP2MP_OUTPUT.get().getDefaultInstance();
        IPartItem<?> cable = (IPartItem<?>) cableStack.getItem();
        List<BlockPos> positions = List.of(
                BlockPos.ZERO, BlockPos.ZERO.east(), BlockPos.ZERO.west(),
                BlockPos.ZERO.north(), BlockPos.ZERO.south(), BlockPos.ZERO.above(),
                BlockPos.ZERO.below(), BlockPos.ZERO.east(2), BlockPos.ZERO.west(2));
        Mockito.when(level.isLoaded(Mockito.any())).thenReturn(true);
        Mockito.when(level.hasChunkAt(Mockito.any())).thenReturn(true);
        Mockito.when(level.mayInteract(Mockito.eq(player), Mockito.any())).thenReturn(true);
        Mockito.when(level.isLoaded(positions.get(3))).thenReturn(false);
        Mockito.when(level.mayInteract(player, positions.get(4))).thenReturn(false);
        Mockito.when(level.isEmptyBlock(positions.get(0))).thenReturn(true);
        IPartHost reusable = Mockito.mock(IPartHost.class);
        IPart existingCable = Mockito.mock(IPart.class);
        Mockito.when(reusable.getPart(null)).thenReturn(existingCable);
        Mockito.when(reusable.canAddPart(partStack, Direction.UP)).thenReturn(true);
        Mockito.doReturn(cable).when(existingCable).getPartItem();
        IPartHost sideParts = Mockito.mock(IPartHost.class);
        Mockito.when(sideParts.getPart(Direction.NORTH)).thenReturn(Mockito.mock(IPart.class));
        Mockito.when(sideParts.canAddPart(cableStack, null)).thenReturn(true);
        Mockito.when(sideParts.canAddPart(partStack, Direction.UP)).thenReturn(true);
        IPartHost occupiedSide = Mockito.mock(IPartHost.class);
        Mockito.when(occupiedSide.getPart(Direction.UP)).thenReturn(Mockito.mock(IPart.class));
        IPartHost differentCable = Mockito.mock(IPartHost.class);
        Mockito.when(differentCable.getPart(null)).thenReturn(
                AEParts.GLASS_CABLE.item(AEColor.RED).createPart());
        IPartHost incompatible = Mockito.mock(IPartHost.class);
        try (MockedStatic<PartHelper> parts = Mockito.mockStatic(
                PartHelper.class, Mockito.withSettings().mockMaker(MockMakers.INLINE))) {
            parts.when(() -> PartHelper.getPartHost(level, positions.get(1))).thenReturn(reusable);
            parts.when(() -> PartHelper.getPartHost(level, positions.get(5))).thenReturn(sideParts);
            parts.when(() -> PartHelper.getPartHost(level, positions.get(6))).thenReturn(occupiedSide);
            parts.when(() -> PartHelper.getPartHost(level, positions.get(7))).thenReturn(differentCable);
            parts.when(() -> PartHelper.getPartHost(level, positions.get(8))).thenReturn(incompatible);
            PlacementMaterials.Requirements required = PlacementMaterials.countEligible(
                    level, player, positions, cableStack, partStack, Direction.UP);
            Assertions.assertEquals(2, required.cables());
            Assertions.assertEquals(3, required.parts());
            parts.verify(() -> PartHelper.getPartHost(level, positions.get(3)), Mockito.never());
            parts.verify(() -> PartHelper.getPartHost(level, positions.get(4)), Mockito.never());
        }
        for (BlockPos pos : positions) {
            Mockito.verify(level, Mockito.times(1)).isLoaded(pos);
        }
        Mockito.verify(level, Mockito.never()).isEmptyBlock(positions.get(3));
        Mockito.verify(level, Mockito.never()).isEmptyBlock(positions.get(4));
    }
}
