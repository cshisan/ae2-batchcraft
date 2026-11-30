package org.ae2bc.placer;

import appeng.api.features.IPlayerRegistry;
import appeng.api.parts.CableRenderMode;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.ILinkStatus;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEParts;
import appeng.parts.CableBusContainer;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.SupplierInternalInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.component.ComponentPlacerRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.MockMakers;
import org.mockito.Mockito;

import java.util.function.Consumer;

class PlacementTest {
    @Test
    void fillsAnEmptyCenterWithoutReplacingTheQuartzFiberOnAnotherSide() {
        try (Fixture fixture = new Fixture()) {
            IPart fiber = fixture.addFiber(Direction.NORTH);
            Assertions.assertEquals(1, fixture.place().placed());
            Assertions.assertSame(fiber, fixture.bus.getPart(Direction.NORTH));
            Assertions.assertNotNull(fixture.bus.getPart(null));
            Assertions.assertNotNull(fixture.bus.getPart(Direction.UP));
            fixture.assertMaterials(0, 0);
        }
    }

    @Test
    void reusesTheMatchingCableAndOnlyConsumesTheNewPart() {
        try (Fixture fixture = new Fixture()) {
            IPart cable = fixture.bus.addPart(fixture.cableItem, null, null);
            Assertions.assertEquals(1, fixture.place().placed());
            Assertions.assertSame(cable, fixture.bus.getPart(null));
            Assertions.assertNotNull(fixture.bus.getPart(Direction.UP));
            fixture.assertMaterials(1, 0);
        }
    }

    @Test
    void occupiedTargetSideIsNeverOverwrittenEvenWithoutACenterCable() {
        try (Fixture fixture = new Fixture()) {
            IPart fiber = fixture.addFiber(Direction.UP);
            Assertions.assertEquals(1, fixture.place().occupied());
            Assertions.assertSame(fiber, fixture.bus.getPart(Direction.UP));
            Assertions.assertNull(fixture.bus.getPart(null));
            fixture.assertMaterials(1, 1);
            Mockito.verify(fixture.bus, Mockito.never()).addPart(
                    Mockito.any(), Mockito.any(), Mockito.eq(fixture.player));
        }
    }

    @Test
    void differentCenterCableIsNotReplaced() {
        try (Fixture fixture = new Fixture()) {
            IPart cable = fixture.bus.addPart(AEParts.GLASS_CABLE.item(AEColor.RED), null, null);
            Assertions.assertEquals(1, fixture.place().occupied());
            Assertions.assertSame(cable, fixture.bus.getPart(null));
            Assertions.assertNull(fixture.bus.getPart(Direction.UP));
            fixture.assertMaterials(1, 1);
        }
    }

    @Test
    void rejectedCableCompatibilityDoesNotConsumeMaterialsOrModifyExistingParts() {
        try (Fixture fixture = new Fixture()) {
            IPart fiber = fixture.addFiber(Direction.NORTH);
            Mockito.doReturn(false).when(fixture.bus).canAddPart(Mockito.any(ItemStack.class), Mockito.isNull());
            Assertions.assertEquals(1, fixture.place().occupied());
            fixture.assertOnlyFiber(fiber);
            fixture.assertMaterials(1, 1);
        }
    }

    @Test
    void missingEitherMaterialRefundsTheOtherReservationAndKeepsExistingParts() {
        for (int missingSlot = 0; missingSlot < 2; missingSlot++) {
            try (Fixture fixture = new Fixture()) {
                IPart fiber = fixture.addFiber(Direction.NORTH);
                fixture.materials.setItemDirect(missingSlot, ItemStack.EMPTY);
                Assertions.assertEquals(1, fixture.place().materialFailed());
                fixture.assertOnlyFiber(fiber);
                fixture.assertMaterials(missingSlot == 0 ? 0 : 1, missingSlot == 1 ? 0 : 1);
            }
        }
    }

    @Test
    void rechecksPartCompatibilityAfterAddingTheCableAndRollsBackOnFailure() {
        try (Fixture fixture = new Fixture()) {
            IPart fiber = fixture.addFiber(Direction.NORTH);
            Mockito.doAnswer(invocation -> fixture.bus.getPart(null) == null)
                    .when(fixture.bus).canAddPart(Mockito.any(ItemStack.class), Mockito.eq(Direction.UP));
            Assertions.assertEquals(1, fixture.place().placementFailed());
            fixture.assertOnlyFiber(fiber);
            fixture.assertMaterials(1, 1);
            Mockito.verify(fixture.bus, Mockito.never()).addPart(fixture.partItem, Direction.UP, fixture.player);
        }
    }

