package org.ae2bc.pattern;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.IGrid;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.crafting.*;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.capabilities.Capabilities;
import appeng.core.sync.packets.GuiDataSyncPacket;
import appeng.helpers.externalstorage.GenericStackInv;
import appeng.me.InWorldGridNode;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import appeng.menu.guisync.DataSynchronization;
import appeng.menu.locator.MenuLocator;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import appeng.menu.me.crafting.CraftAmountMenu;
import appeng.menu.me.crafting.CraftConfirmMenu;
import appeng.util.ConfigInventory;
import com.google.common.collect.ImmutableSet;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.core.constant.Pp2mpEncodingTermKeys;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.component.ComponentRegistry;
import org.ae2bc.test.MenuTestSupport;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;

class Pp2mpPatternMenuHostTest {
    private static final AEItemKey MATERIAL = AEItemKey.of(Items.STONE);
    private static final BlockPos TARGET = new BlockPos(2, 3, 4);

    /* 使用实际 PP2MP 菜单选择的能源来源执行原版存取，验证资源守恒和编码标记。 */
    @Test
    void connectedMenuUsesNetworkEnergyForTakingAndReturningPatternIngredients() throws Exception {
        Fixture fixture = new Fixture(true);
        Assertions.assertSame(fixture.host, fixture.energy);
        Assertions.assertSame(fixture.node, fixture.menu.getNetworkNode());
        Assertions.assertSame(fixture.grid, fixture.host.getGrid());
        Assertions.assertTrue((fixture.host.getActionableNode() != null));

        Assertions.assertEquals(8, fixture.extract(8));
        Assertions.assertEquals(56, fixture.stock.getAvailableStacks().get(Pp2mpPatternMenuHostTest.MATERIAL));
        ItemStack carried = Pp2mpPatternMenuHostTest.MATERIAL.toStack(8);
        fixture.menu.getProcessingInputSlots()[0].set(carried.copyWithCount(1));
        Assertions.assertEquals(Pp2mpPatternMenuHostTest.MATERIAL,
                AEItemKey.of(fixture.menu.getProcessingInputSlots()[0].getItem()));
        Assertions.assertEquals(8, carried.getCount());

        Assertions.assertEquals(8, StorageHelper.poweredInsert(fixture.energy, fixture.inventory,
                Pp2mpPatternMenuHostTest.MATERIAL, 8, fixture.menu.getActionSource()));
        Assertions.assertEquals(64, fixture.stock.getAvailableStacks().get(Pp2mpPatternMenuHostTest.MATERIAL));
        Assertions.assertTrue(fixture.availableEnergy < 100);
    }

    @Test
    void emptyNetworkEnergyCannotExtractOrInsertResources() throws Exception {
        Fixture fixture = new Fixture(true);
        fixture.availableEnergy = 0;
        Assertions.assertEquals(0, fixture.extract(8));
        Assertions.assertEquals(0, StorageHelper.poweredInsert(fixture.energy, fixture.inventory,
                Pp2mpPatternMenuHostTest.MATERIAL, 8, fixture.menu.getActionSource()));
        Assertions.assertEquals(64, fixture.stock.getAvailableStacks().get(Pp2mpPatternMenuHostTest.MATERIAL));
    }

    /* 同一个菜单和库存代理在超距、断电、节点移除后失效，恢复连接后重新可用。 */
    @Test
    void connectionChangesInvalidateStorageAndEnergyTogether() throws Exception {
        Fixture fixture = new Fixture(true);
        fixture.setDistanceSquared(64);
        Assertions.assertSame(fixture.node, fixture.host.getActionableNode());
        fixture.setDistanceSquared(64.01);
        fixture.assertDisconnected();

        fixture.setDistanceSquared(0);
        Mockito.when(fixture.node.isActive()).thenReturn(false);
        fixture.assertDisconnected();
        Mockito.when(fixture.node.isActive()).thenReturn(true);

        Mockito.when(fixture.level.getBlockEntity(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(null);
        fixture.assertDisconnected();
        Mockito.when(fixture.level.getBlockEntity(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(fixture.blockEntity);

        Assertions.assertTrue((fixture.host.getActionableNode() != null));
        Assertions.assertEquals(8, fixture.extract(8));
        Assertions.assertEquals(56, fixture.stock.getAvailableStacks().get(Pp2mpPatternMenuHostTest.MATERIAL));
    }

    @Test
    void craftingConfirmationAfterReopeningUsesTheCachedNodeOnItsCalculationThread() throws Exception {
        Fixture fixture = new Fixture(true);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(Pp2mpPatternMenuHostTest.TARGET),
                Direction.UP, Pp2mpPatternMenuHostTest.TARGET, false);
        Pp2mpPatternMenuHost reopenedHost = new Pp2mpPatternMenuHost(ItemRegistry.PP2MP_PATTERN.get(), fixture.player, 0, fixture.player.getInventory().getItem(0), hit);
        Assertions.assertSame(fixture.node, Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(5), reopenedHost::getActionableNode));

        CraftConfirmMenu confirmation = new CraftConfirmMenu(2, fixture.player.getInventory(), reopenedHost);
        ICraftingService crafting = fixture.grid.getCraftingService();
        Mockito.when(crafting.beginCraftingCalculation(Mockito.eq(fixture.level),
                        Mockito.any(ICraftingSimulationRequester.class),
                        Mockito.eq(Pp2mpPatternMenuHostTest.MATERIAL), Mockito.eq(1L),
                        Mockito.eq(CalculationStrategy.REPORT_MISSING_ITEMS)))
                .thenReturn(CompletableFuture.completedFuture(Mockito.mock(ICraftingPlan.class)));
        Assertions.assertTrue(confirmation.planJob(
                Pp2mpPatternMenuHostTest.MATERIAL, 1, CalculationStrategy.REPORT_MISSING_ITEMS));
        ArgumentCaptor<ICraftingSimulationRequester> requester = ArgumentCaptor.forClass(ICraftingSimulationRequester.class);
        Mockito.verify(crafting).beginCraftingCalculation(Mockito.eq(fixture.level), requester.capture(),
                Mockito.eq(Pp2mpPatternMenuHostTest.MATERIAL), Mockito.eq(1L),
                Mockito.eq(CalculationStrategy.REPORT_MISSING_ITEMS));
        Mockito.clearInvocations(fixture.level, fixture.player, fixture.node, fixture.nodeHost);
        Assertions.assertSame(fixture.node, Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(5), requester.getValue()::getGridNode));
        Mockito.verifyNoInteractions(fixture.level, fixture.player, fixture.node, fixture.nodeHost);
    }

    @Test
    void unloadedChunksAndChangedWorldsInvalidateTheSnapshotWithoutLookingUpCapabilities() throws Exception {
        Fixture fixture = new Fixture(true);
        Mockito.when(fixture.level.isLoaded(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(false);
        Mockito.clearInvocations(fixture.level);
        fixture.assertDisconnected();
        Mockito.verify(fixture.level, Mockito.never()).getBlockEntity(Pp2mpPatternMenuHostTest.TARGET);

        Mockito.when(fixture.level.isLoaded(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(true);
        Mockito.when(fixture.level.hasChunkAt(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(true);
        Assertions.assertSame(fixture.node, fixture.host.getActionableNode());
        Level otherLevel = Mockito.mock(Level.class);
        Mockito.when(fixture.player.level()).thenReturn(otherLevel);
        Mockito.clearInvocations(fixture.level);
        fixture.assertDisconnected();
        Mockito.verifyNoInteractions(fixture.level, otherLevel);

        Mockito.when(fixture.player.level()).thenReturn(fixture.level);
        Assertions.assertTrue((fixture.host.getActionableNode() != null));
        ICraftingSimulationRequester requester = fixture.menu::getActionSource;
        Assertions.assertSame(fixture.node, Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(5), requester::getGridNode));
    }

    @Test
    void replacingTheBoundNodeUpdatesTheSnapshotForTheCalculationThread() throws Exception {
        Fixture fixture = new Fixture(true);
        InWorldGridNode replacement = Mockito.mock(InWorldGridNode.class);
        Mockito.when(replacement.isActive()).thenReturn(true);
        Mockito.when(replacement.isExposedOnSide(Direction.UP)).thenReturn(true);
        Mockito.when(replacement.getGrid()).thenReturn(fixture.grid);
        Mockito.when(fixture.nodeHost.getGridNode(Direction.UP)).thenReturn(replacement);
        Assertions.assertSame(replacement, fixture.host.getActionableNode());

        Mockito.clearInvocations(fixture.level, fixture.player, fixture.nodeHost, replacement);
        ICraftingSimulationRequester requester = fixture.menu::getActionSource;
        Assertions.assertSame(replacement, Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(5), requester::getGridNode));
        Mockito.verifyNoInteractions(fixture.level, fixture.player, fixture.nodeHost, replacement);
    }

    @Test
    void clientHostDoesNotResolveServerNodes() throws Exception {
        Fixture fixture = new Fixture(true);
        Mockito.when(fixture.level.getServer()).thenReturn(null);
        Mockito.clearInvocations(fixture.level);
        Pp2mpPatternMenuHost clientHost = new Pp2mpPatternMenuHost(
                ItemRegistry.PP2MP_PATTERN.get(), fixture.player, 0, fixture.player.getInventory().getItem(0),
                new BlockHitResult(Vec3.atCenterOf(Pp2mpPatternMenuHostTest.TARGET),
                        Direction.UP, Pp2mpPatternMenuHostTest.TARGET, false));
        Assertions.assertNull(clientHost.getActionableNode());
        Mockito.verify(fixture.level, Mockito.never()).isLoaded(Mockito.any(BlockPos.class));
        Mockito.verify(fixture.level, Mockito.never()).getBlockEntity(Pp2mpPatternMenuHostTest.TARGET);
    }

    @Test
    void openingInAirKeepsEncodingAvailableWithoutAccessingAnyNetwork() throws Exception {
        Fixture fixture = new Fixture(false);
        Assertions.assertFalse(fixture.host.wasOpenedOnBlock());
        fixture.assertDisconnected();
        fixture.menu.getProcessingInputSlots()[0].set(Pp2mpPatternMenuHostTest.MATERIAL.toStack());
        Assertions.assertEquals(Pp2mpPatternMenuHostTest.MATERIAL,
                AEItemKey.of(fixture.menu.getProcessingInputSlots()[0].getItem()));
        Mockito.verify(fixture.level, Mockito.never()).getBlockEntity(Pp2mpPatternMenuHostTest.TARGET);
    }

    @Test
    void emptySlotsAcceptOrdinaryDropAndPlaceButRejectFakeCraftingOnBothEntryPoints() throws Exception {
        Fixture fixture = new Fixture(false);
        for (MaterialOutputMode mode : List.of(MaterialOutputMode.NORMAL, MaterialOutputMode.DROP, MaterialOutputMode.PLACE)) {
            Assertions.assertTrue(fixture.menu.supportsOutputMode(1, mode));
            MenuTestSupport.action(fixture.menu, Pp2mpEncodingTermKeys.PATTERN_OUTPUT_ATTR, "[1,0," + mode.id() + "]");
            Assertions.assertEquals(mode, fixture.menu.mode(1));
        }
        Assertions.assertFalse(fixture.menu.supportsOutputMode(1, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
        MenuTestSupport.action(fixture.menu, Pp2mpEncodingTermKeys.PATTERN_OUTPUT_ATTR, "[1,0,3]");
        fixture.menu.setOutputMode(1, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
        Assertions.assertEquals(MaterialOutputMode.PLACE, fixture.menu.mode(1));
    }

    @Test
    void directInventoryChecksPreserveResourceRestrictionsAndLargeAmounts() throws Exception {
        Fixture fixture = new Fixture(false);
        ConfigInventory inputs = fixture.host.getLogic().getEncodedInputInv();
        int slot = inputs.size() - 1;
        long amount = (long) Integer.MAX_VALUE + 1;
        inputs.setStack(slot, new GenericStack(AEFluidKey.of(Fluids.WATER), amount));
        Assertions.assertTrue(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.NORMAL));
        Assertions.assertTrue(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.PLACE));
        Assertions.assertFalse(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.DROP));
        Assertions.assertFalse(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));

        inputs.setStack(slot, new GenericStack(AEItemKey.of(Items.PAPER), amount));
        Assertions.assertTrue(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.NORMAL));
        Assertions.assertTrue(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.DROP));
        Assertions.assertFalse(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.PLACE));
        Assertions.assertTrue(fixture.menu.supportsOutputMode(slot, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
        fixture.menu.setOutputMode(slot, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
        Assertions.assertTrue(fixture.menu.hasFakeInputs());
        Assertions.assertEquals(amount, inputs.getAmount(slot));
        inputs.setStack(slot, null);
        Assertions.assertFalse(fixture.menu.hasFakeInputs());

        inputs.setStack(slot, new GenericStack(Pp2mpPatternMenuHostTest.MATERIAL, amount));
        for (MaterialOutputMode mode : MaterialOutputMode.values()) {
            Assertions.assertTrue(fixture.menu.supportsOutputMode(slot, mode));
        }
        Assertions.assertFalse(fixture.menu.supportsOutputMode(-1, MaterialOutputMode.NORMAL));
        Assertions.assertFalse(fixture.menu.supportsOutputMode(inputs.size(), MaterialOutputMode.NORMAL));
    }

    @Test
    void invalidOutputConfigurationRequestsDoNotChangeTheSlot() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.menu.setOutputMode(1, MaterialOutputMode.DROP);
        for (String request : List.of("null", "[]", "[1]", "[1,0]", "[1,0,1,0]",
                "[-1,0,1]", "[81,0,1]", "[1,-1,1]", "[1,7,1]", "[1,0,99]", "[1,0,3]")) {
            MenuTestSupport.action(fixture.menu, Pp2mpEncodingTermKeys.PATTERN_OUTPUT_ATTR, request);
            Assertions.assertEquals(MaterialOutputMode.DROP, fixture.menu.mode(1), request);
        }
    }

    @Test
    void ingredientChangesRetainCompatibleModesAndResetIncompatibleOrEmptyFakeModes() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.menu.setOutputMode(0, MaterialOutputMode.PLACE);
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.STONE));
        Assertions.assertEquals(MaterialOutputMode.PLACE, fixture.menu.mode(0));
        fixture.menu.getProcessingInputSlots()[0].set(ItemStack.EMPTY);
        Assertions.assertEquals(MaterialOutputMode.PLACE, fixture.menu.mode(0));
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.PAPER));
        Assertions.assertEquals(MaterialOutputMode.NORMAL, fixture.menu.mode(0));
        fixture.menu.setOutputMode(0, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
        Assertions.assertEquals(MaterialOutputMode.FAKE_CRAFTING_CONVERTER, fixture.menu.mode(0));
        fixture.menu.getProcessingInputSlots()[0].set(ItemStack.EMPTY);
        Assertions.assertEquals(MaterialOutputMode.NORMAL, fixture.menu.mode(0));
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.PAPER));
        Assertions.assertEquals(MaterialOutputMode.NORMAL, fixture.menu.mode(0));
    }

    @Test
    void serverSyncCarriesEmptySlotModesAndCorrectionsThroughAe2Synchronization() throws Exception {
        Fixture server = new Fixture(false);
        Fixture client = new Fixture(false);
        server.menu.setOutputMode(1, MaterialOutputMode.DROP);
        server.menu.setOutputMode(2, MaterialOutputMode.PLACE);
        server.menu.getProcessingInputSlots()[2].set(new ItemStack(Items.PAPER));
        client.menu.setOutputMode(2, MaterialOutputMode.PLACE);
        Mockito.when(client.level.isClientSide()).thenReturn(true);
        server.menu.broadcastChanges();
        Field syncField = AEBaseMenu.class.getDeclaredField("dataSync");
        syncField.setAccessible(true);
        DataSynchronization synchronization = DataSynchronization.class.cast(syncField.get(server.menu));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeVarInt(client.menu.containerId);
            synchronization.writeFull(buffer);
            client.menu.receiveServerSyncData(new GuiDataSyncPacket(buffer));
            Assertions.assertEquals(MaterialOutputMode.DROP, client.menu.mode(1));
            Assertions.assertEquals(MaterialOutputMode.NORMAL, client.menu.mode(2));
        } finally {
            buffer.release();
        }
    }

    @Test
    void encodingAndReopeningRetainInternalAndTrailingEmptySlotConfiguration() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.STONE));
        fixture.menu.getProcessingInputSlots()[2].set(new ItemStack(Items.DIRT));
        fixture.menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).get(0).set(new ItemStack(Items.DIAMOND));
        fixture.menu.setOutputMode(1, MaterialOutputMode.DROP);
        fixture.menu.setOutputMode(5, MaterialOutputMode.PLACE);
        fixture.menu.encode();
        ItemStack encoded = fixture.host.getItemStack();
        Assertions.assertTrue(Pp2mpPatternItem.hasPatternData(encoded));
        MaterialOutputAttr config = ItemStackData.get(encoded, ComponentRegistry.MATERIAL_OUTPUT_CONFIG, MaterialOutputAttr.CODEC);
        Assertions.assertNotNull(config);
        Assertions.assertEquals(MaterialOutputMode.DROP, config.mode(1));
        Assertions.assertEquals(MaterialOutputMode.PLACE, config.mode(5));
        Pp2mpPatternMenuHost reopenedHost = new Pp2mpPatternMenuHost(ItemRegistry.PP2MP_PATTERN.get(), fixture.player, 0, fixture.player.getInventory().getItem(0), null);
        Pp2mpEncodingTermMenu reopened = new Pp2mpEncodingTermMenu(2, fixture.player.getInventory(), reopenedHost);
        Assertions.assertFalse(reopened.getProcessingInputSlots()[1].hasItem());
        Assertions.assertFalse(reopened.getProcessingInputSlots()[5].hasItem());
        Assertions.assertEquals(MaterialOutputMode.DROP, reopened.mode(1));
        Assertions.assertEquals(MaterialOutputMode.PLACE, reopened.mode(5));
        reopened.resetRecipeConfiguration();
        Assertions.assertEquals(MaterialOutputMode.NORMAL, reopened.mode(1));
        Assertions.assertEquals(MaterialOutputMode.NORMAL, reopened.mode(5));
    }

    @Test
    void emptySlotSettingsAloneCannotEncodeARecipe() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.menu.setOutputMode(0, MaterialOutputMode.PLACE);
        fixture.menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).get(0).set(new ItemStack(Items.DIAMOND));
        fixture.menu.encode();
        Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
    }

    @Test
    void reopeningPreservesValidFakeInputsAndBroadcastCorrectsDirectInventoryChanges() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.GOLD_INGOT));
        fixture.menu.setOutputMode(0, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
        fixture.menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).get(0).set(new ItemStack(Items.PAPER));
        fixture.menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).get(1).set(new ItemStack(Items.DIAMOND));
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND));
        fixture.menu.encode();
        Pp2mpPatternMenuHost reopenedHost = new Pp2mpPatternMenuHost(ItemRegistry.PP2MP_PATTERN.get(), fixture.player, 0, fixture.player.getInventory().getItem(0), null);
        Pp2mpEncodingTermMenu reopened = new Pp2mpEncodingTermMenu(2, fixture.player.getInventory(), reopenedHost);
        reopened.broadcastChanges();
        Assertions.assertEquals(MaterialOutputMode.FAKE_CRAFTING_CONVERTER, reopened.mode(0));
        reopenedHost.getLogic().getEncodedInputInv().setStack(0, null);
        reopened.broadcastChanges();
        Assertions.assertEquals(MaterialOutputMode.NORMAL, reopened.mode(0));
    }

    /* 专用槽不占用产物槽，未启用假合成时拒绝客户端对隐藏标记的修改。 */
    @Test
    void markerIsIndependentAndUsesNativeGhostSlotAmountEditing() throws Exception {
        Fixture fixture = new Fixture(false);
        Assertions.assertFalse(fixture.menu.hasFakeInputs());
        fixture.menu.setFilter(fixture.menu.getRealOutputMarkerSlot().index, new ItemStack(Items.DIAMOND, 4));
        Assertions.assertNull(fixture.menu.getRealOutputMarker());
        Assertions.assertFalse(fixture.menu.isProcessingPatternSlot(fixture.menu.getRealOutputMarkerSlot()));
        fixture.fakeRecipe();
        ItemStack carried = new ItemStack(Items.DIAMOND, 4);
        fixture.menu.setCarried(carried);
        fixture.menu.setFilter(fixture.menu.getRealOutputMarkerSlot().index, carried);
        Assertions.assertTrue(fixture.menu.hasFakeInputs());
        Assertions.assertEquals(new GenericStack(AEItemKey.of(Items.DIAMOND), 4), fixture.menu.getRealOutputMarker());
        Assertions.assertEquals(4, carried.getCount());
        Assertions.assertFalse(fixture.menu.getRealOutputMarkerSlot().mayPickup(fixture.player));
        Assertions.assertTrue(fixture.menu.canModifyAmountForSlot(fixture.menu.getRealOutputMarkerSlot()));
        Assertions.assertEquals(Pp2mpEncodingTermMenu.REAL_OUTPUT_MARKER,
                fixture.menu.getSlotSemantic(fixture.menu.getRealOutputMarkerSlot()));
        Assertions.assertFalse(fixture.menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS)
                .contains(fixture.menu.getRealOutputMarkerSlot()));
    }

    @Test
    void encodingReopeningAndSerializationPreserveMarkerWithoutDeclaringItAsOutput() throws Exception {
        for (boolean connected : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(connected);
            fixture.fakeRecipe();
            fixture.menu.getProcessingOutputSlots()[1].set(new ItemStack(Items.EMERALD, 2));
            GenericStack marker = new GenericStack(AEFluidKey.of(Fluids.WATER), 4000);
            fixture.menu.getRealOutputMarkerSlot().set(GenericStack.wrapInItemStack(marker));
            fixture.menu.encode();
            RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            ItemStack encoded = fixture.host.getItemStack();
            ItemStack saved = ItemStack.of(encoded.save(new CompoundTag()));
            Assertions.assertTrue(ItemStack.matches(encoded, saved));
            Assertions.assertEquals(marker, ItemStackData.getGenericStack(saved.getTag(), ComponentRegistry.REAL_OUTPUT_MARKER));
            Pp2mpPatternDetails details = new Pp2mpPatternDetails(AEItemKey.of(saved), fixture.level);
            Assertions.assertEquals(List.of(new GenericStack(AEItemKey.of(Items.PAPER), 1),
                    new GenericStack(AEItemKey.of(Items.EMERALD), 2)), List.of(details.getOutputs()));
            Pp2mpPatternMenuHost reopenedHost = new Pp2mpPatternMenuHost(ItemRegistry.PP2MP_PATTERN.get(), fixture.player, 0, fixture.player.getInventory().getItem(0), null);
            Pp2mpEncodingTermMenu reopened = new Pp2mpEncodingTermMenu(2, fixture.player.getInventory(), reopenedHost);
            Assertions.assertEquals(marker, reopened.getRealOutputMarker());
            Assertions.assertTrue(reopened.hasFakeInputs());
            Assertions.assertEquals(AEItemKey.of(Items.EMERALD),
                    AEItemKey.of(reopened.getProcessingOutputSlots()[1].getItem()));
        }
    }

    @Test
    void missingMarkerNeverUsesSecondOutputAndLeavesBlankOrEncodedItemUntouched() throws Exception {
        for (boolean alreadyEncoded : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(false);
            fixture.fakeRecipe();
            fixture.menu.getProcessingOutputSlots()[1].set(new ItemStack(Items.DIAMOND, 4));
            if (alreadyEncoded) {
                fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
                fixture.menu.encode();
                fixture.menu.getRealOutputMarkerSlot().set(ItemStack.EMPTY);
            } else {
                fixture.host.getItemStack().setCount(4);
            }
            ItemStack before = fixture.host.getItemStack().copy();
            ItemStack previousResult = fixture.host.getLogic().getEncodedPatternInv().getStackInSlot(0).copy();
            fixture.menu.encode();
            Assertions.assertTrue(ItemStack.matches(before, fixture.host.getItemStack()));
            Assertions.assertTrue(ItemStack.matches(previousResult,
                    fixture.host.getLogic().getEncodedPatternInv().getStackInSlot(0)));
            Assertions.assertEquals(4, fixture.menu.getProcessingOutputSlots()[1].getItem().getCount());
            fixture.assertEncodingError("missing_marker");
        }
    }

    @Test
    void encodingValidatesFirstOutputMarkerIdentityAndBatchDivisibility() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        ItemStack before = fixture.host.getItemStack().copy();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 2));
        fixture.menu.getProcessingOutputSlots()[0].set(ItemStack.EMPTY);
        fixture.menu.encode();
        fixture.assertEncodingError("missing_fake_output");
        fixture.menu.getProcessingOutputSlots()[0].set(new ItemStack(Items.DIAMOND, 2));
        fixture.menu.encode();
        fixture.assertEncodingError("marker_is_fake_output");
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.GOLD_INGOT, 2));
        fixture.menu.getProcessingOutputSlots()[0].set(new ItemStack(Items.PAPER, 2));
        fixture.menu.setBatchCount(2);
        Assertions.assertEquals(2, fixture.menu.getBatchCount());
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 3));
        fixture.menu.encode();
        fixture.assertEncodingError("invalid_batch");
        Assertions.assertTrue(ItemStack.matches(before, fixture.host.getItemStack()));
    }

    @Test
    void sameItemWithDifferentComponentsIsAllowedAsMarkerAndFakeOutput() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        ItemStack namedPaper = new ItemStack(Items.PAPER);
        namedPaper.setHoverName(Component.literal("real"));
        fixture.menu.getRealOutputMarkerSlot().set(namedPaper);
        fixture.menu.encode();
        Assertions.assertTrue(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
        GenericStack marker = ItemStackData.getGenericStack(fixture.host.getItemStack().getTag(), ComponentRegistry.REAL_OUTPUT_MARKER);
        Assertions.assertNotNull(marker);
        Assertions.assertEquals(AEItemKey.of(namedPaper), marker.what());
    }

    @Test
    void hidingMarkerNeverMovesItToAnOutputAndOrdinaryEncodingDropsTheComponent() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
        fixture.menu.encode();
        fixture.menu.setOutputMode(0, MaterialOutputMode.NORMAL);
        Assertions.assertFalse(fixture.menu.hasFakeInputs());
        Assertions.assertNotNull(fixture.menu.getRealOutputMarker());
        Assertions.assertTrue(fixture.menu.getProcessingOutputSlots()[1].getItem().isEmpty());
        fixture.menu.encode();
        Assertions.assertFalse(ItemStackData.getModData(fixture.host.getItemStack()) != null && ItemStackData.getModData(fixture.host.getItemStack()).contains(ComponentRegistry.REAL_OUTPUT_MARKER));
        fixture.menu.setOutputMode(0, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
        Assertions.assertTrue(fixture.menu.hasFakeInputs());
        Assertions.assertNotNull(fixture.menu.getRealOutputMarker());
        fixture.menu.resetRecipeConfiguration();
        Assertions.assertNull(fixture.menu.getRealOutputMarker());
        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND));
        fixture.menu.clear();
        Assertions.assertNull(fixture.menu.getRealOutputMarker());
        Assertions.assertFalse(fixture.menu.hasFakeInputs());
    }

    @Test
    void outputRotationDoesNotRotateMarkerAndBatchLimitIncludesMarkerAmount() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.GOLD_INGOT, 12));
        fixture.menu.getProcessingOutputSlots()[0].set(new ItemStack(Items.PAPER, 12));
        fixture.menu.getProcessingOutputSlots()[1].set(new ItemStack(Items.EMERALD, 12));
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 8));
        fixture.menu.broadcastChanges();
        Assertions.assertEquals(4, fixture.menu.getMaximumBatchCount());
        fixture.menu.cycleProcessingOutput();
        Assertions.assertEquals(new GenericStack(AEItemKey.of(Items.DIAMOND), 8), fixture.menu.getRealOutputMarker());
        Assertions.assertEquals(AEItemKey.of(Items.EMERALD),
                AEItemKey.of(fixture.menu.getProcessingOutputSlots()[0].getItem()));
    }

    @Test
    void multipleFakeInputsKeepMarkerAvailableUntilTheLastOneIsRemoved() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND));
        fixture.menu.getProcessingInputSlots()[2].set(new ItemStack(Items.IRON_INGOT));
        fixture.menu.setOutputMode(2, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
        fixture.menu.getProcessingInputSlots()[0].set(ItemStack.EMPTY);
        Assertions.assertTrue(fixture.menu.hasFakeInputs());
        fixture.menu.getProcessingInputSlots()[2].set(ItemStack.EMPTY);
        Assertions.assertFalse(fixture.menu.hasFakeInputs());
        Assertions.assertNotNull(fixture.menu.getRealOutputMarker());
        Assertions.assertEquals(1, fixture.menu.getSlots(Pp2mpEncodingTermMenu.REAL_OUTPUT_MARKER).size());
    }

    @Test
    void successfulEncodingConsumesExactlyOneBlankAndNoMarkerItems() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        fixture.host.getItemStack().setCount(3);
        ItemStack carried = new ItemStack(Items.DIAMOND, 4);
        fixture.menu.setCarried(carried);
        fixture.menu.setFilter(fixture.menu.getRealOutputMarkerSlot().index, carried);
        fixture.menu.encode();
        Assertions.assertEquals(2, fixture.host.getItemStack().getCount());
        Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
        Assertions.assertEquals(4, carried.getCount());
        List<ItemStack> results = fixture.player.getInventory().items.stream()
                .filter(Pp2mpPatternItem::hasPatternData).toList();
        Assertions.assertEquals(1, results.size());
        Assertions.assertEquals(1, results.get(0).getCount());
        Assertions.assertEquals(new GenericStack(AEItemKey.of(Items.DIAMOND), 4),
                ItemStackData.getGenericStack(results.get(0), ComponentRegistry.REAL_OUTPUT_MARKER));
    }

    @Test
    void nativeSlotSyncRetainsLargeMarkerBeforeOutputModeSyncArrives() throws Exception {
        Fixture server = new Fixture(false);
        Fixture client = new Fixture(false);
        server.fakeRecipe();
        GenericStack marker = new GenericStack(AEItemKey.of(Items.DIAMOND), 4096);
        server.menu.getRealOutputMarkerSlot().set(GenericStack.wrapInItemStack(marker));
        client.menu.initializeContents(1, server.menu.slots.stream().map(slot -> slot.getItem().copy()).toList(),
                ItemStack.EMPTY);
        Assertions.assertEquals(marker, client.menu.getRealOutputMarker());
        Assertions.assertFalse(client.menu.hasFakeInputs());
        Mockito.when(client.level.isClientSide()).thenReturn(true);
        server.menu.broadcastChanges();
        Field syncField = AEBaseMenu.class.getDeclaredField("dataSync");
        syncField.setAccessible(true);
        DataSynchronization synchronization = DataSynchronization.class.cast(syncField.get(server.menu));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeVarInt(client.menu.containerId);
            synchronization.writeFull(buffer);
            client.menu.receiveServerSyncData(new GuiDataSyncPacket(buffer));
            Assertions.assertTrue(client.menu.hasFakeInputs());
            Assertions.assertEquals(marker, client.menu.getRealOutputMarker());
        } finally {
            buffer.release();
        }
    }

    @Test
    void stackedBlankInputsOnlySurviveClosingWithoutEncoding() throws Exception {
        for (int count : new int[]{1, 64}) {
            Fixture fixture = new Fixture(false);
            fixture.host.getItemStack().setCount(count);
            Pp2mpEncodingTermMenu editing = fixture.open(0);
            Assertions.assertFalse(ItemStackData.getModData(fixture.host.getItemStack()) != null && ItemStackData.getModData(fixture.host.getItemStack()).contains(ComponentRegistry.PATTERN_DRAFT));
            editing.getProcessingInputSlots()[2].set(new ItemStack(Items.STONE, 16));
            editing.removed(fixture.player);
            fixture.player.containerMenu = null;
            Pp2mpEncodingTermMenu reopened = fixture.open(0);
            Assertions.assertEquals(new GenericStack(Pp2mpPatternMenuHostTest.MATERIAL, 16),
                    GenericStack.fromItemStack(reopened.getProcessingInputSlots()[2].getItem()));
            Assertions.assertFalse(reopened.getProcessingInputSlots()[0].hasItem());
            Assertions.assertFalse(reopened.getProcessingOutputSlots()[0].hasItem());
            Assertions.assertEquals(count, fixture.host.getItemStack().getCount());
            Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
        }
    }

    @Test
    void nativeCraftingCancellationAndSuccessfulSubmissionKeepTheDraft() throws Exception {
        Fixture fixture = new Fixture(true, true);
        ServerPlayer player = Assertions.assertInstanceOf(ServerPlayer.class, fixture.player);
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.GOLD_INGOT, 8));
        fixture.menu.setOutputMode(0, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
        fixture.menu.getProcessingInputSlots()[2].set(GenericStack.wrapInItemStack(AEFluidKey.of(Fluids.WATER), 4000));
        fixture.menu.setOutputAttr(2, Direction.DOWN, MaterialOutputMode.NORMAL);
        fixture.menu.setOutputAttr(1, Direction.WEST, MaterialOutputMode.DROP);
        fixture.menu.getProcessingOutputSlots()[0].set(new ItemStack(Items.PAPER, 8));
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 8));
        fixture.menu.setBatchCount(4);
        Assertions.assertFalse(ItemStackData.getModData(fixture.host.getItemStack()) != null && ItemStackData.getModData(fixture.host.getItemStack()).contains(ComponentRegistry.PATTERN_DRAFT));
        MenuLocator locator = fixture.menu.getLocator();
        Assertions.assertNotNull(locator);

        ICraftingService crafting = fixture.grid.getCraftingService();
        for (boolean submit : new boolean[]{false, true}) {
            ICraftingPlan plan = Mockito.mock(ICraftingPlan.class);
            CompletableFuture<ICraftingPlan> calculation = submit
                    ? CompletableFuture.completedFuture(plan) : new CompletableFuture<>();
            Mockito.when(crafting.beginCraftingCalculation(Mockito.eq(fixture.level),
                    Mockito.any(ICraftingSimulationRequester.class), Mockito.eq(Pp2mpPatternMenuHostTest.MATERIAL),
                    Mockito.eq(1L), Mockito.eq(CalculationStrategy.REPORT_MISSING_ITEMS))).thenReturn(calculation);
            ICraftingSubmitResult result = Mockito.mock(ICraftingSubmitResult.class);
            Mockito.when(result.successful()).thenReturn(true);
            Mockito.when(crafting.submitJob(Mockito.eq(plan), Mockito.isNull(), Mockito.isNull(),
                    Mockito.eq(true), Mockito.any())).thenReturn(result);

            CraftAmountMenu.open(player, locator, Pp2mpPatternMenuHostTest.MATERIAL, 1);
            CraftAmountMenu amount = Assertions.assertInstanceOf(CraftAmountMenu.class, player.containerMenu);
            amount.confirm(1, false, submit);
            CraftConfirmMenu confirmation = Assertions.assertInstanceOf(CraftConfirmMenu.class, player.containerMenu);
            if (submit) {
                confirmation.broadcastChanges();
                Mockito.verify(crafting).submitJob(Mockito.eq(plan), Mockito.isNull(), Mockito.isNull(),
                        Mockito.eq(true), Mockito.any());
            } else {
                confirmation.goBack();
                Assertions.assertTrue(calculation.isCancelled());
                CraftAmountMenu returnedAmount = Assertions.assertInstanceOf(CraftAmountMenu.class, player.containerMenu);
                returnedAmount.confirm(0, false, false);
            }
            Pp2mpEncodingTermMenu reopened = Assertions.assertInstanceOf(Pp2mpEncodingTermMenu.class, player.containerMenu);
            Assertions.assertEquals(8, reopened.getProcessingInputSlots()[0].getItem().getCount());
            Assertions.assertTrue(reopened.hasFakeInputs());
            Assertions.assertFalse(reopened.getProcessingInputSlots()[1].hasItem());
            Assertions.assertEquals(MaterialOutputMode.DROP, reopened.mode(1));
            Assertions.assertEquals(Direction.WEST, reopened.outputDirection(1));
            Assertions.assertEquals(Direction.DOWN, reopened.outputDirection(2));
            Assertions.assertEquals(new GenericStack(AEFluidKey.of(Fluids.WATER), 4000),
                    GenericStack.fromItemStack(reopened.getProcessingInputSlots()[2].getItem()));
            Assertions.assertEquals(8, reopened.getProcessingOutputSlots()[0].getItem().getCount());
            Assertions.assertEquals(new GenericStack(AEItemKey.of(Items.DIAMOND), 8), reopened.getRealOutputMarker());
            Assertions.assertEquals(4, reopened.getBatchCount());
            Assertions.assertSame(fixture.node, reopened.getNetworkNode());
            Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
        }
    }

    @Test
    void draftBelongsToTheStackAcrossSlotsPlayersAndSplits() throws Exception {
        Fixture fixture = new Fixture(false);
        ItemStack first = fixture.host.getItemStack();
        first.setCount(64);
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.STONE, 4));
        fixture.player.getInventory().setItem(1, new ItemStack(ItemRegistry.PP2MP_PATTERN.get(), 32));
        Pp2mpEncodingTermMenu second = fixture.open(1);
        Assertions.assertFalse(second.getProcessingInputSlots()[0].hasItem());
        second.getProcessingInputSlots()[0].set(new ItemStack(Items.OAK_LOG, 8));
        Pp2mpEncodingTermMenu firstAgain = fixture.open(0);
        Assertions.assertEquals(Items.STONE, firstAgain.getProcessingInputSlots()[0].getItem().getItem());
        Pp2mpPatternDraft original = ItemStackData.get(first, ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC);
        Assertions.assertNotNull(original);
        ItemStack split = first.split(16);
        fixture.player.getInventory().setItem(2, split);
        Assertions.assertEquals(original, ItemStackData.get(split, ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC));
        Pp2mpEncodingTermMenu splitMenu = fixture.open(2);
        splitMenu.getProcessingInputSlots()[0].set(new ItemStack(Items.DIRT, 12));
        splitMenu.removed(fixture.player);
        Assertions.assertEquals(original, ItemStackData.get(first, ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC));
        Assertions.assertEquals(new GenericStack(Pp2mpPatternMenuHostTest.MATERIAL, 4), original.inputs().get(0));
        Assertions.assertNotEquals(original, ItemStackData.get(split, ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC));
        Assertions.assertEquals(48, first.getCount());
        Assertions.assertEquals(16, split.getCount());

        Fixture recipient = new Fixture(false);
        fixture.player.getInventory().setItem(2, ItemStack.EMPTY);
        recipient.player.getInventory().setItem(3, split);
        Pp2mpEncodingTermMenu moved = recipient.open(3);
        Assertions.assertEquals(Items.DIRT, moved.getProcessingInputSlots()[0].getItem().getItem());
        Assertions.assertEquals(12, moved.getProcessingInputSlots()[0].getItem().getCount());
        Assertions.assertEquals(Items.OAK_LOG, fixture.open(1).getProcessingInputSlots()[0].getItem().getItem());
    }

    @Test
    void incompleteDraftSurvivesItemSaveAndNetworkRoundTrips() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.host.getItemStack().setCount(64);
        fixture.fakeRecipe();
        fixture.menu.getProcessingOutputSlots()[0].set(ItemStack.EMPTY);
        ItemStack named = new ItemStack(Items.STONE, 7);
        named.setHoverName(Component.literal("Draft ingredient"));
        fixture.menu.getProcessingInputSlots()[2].set(named);
        fixture.menu.getProcessingInputSlots()[3].set(GenericStack.wrapInItemStack(AEFluidKey.of(Fluids.WATER), 64000));
        fixture.menu.removed(fixture.player);
        RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        ItemStack saved = ItemStack.of(fixture.host.getItemStack().save(new CompoundTag()));
        Assertions.assertTrue(ItemStack.matches(fixture.host.getItemStack(), saved));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeItem(saved);
            ItemStack transferred = buffer.readItem();
            Assertions.assertTrue(ItemStack.matches(saved, transferred));
            fixture.player.getInventory().setItem(1, transferred);
            Pp2mpEncodingTermMenu reopened = fixture.open(1);
            Assertions.assertTrue(reopened.hasFakeInputs());
            Assertions.assertNull(reopened.getRealOutputMarker());
            Assertions.assertFalse(reopened.getProcessingOutputSlots()[0].hasItem());
            Assertions.assertEquals(AEItemKey.of(named), AEItemKey.of(reopened.getProcessingInputSlots()[2].getItem()));
            Assertions.assertEquals(new GenericStack(AEFluidKey.of(Fluids.WATER), 64000),
                    GenericStack.fromItemStack(reopened.getProcessingInputSlots()[3].getItem()));
            Assertions.assertEquals(64, transferred.getCount());
            Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(transferred));
        } finally {
            buffer.release();
        }
    }

    @Test
    void clearingBlankDraftRestoresStackingButClearedEncodedDraftStaysEmpty() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
        fixture.menu.broadcastChanges();
        ItemStack blank = new ItemStack(ItemRegistry.PP2MP_PATTERN.get());
        Assertions.assertFalse(ItemStack.isSameItemSameTags(blank, fixture.host.getItemStack()));
        fixture.menu.clear();
        Assertions.assertFalse(ItemStackData.getModData(fixture.host.getItemStack()) != null && ItemStackData.getModData(fixture.host.getItemStack()).contains(ComponentRegistry.PATTERN_DRAFT));
        Assertions.assertTrue(ItemStack.isSameItemSameTags(blank, fixture.host.getItemStack()));

        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
        fixture.menu.encode();
        ItemStack encoded = fixture.host.getItemStack().copy();
        fixture.menu.clear();
        Pp2mpPatternDraft cleared = ItemStackData.get(fixture.host.getItemStack(), ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC);
        Assertions.assertNotNull(cleared);
        Assertions.assertTrue(cleared.isEmpty());
        Pp2mpEncodingTermMenu reopened = fixture.open(0);
        Assertions.assertFalse(reopened.getProcessingInputSlots()[0].hasItem());
        Assertions.assertFalse(reopened.getProcessingOutputSlots()[0].hasItem());
        Assertions.assertFalse(reopened.hasFakeInputs());
        ItemStack formalData = fixture.host.getItemStack().copy();
        ItemStackData.remove(formalData, ComponentRegistry.PATTERN_DRAFT);
        Assertions.assertTrue(ItemStack.matches(encoded, formalData));
    }

    @Test
    void repeatedEncodingKeepsRemainingBlankDraftAndRemovesItFromEveryResult() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.host.getItemStack().setCount(3);
        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
        fixture.menu.broadcastChanges();
        Pp2mpPatternDraft draft = ItemStackData.get(fixture.host.getItemStack(), ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC);
        Assertions.assertNotNull(draft);
        for (int remaining = 2; remaining >= 0; remaining--) {
            fixture.menu.encode();
            fixture.menu.broadcastChanges();
            if (remaining > 0) {
                Assertions.assertEquals(remaining, fixture.host.getItemStack().getCount());
                Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
                Assertions.assertEquals(draft, ItemStackData.get(fixture.host.getItemStack(), ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC));
            }
            List<ItemStack> results = fixture.player.getInventory().items.stream()
                    .filter(Pp2mpPatternItem::hasPatternData).toList();
            Assertions.assertEquals(3 - remaining, results.size());
            for (ItemStack result : results) {
                Assertions.assertEquals(1, result.getCount());
                Assertions.assertFalse(ItemStackData.getModData(result) != null && ItemStackData.getModData(result).contains(ComponentRegistry.PATTERN_DRAFT));
            }
        }
        Pp2mpEncodingTermMenu reopened = fixture.open(0);
        Assertions.assertTrue(reopened.hasFakeInputs());
        Assertions.assertEquals(new GenericStack(AEItemKey.of(Items.DIAMOND), 4), reopened.getRealOutputMarker());
    }

    @Test
    void editingEncodedPatternDoesNotChangeItsFormalRecipeUntilEncodingSucceeds() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
        fixture.menu.encode();
        ItemStack original = fixture.host.getItemStack().copy();
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.IRON_INGOT, 4));
        fixture.menu.getProcessingOutputSlots()[0].set(new ItemStack(Items.EMERALD, 4));
        fixture.menu.getRealOutputMarkerSlot().set(ItemStack.EMPTY);
        fixture.menu.broadcastChanges();
        fixture.menu.encode();
        fixture.assertEncodingError("missing_marker");
        Pp2mpEncodingTermMenu reopened = fixture.open(0);
        Assertions.assertEquals(Items.IRON_INGOT, reopened.getProcessingInputSlots()[0].getItem().getItem());
        Assertions.assertEquals(Items.EMERALD, reopened.getProcessingOutputSlots()[0].getItem().getItem());
        Assertions.assertNull(reopened.getRealOutputMarker());
        ItemStack formalData = fixture.host.getItemStack().copy();
        ItemStackData.remove(formalData, ComponentRegistry.PATTERN_DRAFT);
        Assertions.assertTrue(ItemStack.matches(original, formalData));
        reopened.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
        reopened.encode();
        Assertions.assertFalse(ItemStackData.getModData(fixture.host.getItemStack()) != null && ItemStackData.getModData(fixture.host.getItemStack()).contains(ComponentRegistry.PATTERN_DRAFT));
        Assertions.assertFalse(ItemStack.matches(original, fixture.host.getItemStack()));
    }

    @Test
    void idleMenusDoNotWriteDraftAndStaleHostsCannotOverwriteReplacementStacks() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.menu.broadcastChanges();
        fixture.host.saveDraft();
        Assertions.assertFalse(ItemStackData.getModData(fixture.host.getItemStack()) != null && ItemStackData.getModData(fixture.host.getItemStack()).contains(ComponentRegistry.PATTERN_DRAFT));
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.STONE));
        fixture.host.saveDraft();
        Pp2mpPatternDraft draft = ItemStackData.get(fixture.host.getItemStack(), ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC);
        Assertions.assertNotNull(draft);
        fixture.menu.broadcastChanges();
        fixture.host.saveDraft();
        Assertions.assertEquals(draft, ItemStackData.get(fixture.host.getItemStack(), ComponentRegistry.PATTERN_DRAFT, Pp2mpPatternDraft.CODEC));
        fixture.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.DIRT));
        ItemStack replacement = new ItemStack(ItemRegistry.PP2MP_PATTERN.get(), 32);
        fixture.player.getInventory().setItem(0, replacement);
        fixture.menu.removed(fixture.player);
        Assertions.assertFalse(ItemStackData.getModData(replacement) != null && ItemStackData.getModData(replacement).contains(ComponentRegistry.PATTERN_DRAFT));
        Assertions.assertEquals(32, replacement.getCount());
    }

    @Test
    void outputOnlyAndEmptySlotConfigurationDraftsAlsoSurviveReopening() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.menu.setOutputAttr(5, Direction.EAST, MaterialOutputMode.DROP);
        Pp2mpEncodingTermMenu configurationOnly = fixture.open(0);
        Assertions.assertEquals(MaterialOutputMode.DROP, configurationOnly.mode(5));
        Assertions.assertEquals(Direction.EAST, configurationOnly.outputDirection(5));
        configurationOnly.getProcessingOutputSlots()[2].set(new ItemStack(Items.DIAMOND, 32));
        Pp2mpEncodingTermMenu outputOnly = fixture.open(0);
        Assertions.assertFalse(outputOnly.getProcessingInputSlots()[0].hasItem());
        Assertions.assertFalse(outputOnly.getProcessingOutputSlots()[0].hasItem());
        Assertions.assertEquals(32, outputOnly.getProcessingOutputSlots()[2].getItem().getCount());
        Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
    }

    @Test
    void clientDraftChangesNeverWriteItemComponents() throws Exception {
        Fixture fixture = new Fixture(false);
        Mockito.when(fixture.level.isClientSide()).thenReturn(true);
        Pp2mpPatternMenuHost clientHost = new Pp2mpPatternMenuHost(ItemRegistry.PP2MP_PATTERN.get(), fixture.player, 0, fixture.player.getInventory().getItem(0), null);
        clientHost.getLogic().getEncodedInputInv().setStack(0, new GenericStack(Pp2mpPatternMenuHostTest.MATERIAL, 16));
        clientHost.setOutputAttr(MaterialOutputAttr.EMPTY.withMode(1, MaterialOutputMode.DROP));
        clientHost.getRealOutputMarker().setStack(0, new GenericStack(AEItemKey.of(Items.DIAMOND), 4));
        clientHost.saveDraft();
        clientHost.saveDraft();
        Assertions.assertFalse(ItemStackData.getModData(clientHost.getItemStack()) != null && ItemStackData.getModData(clientHost.getItemStack()).contains(ComponentRegistry.PATTERN_DRAFT));
    }

    @Test
    void fullInventoryDropsOnlyTheEncodedResultAndKeepsTheRemainingDraft() throws Exception {
        Fixture fixture = new Fixture(false);
        fixture.host.getItemStack().setCount(2);
        for (int slot = 1; slot < fixture.player.getInventory().items.size(); slot++) {
            fixture.player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        fixture.fakeRecipe();
        fixture.menu.getRealOutputMarkerSlot().set(new ItemStack(Items.DIAMOND, 4));
        fixture.menu.encode();
        ArgumentCaptor<ItemStack> dropped = ArgumentCaptor.forClass(ItemStack.class);
        Mockito.verify(fixture.player).drop(dropped.capture(), Mockito.eq(false));
        Assertions.assertEquals(1, dropped.getValue().getCount());
        Assertions.assertTrue(Pp2mpPatternItem.hasPatternData(dropped.getValue()));
        Assertions.assertFalse(ItemStackData.getModData(dropped.getValue()) != null && ItemStackData.getModData(dropped.getValue()).contains(ComponentRegistry.PATTERN_DRAFT));
        Assertions.assertEquals(1, fixture.host.getItemStack().getCount());
        Assertions.assertFalse(Pp2mpPatternItem.hasPatternData(fixture.host.getItemStack()));
        Assertions.assertTrue(ItemStackData.getModData(fixture.host.getItemStack()) != null && ItemStackData.getModData(fixture.host.getItemStack()).contains(ComponentRegistry.PATTERN_DRAFT));
    }

    @Test
    void draftSnapshotsAreImmutableAndCodecRejectsInvalidAmountsAndSlotCounts() throws Exception {
        Fixture fixture = new Fixture(false);
        List<GenericStack> inputs = new ArrayList<>();
        inputs.add(new GenericStack(Pp2mpPatternMenuHostTest.MATERIAL, 4));
        inputs.add(null);
        Pp2mpPatternDraft draft = new Pp2mpPatternDraft(inputs, List.of(), MaterialOutputAttr.EMPTY, 1, Optional.empty());
        inputs.set(0, null);
        Assertions.assertNotNull(draft.inputs().get(0));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> draft.inputs().set(0, null));
        RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        CompoundTag encoded = Assertions.assertInstanceOf(CompoundTag.class, Pp2mpPatternDraft.CODEC.encodeStart(
                NbtOps.INSTANCE, draft).getOrThrow(false, error -> {
            throw new IllegalStateException(error);
        }));
        encoded.putLong("batch_count", 0);
        Assertions.assertTrue(Pp2mpPatternDraft.CODEC.parse(
                NbtOps.INSTANCE, encoded).error().isPresent());
        Pp2mpPatternDraft oversized = new Pp2mpPatternDraft(
                Collections.nCopies(fixture.menu.getProcessingInputSlots().length + 1, null),
                List.of(), MaterialOutputAttr.EMPTY, 1, Optional.empty());
        Assertions.assertTrue(Pp2mpPatternDraft.CODEC.encodeStart(
                NbtOps.INSTANCE, oversized).error().isPresent());
        Pp2mpPatternDraft invalidAmount = new Pp2mpPatternDraft(
                List.of(new GenericStack(Pp2mpPatternMenuHostTest.MATERIAL, -1)),
                List.of(), MaterialOutputAttr.EMPTY, 1, Optional.empty());
        Assertions.assertTrue(Pp2mpPatternDraft.CODEC.encodeStart(
                NbtOps.INSTANCE, invalidAmount).error().isPresent());
    }

    private static final class Fixture {
        private final Thread serverThread = Thread.currentThread();
        private final MinecraftServer server = Mockito.mock(MinecraftServer.class);
        private final Player player;
        private final Level level = Mockito.mock(Level.class);
        private final InWorldGridNode node = Mockito.mock(InWorldGridNode.class);
        private final BlockEntity blockEntity = Mockito.mock(BlockEntity.class);
        private final IInWorldGridNodeHost nodeHost = Mockito.mock(IInWorldGridNodeHost.class);
        private final IGrid grid = Mockito.mock(IGrid.class);
        private final GenericStackInv stock = new GenericStackInv(() -> {
        }, GenericStackInv.Mode.STORAGE, 1);
        private final Pp2mpPatternMenuHost host;
        private final Pp2mpEncodingTermMenu menu;
        private final MEStorage inventory;
        private final IEnergySource energy;
        private double availableEnergy = 100;
        private int menuId = 1;

        private Fixture(boolean connected) throws Exception {
            this(connected, false);
        }

        private Fixture(boolean connected, boolean nativeMenus) throws Exception {
            this.player = nativeMenus ? Mockito.mock(ServerPlayer.class) : Mockito.mock(Player.class);
            Inventory playerInventory = new Inventory(this.player);
            RecipeManager recipes = Mockito.mock(RecipeManager.class);
            Mockito.when(this.player.level()).thenReturn(this.level);
            Mockito.when(this.player.getCommandSenderWorld()).thenReturn(this.level);
            Mockito.when(this.player.getInventory()).thenReturn(playerInventory);
            Mockito.when(this.player.getAbilities()).thenReturn(new Abilities());
            Mockito.when(this.level.registryAccess())
                    .thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
            Mockito.when(this.level.getRecipeManager()).thenReturn(recipes);
            Mockito.when(this.level.getServer()).thenReturn(this.server);
            Mockito.when(this.level.isLoaded(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(true);
            Mockito.when(this.level.hasChunkAt(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(true);
            Mockito.when(this.server.isSameThread()).thenAnswer(invocation -> Thread.currentThread() == this.serverThread);
            Pp2mpPatternItem item = ItemRegistry.PP2MP_PATTERN.get();
            playerInventory.setItem(0, new ItemStack(item));
            this.stock.setStack(0, new GenericStack(Pp2mpPatternMenuHostTest.MATERIAL, 64));
            IStorageService storageService = Mockito.mock(IStorageService.class);
            IEnergyService energyService = Mockito.mock(IEnergyService.class);
            ICraftingService craftingService = Mockito.mock(ICraftingService.class);
            Mockito.when(craftingService.getCpus()).thenReturn(ImmutableSet.of());
            Mockito.when(this.grid.getCraftingService()).thenReturn(craftingService);
            Mockito.when(storageService.getInventory()).thenReturn(this.stock);
            Mockito.when(this.grid.getStorageService()).thenReturn(storageService);
            Mockito.when(this.grid.getEnergyService()).thenReturn(energyService);
            Mockito.when(this.node.getGrid()).thenReturn(this.grid);
            Mockito.when(this.node.isActive()).thenReturn(true);
            Mockito.when(this.node.isExposedOnSide(Direction.UP)).thenReturn(true);
            Mockito.when(this.nodeHost.getGridNode(Direction.UP)).thenReturn(this.node);
            Mockito.when(this.level.getBlockEntity(Pp2mpPatternMenuHostTest.TARGET)).thenReturn(this.blockEntity);
            Mockito.when(this.blockEntity.getCapability(Capabilities.IN_WORLD_GRID_NODE_HOST))
                    .thenReturn(LazyOptional.of(() -> this.nodeHost));
            Mockito.when(energyService.extractAEPower(Mockito.anyDouble(), Mockito.any(), Mockito.any()))
                    .thenAnswer(invocation -> {
                        double requested = invocation.getArgument(0, Double.class);
                        double supplied = Math.min(requested, this.availableEnergy);
                        if (invocation.getArgument(1, Actionable.class) == Actionable.MODULATE) {
                            this.availableEnergy -= supplied;
                        }
                        return supplied;
                    });
            BlockHitResult hit = connected ? new BlockHitResult(Vec3.atCenterOf(Pp2mpPatternMenuHostTest.TARGET),
                    Direction.UP, Pp2mpPatternMenuHostTest.TARGET, false) : null;
            MenuLocator locator = MenuLocators.forInventorySlot(0);
            if (connected) {
                Mockito.when(this.player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(playerInventory.getItem(0));
                UseOnContext context = Mockito.mock(UseOnContext.class);
                Mockito.when(context.getPlayer()).thenReturn(this.player);
                Mockito.when(context.getHand()).thenReturn(InteractionHand.MAIN_HAND);
                Mockito.when(context.getClickLocation()).thenReturn(Vec3.atCenterOf(Pp2mpPatternMenuHostTest.TARGET));
                Mockito.when(context.getClickedPos()).thenReturn(Pp2mpPatternMenuHostTest.TARGET);
                Mockito.when(context.getHorizontalDirection()).thenReturn(Direction.UP);
                locator = MenuLocators.forItemUseContext(context);
            }
            this.host = new Pp2mpPatternMenuHost(item, this.player, 0, playerInventory.getItem(0), hit);
            this.menu = new Pp2mpEncodingTermMenu(1, playerInventory, this.host);
            this.menu.setLocator(locator);
            this.player.containerMenu = this.menu;
            if (this.player instanceof ServerPlayer serverPlayer) {
                MenuTestSupport.connect(serverPlayer);
                Mockito.doAnswer(invocation -> {
                    serverPlayer.containerMenu.removed(serverPlayer);
                    return null;
                }).when(serverPlayer).doCloseContainer();
                Mockito.when(serverPlayer.openMenu(Mockito.any(MenuProvider.class)))
                        .thenAnswer(invocation -> {
                            MenuProvider provider = invocation.getArgument(0, MenuProvider.class);
                            this.player.containerMenu.removed(this.player);
                            this.player.containerMenu = provider.createMenu(++this.menuId, playerInventory, this.player);
                            Assertions.assertNotNull(this.player.containerMenu);
                            return OptionalInt.of(this.menuId);
                        });
            }
            this.inventory = this.host.getInventory();
            Field energyField = MEStorageMenu.class.getDeclaredField("powerSource");
            energyField.setAccessible(true);
            this.energy = IEnergySource.class.cast(energyField.get(this.menu));
        }

        private Pp2mpEncodingTermMenu open(int slot) {
            MenuLocator locator = MenuLocators.forInventorySlot(slot);
            Pp2mpPatternMenuHost reopenedHost = locator.locate(this.player, Pp2mpPatternMenuHost.class);
            Assertions.assertNotNull(reopenedHost);
            if (this.player.containerMenu != null) {
                this.player.containerMenu.removed(this.player);
            }
            Pp2mpEncodingTermMenu reopened = new Pp2mpEncodingTermMenu(++this.menuId, this.player.getInventory(), reopenedHost);
            reopened.setLocator(locator);
            this.player.containerMenu = reopened;
            return reopened;
        }

        private void setDistanceSquared(double distance) {
            Mockito.when(this.player.distanceToSqr(2.5, 3.5, 4.5)).thenReturn(distance);
        }

        private void fakeRecipe() {
            this.menu.getProcessingInputSlots()[0].set(new ItemStack(Items.GOLD_INGOT));
            this.menu.setOutputMode(0, MaterialOutputMode.FAKE_CRAFTING_CONVERTER);
            this.menu.getProcessingOutputSlots()[0].set(new ItemStack(Items.PAPER));
        }

        private void assertEncodingError(String error) {
            Mockito.verify(this.player).displayClientMessage(Mockito.argThat(message ->
                            message.getContents() instanceof TranslatableContents contents
                                    && contents.getKey().equals("message.ae2_batchcraft.pattern.encode." + error)),
                    Mockito.eq(false));
        }

        private long extract(long amount) {
            return StorageHelper.poweredExtraction(this.energy, this.inventory,
                    Pp2mpPatternMenuHostTest.MATERIAL, amount, this.menu.getActionSource());
        }

        private void assertDisconnected() {
            Assertions.assertNull(this.host.getActionableNode());
            ICraftingSimulationRequester requester = this.menu::getActionSource;
            Assertions.assertNull(Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), requester::getGridNode));
            Assertions.assertNull(this.host.getGrid());
            Assertions.assertFalse((this.host.getActionableNode() != null));
            Assertions.assertTrue(this.inventory.getAvailableStacks().isEmpty());
            Assertions.assertEquals(0, this.energy.extractAEPower(8, Actionable.MODULATE, PowerMultiplier.ONE));
            Assertions.assertEquals(0, this.extract(8));
            Assertions.assertEquals(64, this.stock.getAvailableStacks().get(Pp2mpPatternMenuHostTest.MATERIAL));
            Assertions.assertEquals(100, this.availableEnergy);
        }
    }
}