    @Test
    void failedPartInsertionRemovesOnlyTheNewCableAndRefundsBothMaterials() {
        try (Fixture fixture = new Fixture()) {
            IPart fiber = fixture.addFiber(Direction.NORTH);
            Mockito.doReturn(null).when(fixture.bus).addPart(fixture.partItem, Direction.UP, fixture.player);
            Assertions.assertEquals(1, fixture.place().placementFailed());
            fixture.assertOnlyFiber(fiber);
            fixture.assertMaterials(1, 1);
        }
    }

    @Test
    void collisionAtEitherInsertionStageRollsBackOnlyNewPartsAndRefundsMaterials() {
        for (boolean cableFits : new boolean[]{false, true}) {
            try (Fixture fixture = new Fixture()) {
                IPart fiber = fixture.addFiber(Direction.NORTH);
                Mockito.when(fixture.level.isUnobstructed(Mockito.isNull(), Mockito.any(VoxelShape.class)))
                        .thenReturn(cableFits, false);
                Assertions.assertEquals(1, fixture.place().placementFailed());
                fixture.assertOnlyFiber(fiber);
                fixture.assertMaterials(1, 1);
            }
        }
    }

    @Test
    void canceledPlacementPreservesExistingPartsAndRefundsMaterialsWithOrWithoutReusableCable() {
        for (boolean reuseCable : new boolean[]{false, true}) {
            try (Fixture fixture = new Fixture()) {
                IPart fiber = fixture.addFiber(Direction.NORTH);
                IPart cable = reuseCable ? fixture.bus.addPart(fixture.cableItem, null, null) : null;
                Consumer<BlockEvent.EntityPlaceEvent> cancel = event -> {
                    if (event.getEntity() == fixture.player) {
                        event.setCanceled(true);
                    }
                };
                NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, cancel);
                try {
                    Assertions.assertEquals(1, fixture.place().placementFailed());
                } finally {
                    NeoForge.EVENT_BUS.unregister(cancel);
                }
                Assertions.assertSame(fiber, fixture.bus.getPart(Direction.NORTH));
                Assertions.assertSame(cable, fixture.bus.getPart(null));
                Assertions.assertNull(fixture.bus.getPart(Direction.UP));
                fixture.assertMaterials(1, 1);
                Mockito.verify(fixture.backingHost, Mockito.never()).cleanup();
            }
        }
    }

    @Test
    void placingIntoAirStillWorksAndFailedNewHostsAreCleanedUp() {
        for (boolean fits : new boolean[]{true, false}) {
            try (Fixture fixture = new Fixture()) {
                fixture.parts.when(() -> PartHelper.getPartHost(fixture.level, BlockPos.ZERO)).thenReturn(null);
                fixture.parts.when(() -> PartHelper.getOrPlacePartHost(
                        fixture.level, BlockPos.ZERO, false, fixture.player)).thenReturn(fixture.bus);
                Mockito.when(fixture.level.isEmptyBlock(BlockPos.ZERO)).thenReturn(true);
                Mockito.when(fixture.level.isUnobstructed(Mockito.isNull(), Mockito.any(VoxelShape.class)))
                        .thenReturn(fits);
                PlacementService.Result result = fixture.place();
                if (fits) {
                    Assertions.assertEquals(1, result.placed());
                    fixture.assertMaterials(0, 0);
                } else {
                    Assertions.assertEquals(1, result.placementFailed());
                    Assertions.assertTrue(fixture.bus.isEmpty());
                    Mockito.verify(fixture.backingHost).cleanup();
                    fixture.assertMaterials(1, 1);
                }
            }
        }
    }

    private static final class Fixture implements AutoCloseable {
        private final ServerLevel level = Mockito.mock(ServerLevel.class);
        private final ServerPlayer player = Mockito.mock(ServerPlayer.class);
        private final IPartHost backingHost = Mockito.mock(IPartHost.class);
        private final CableBusContainer bus = Mockito.spy(new CableBusContainer(this.backingHost));
        private final ItemStack cableStack = AEParts.GLASS_CABLE.stack(AEColor.TRANSPARENT);
        private final ItemStack partStack = ItemRegistry.PP2MP_OUTPUT.get().getDefaultInstance();
        private final IPartItem<?> cableItem = (IPartItem<?>) this.cableStack.getItem();
        private final IPartItem<?> partItem = (IPartItem<?>) this.partStack.getItem();
        private final AppEngInternalInventory materials = new AppEngInternalInventory(2);
        private final ComponentPlacerMenuHost menuHost = Mockito.mock(
                ComponentPlacerMenuHost.class, Mockito.withSettings().mockMaker(MockMakers.INLINE));
        private final MockedStatic<PartHelper> parts = Mockito.mockStatic(
                PartHelper.class, Mockito.withSettings().mockMaker(MockMakers.INLINE));
        private final MockedStatic<IPlayerRegistry> players = Mockito.mockStatic(
                IPlayerRegistry.class, Mockito.withSettings().mockMaker(MockMakers.INLINE));

        private Fixture() {
            Mockito.when(this.backingHost.getBlockEntity()).thenReturn(Mockito.mock(BlockEntity.class));
            Mockito.when(this.player.level()).thenReturn(this.level);
            Mockito.when(this.player.getItemInHand(InteractionHand.OFF_HAND)).thenReturn(ItemStack.EMPTY);
            Mockito.when(this.level.dimension()).thenReturn(Level.OVERWORLD);
            Mockito.when(this.level.isLoaded(BlockPos.ZERO)).thenReturn(true);
            Mockito.when(this.level.mayInteract(this.player, BlockPos.ZERO)).thenReturn(true);
            Mockito.when(this.level.getBlockState(BlockPos.ZERO)).thenReturn(Blocks.AIR.defaultBlockState());
            Mockito.when(this.level.isUnobstructed(Mockito.isNull(), Mockito.any(VoxelShape.class))).thenReturn(true);
            this.parts.when(() -> PartHelper.getPartHost(this.level, BlockPos.ZERO)).thenReturn(this.bus);
            this.parts.when(PartHelper::getCableRenderMode).thenReturn(CableRenderMode.STANDARD);
            ItemStack placer = new ItemStack(ItemRegistry.COMPONENT_PLACER.get());
            ComponentPlacerData.selection(placer, new ComponentPlacerSelection(
                    Level.OVERWORLD.location(), BlockPos.ZERO, BlockPos.ZERO));
            placer.set(ComponentPlacerRegistry.CABLE, new GenericStack(AEItemKey.of(this.cableStack), 1));
            placer.set(ComponentPlacerRegistry.PART, new GenericStack(AEItemKey.of(this.partStack), 1));
            Mockito.when(this.menuHost.getItemStack()).thenReturn(placer);
            Mockito.when(this.menuHost.getMaterials()).thenReturn(new SupplierInternalInventory<>(() -> this.materials));
            Mockito.when(this.menuHost.getLinkStatus()).thenReturn(ILinkStatus.ofDisconnected());
            this.materials.setItemDirect(0, this.cableStack.copy());
            this.materials.setItemDirect(1, this.partStack.copy());
        }

        private IPart addFiber(Direction side) {
            IPart fiber = this.bus.addPart(AEParts.QUARTZ_FIBER.get(), side, null);
            Assertions.assertNotNull(fiber);
            return fiber;
        }

        private PlacementService.Result place() {
            return PlacementService.place(this.player, this.menuHost);
        }

        private void assertOnlyFiber(IPart fiber) {
            Assertions.assertSame(fiber, this.bus.getPart(Direction.NORTH));
            Assertions.assertNull(this.bus.getPart(null));
            Assertions.assertNull(this.bus.getPart(Direction.UP));
            Mockito.verify(this.backingHost, Mockito.never()).cleanup();
        }

        private void assertMaterials(int expectedCables, int expectedParts) {
            int cables = 0;
            int parts = 0;
            for (int slot = 0; slot < this.materials.size(); slot++) {
                ItemStack stack = this.materials.getStackInSlot(slot);
                if (ItemStack.isSameItemSameComponents(stack, this.cableStack)) {
                    cables += stack.getCount();
                } else if (ItemStack.isSameItemSameComponents(stack, this.partStack)) {
                    parts += stack.getCount();
                }
            }
            Assertions.assertEquals(expectedCables, cables);
            Assertions.assertEquals(expectedParts, parts);
        }

        @Override
        public void close() {
            this.players.close();
            this.parts.close();
        }
    }
}
