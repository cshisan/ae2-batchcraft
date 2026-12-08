package org.ae2bc.part;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.*;
import appeng.api.storage.MEStorage;
import appeng.capabilities.Capabilities;
import appeng.parts.AEBasePart;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.minecraftforge.items.ItemStackHandler;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.core.dispatch.TaskSplitMode;
import org.ae2bc.core.part.InputConfig;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.core.unit.ReturnMode;
import org.ae2bc.core.unit.UnitPortType;
import org.ae2bc.fake_crafting_converter.FakeCraftingConverterBlockEntity;
import org.ae2bc.part.general.Pp2mpGridService;
import org.ae2bc.part.input.Pp2mpInputData;
import org.ae2bc.part.input.Pp2mpInputLogic;
import org.ae2bc.part.input.Pp2mpInputPart;
import org.ae2bc.part.output.Pp2mpOutputData;
import org.ae2bc.part.output.Pp2mpOutputLogic;
import org.ae2bc.part.output.Pp2mpOutputPart;
import org.ae2bc.part.task.Pp2mpTaskData;
import org.ae2bc.part.task.Pp2mpTaskEndpoint;
import org.ae2bc.part.task.Pp2mpTaskLogic;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerData;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerLogic;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerPart;
import org.ae2bc.part.unit.port.base.Pp2mpUnitOutputTypePortData;
import org.ae2bc.part.unit.port.base.Pp2mpUnitOutputTypePortPart;
import org.ae2bc.part.unit.port.part.Pp2mpUnitTransferPortPart;
import org.ae2bc.pattern.*;
import org.ae2bc.pattern.PatternTestSupport.ScaledPattern;
import org.ae2bc.registry.BlockRegistry;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.component.ComponentRegistry;
import org.ae2bc.storage.PendingMaterial;
import org.ae2bc.storage.ProductExtractor;
import org.ae2bc.storage.ReceiveInventory;
import org.ae2bc.test.CapabilityTestSupport;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

class TaskLifecycleTest {
    private static final AEKey PRODUCT = AEItemKey.of(Items.DIAMOND);
    private static final AEKey BYPRODUCT = AEItemKey.of(Items.GOLD_INGOT);

    private static IPatternDetails recipe(long input, long output) {
        return PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(AEItemKey.of(Items.STONE), input))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(PRODUCT, output))).toArray(new GenericStack[0])));
    }

    private static KeyCounter[] materials(long amount) {
        KeyCounter[] inputs = {new KeyCounter()};
        inputs[0].add(AEItemKey.of(Items.STONE), amount);
        return inputs;
    }

    @Test
    void disabledOutputPrecheckRequiresEveryResourceInterfaceAndSkipsItemAndFluidSimulation() {
        for (boolean fluidInterface : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(false);
            Pp2mpOutputData data = Assertions.assertInstanceOf(Pp2mpOutputData.class, fixture.data);
            Pp2mpOutputLogic logic = Assertions.assertInstanceOf(Pp2mpOutputLogic.class, fixture.logic);
            data.apply(InputConfig.builder(InputConfig.DEFAULT).inputPrecheck(false).build());
            ServerLevel level = fixture.prepareOutput();
            ItemStackHandler items = Mockito.spy(new ItemStackHandler(1));
            items.setStackInSlot(0, new ItemStack(Items.DIRT, 64));
            FluidTank fluids = Mockito.spy(new FluidTank(1000));
            fluids.setFluid(new FluidStack(Fluids.LAVA, 1000));
            CapabilityTestSupport capabilities = new CapabilityTestSupport(level);
            capabilities.set(BlockPos.ZERO.north(), Direction.SOUTH, ForgeCapabilities.ITEM_HANDLER, items);
            if (fluidInterface) {
                capabilities.set(BlockPos.ZERO.north(), Direction.SOUTH, ForgeCapabilities.FLUID_HANDLER, fluids);
            }
            AEKey item = AEItemKey.of(Items.STONE);
            AEKey fluid = AEFluidKey.of(Fluids.WATER);
            IPatternDetails pattern = PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(item, 2), new GenericStack(fluid, 500))).toArray(new GenericStack[0]),
                    (List.of(new GenericStack(PRODUCT, 1))).toArray(new GenericStack[0])));
            KeyCounter[] inputs = {new KeyCounter(), new KeyCounter()};
            inputs[0].add(item, 2);
            inputs[1].add(fluid, 500);
            Assertions.assertEquals(fluidInterface,
                    logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), UUID.randomUUID()));
            Mockito.verify(items, Mockito.never()).insertItem(
                    Mockito.anyInt(), Mockito.any(ItemStack.class), Mockito.anyBoolean());
            Mockito.verify(fluids, Mockito.never()).fill(
                    Mockito.any(FluidStack.class), Mockito.any(IFluidHandler.FluidAction.class));
            if (fluidInterface) {
                Assertions.assertFalse(logic.drainPendingInputs());
                items.setStackInSlot(0, ItemStack.EMPTY);
                fluids.setFluid(FluidStack.EMPTY);
                Assertions.assertTrue(logic.drainPendingInputs());
                Assertions.assertTrue(data.getPendingInputs().isEmpty());
                Assertions.assertEquals(2, items.getStackInSlot(0).getCount());
                Assertions.assertEquals(500, fluids.getFluidAmount());
            } else {
                Assertions.assertFalse(data.isTaskActive());
                Assertions.assertTrue(data.getPendingInputs().isEmpty());
            }
        }
    }

    @Test
    void disabledOutputPrecheckBuffersFullTargetAndResumesOnlyUnsentMaterials() {
        Fixture fixture = new Fixture(false, false);
        Pp2mpOutputData data = Assertions.assertInstanceOf(Pp2mpOutputData.class, fixture.data);
        Pp2mpOutputLogic logic = Assertions.assertInstanceOf(Pp2mpOutputLogic.class, fixture.logic);
        ServerLevel level = fixture.prepareOutput();
        MEStorage machine = Mockito.mock(MEStorage.class);
        new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, Capabilities.STORAGE, machine);
        AEKey material = AEItemKey.of(Items.STONE);
        IPatternDetails pattern = PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(material, 8))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(PRODUCT, 1))).toArray(new GenericStack[0])));
        KeyCounter[] inputs = {new KeyCounter()};
        inputs[0].add(material, 8);
        Assertions.assertFalse(logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), UUID.randomUUID()));
        data.apply(InputConfig.builder(InputConfig.DEFAULT).blocking(false).inputPrecheck(false).build());
        Mockito.clearInvocations(machine);
        Assertions.assertTrue(logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), UUID.randomUUID()));
        Mockito.verify(machine, Mockito.never()).insert(Mockito.any(), Mockito.anyLong(),
                Mockito.eq(Actionable.SIMULATE), Mockito.any());
        Assertions.assertFalse(logic.drainPendingInputs());
        Assertions.assertFalse(logic.canAcceptTask());
        Assertions.assertEquals(8L, data.getPendingInputs().get(null).get(material));
        data.apply(InputConfig.builder(InputConfig.DEFAULT).blocking(false).inputPrecheck(true).build());
        Mockito.when(machine.insert(Mockito.eq(material), Mockito.anyLong(),
                Mockito.eq(Actionable.MODULATE), Mockito.any())).thenAnswer(
                call -> Math.min(3L, call.getArgument(1, Long.class)));
        Assertions.assertTrue(logic.drainPendingInputs());
        Assertions.assertEquals(5L, data.getPendingInputs().get(null).get(material));
        CompoundTag saved = new CompoundTag();
        HolderLookup.Provider registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        data.writeToNBT(saved);
        data.readFromNBT(saved);
        Assertions.assertEquals(5L, data.getPendingInputs().get(null).get(material));
        logic.drainPendingInputs();
        logic.drainPendingInputs();
        Assertions.assertTrue(data.getPendingInputs().isEmpty());
        Assertions.assertTrue(logic.canAcceptTask());
    }

    @Test
    void disablingPrecheckDoesNotOverrideCraftingMachineRejection() {
        Fixture fixture = new Fixture(false);
        Pp2mpOutputData data = Assertions.assertInstanceOf(Pp2mpOutputData.class, fixture.data);
        data.apply(InputConfig.builder(InputConfig.DEFAULT).inputPrecheck(false).build());
        ServerLevel level = fixture.prepareOutput();
        ICraftingMachine machine = Mockito.mock(ICraftingMachine.class);
        new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, Capabilities.CRAFTING_MACHINE, machine);
        Mockito.when(machine.acceptsPlans()).thenReturn(true);
        AEKey material = AEItemKey.of(Items.STONE);
        IPatternDetails pattern = PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(material, 1))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(PRODUCT, 1))).toArray(new GenericStack[0])));
        KeyCounter[] inputs = {new KeyCounter()};
        inputs[0].add(material, 1);
        Assertions.assertFalse(fixture.logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), UUID.randomUUID()));
        Assertions.assertTrue(data.getPendingInputs().isEmpty());
        Assertions.assertFalse(data.isTaskActive());
    }

    /* 原样板仅声明票据和显式副产物，机器适配使用独立标记生成内部真实配方。 */
    @Test
    void craftingMachineReceivesRealPlanWithoutAddingMarkerToPublicPatternOutputs() {
        Fixture fixture = new Fixture(false, false);
        ServerLevel level = fixture.prepareOutput();
        ICraftingMachine machine = Mockito.mock(ICraftingMachine.class);
        new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, Capabilities.CRAFTING_MACHINE, machine);
        Mockito.when(machine.acceptsPlans()).thenReturn(true);
        AEItemKey material = AEItemKey.of(Items.STONE);
        ItemStack inputTicket = new ItemStack(Items.PAPER);
        inputTicket.setHoverName(Component.literal("input"));
        ItemStack outputTicket = new ItemStack(Items.PAPER);
        outputTicket.setHoverName(Component.literal("output"));
        AEItemKey inputKey = AEItemKey.of(inputTicket);
        AEItemKey outputKey = AEItemKey.of(outputTicket);
        FakeCraftingConverterBlockEntity converter = new FakeCraftingConverterBlockEntity(
                BlockPos.ZERO, BlockRegistry.FAKE_CRAFTING_CONVERTER.get().defaultBlockState());
        converter.setMarker(0, inputKey);
        converter.setMarker(9, outputKey);
        converter.setLevel(level);
        Mockito.when(fixture.grid.getMachines(FakeCraftingConverterBlockEntity.class)).thenReturn(Set.of(converter));
        ItemStack encoded = Pp2mpPatternItem.encodePattern(
                PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(material, 5), new GenericStack(inputKey, 1))).toArray(new GenericStack[0]),
                        (List.of(new GenericStack(outputKey, 1), new GenericStack(BYPRODUCT, 2))).toArray(new GenericStack[0])),
                MaterialOutputAttr.EMPTY.withMode(1, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
        ItemStackData.setGenericStack(encoded, ComponentRegistry.REAL_OUTPUT_MARKER, new GenericStack(PRODUCT, 5));
        IPatternDetails pattern = new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
        KeyCounter[] inputs = {new KeyCounter(), new KeyCounter()};
        inputs[0].add(material, 5);
        inputs[1].add(inputKey, 1);
        UUID taskId = UUID.randomUUID();
        Assertions.assertTrue(converter.acceptTaskInputs(taskId, converter.planTask(pattern, inputs)));
        Mockito.when(machine.pushPattern(Mockito.any(IPatternDetails.class),
                Mockito.any(KeyCounter[].class), Mockito.eq(Direction.SOUTH))).thenAnswer(call -> {
            IPatternDetails realPattern = call.getArgument(0, IPatternDetails.class);
            Assertions.assertEquals(PRODUCT, realPattern.getPrimaryOutput().what());
            Assertions.assertEquals(List.of(new GenericStack(PRODUCT, 5), new GenericStack(BYPRODUCT, 2)),
                    List.of(realPattern.getOutputs()));
            Assertions.assertEquals(Map.of(material, 5L),
                    Pp2mpTaskPlan.amounts(call.getArgument(1, KeyCounter[].class)));
            return true;
        });
        Assertions.assertTrue(fixture.logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), taskId));
        Mockito.verify(machine).pushPattern(Mockito.any(IPatternDetails.class),
                Mockito.any(KeyCounter[].class), Mockito.eq(Direction.SOUTH));
        Assertions.assertEquals(List.of(new GenericStack(outputKey, 1), new GenericStack(BYPRODUCT, 2)),
                List.of(pattern.getOutputs()));
        Assertions.assertEquals(Set.of(PRODUCT, BYPRODUCT), fixture.logic.exactReturnKeys());
        fixture.insert(PRODUCT, 4);
        Assertions.assertFalse(fixture.stored.containsKey(outputKey));
        fixture.insert(PRODUCT, 1);
        Assertions.assertEquals(1, fixture.stored.get(outputKey));
        Assertions.assertFalse(fixture.data.isTaskActive());
    }

    @Test
    void outputNonblockingWaitsForPartialDeliveryAndKeepsSeparateTasks() {
        Fixture fixture = new Fixture(false, false);
        Pp2mpOutputData data = Assertions.assertInstanceOf(Pp2mpOutputData.class, fixture.data);
        Pp2mpOutputLogic logic = Assertions.assertInstanceOf(Pp2mpOutputLogic.class, fixture.logic);
        ServerLevel level = fixture.prepareOutput();
        MEStorage machine = Mockito.mock(MEStorage.class);
        AtomicLong delivered = new AtomicLong();
        Mockito.when(machine.insert(Mockito.any(AEKey.class), Mockito.anyLong(),
                Mockito.any(Actionable.class), Mockito.any(IActionSource.class))).thenAnswer(call -> {
            long requested = call.getArgument(1, Long.class);
            if (call.getArgument(2, Actionable.class) == Actionable.SIMULATE) {
                return requested;
            }
            long inserted = Math.min(requested, 1);
            delivered.addAndGet(inserted);
            return inserted;
        });
        new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, Capabilities.STORAGE, machine);
        AEKey material = AEItemKey.of(Items.STONE);
        IPatternDetails pattern = PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(material, 2))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(PRODUCT, 1))).toArray(new GenericStack[0])));
        KeyCounter[] inputs = {new KeyCounter()};
        inputs[0].add(material, 2);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        Assertions.assertTrue(logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), first));
        Assertions.assertFalse(logic.canAcceptTask());
        logic.drainPendingInputs();
        Assertions.assertFalse(logic.canAcceptTask());
        Assertions.assertEquals(1L, data.getPendingInputs().get(null).get(material));
        logic.drainPendingInputs();
        Assertions.assertTrue(logic.canAcceptTask());
        Assertions.assertTrue(logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), second));
        Assertions.assertEquals(1, fixture.insert(PRODUCT, 1));
        Assertions.assertEquals(Set.of(second), data.getTasks().keySet());
        Assertions.assertFalse(logic.canAcceptTask());
        logic.drainPendingInputs();
        logic.drainPendingInputs();
        Assertions.assertEquals(4, delivered.get());
        Assertions.assertEquals(64, fixture.insert(PRODUCT, 64));
        Assertions.assertFalse(data.isTaskActive());
        Assertions.assertTrue(logic.canAcceptTask());
    }

    @Test
    void batchTemplateDoesNotSharePendingAmountsOrCacheRejectedCapacity() {
        Pp2mpTaskPlan.InputTemplate template = new Pp2mpTaskPlan.InputTemplate(TaskLifecycleTest.recipe(5, 1));
        Fixture first = new Fixture(false);
        Fixture second = new Fixture(false);
        ItemStackHandler limited = new ItemStackHandler(1);
        ItemStackHandler empty = new ItemStackHandler(1);
        limited.setStackInSlot(0, new ItemStack(Items.DIRT, 64));
        new CapabilityTestSupport(first.prepareOutput()).set(BlockPos.ZERO.north(), Direction.SOUTH, ForgeCapabilities.ITEM_HANDLER, limited);
        new CapabilityTestSupport(second.prepareOutput()).set(BlockPos.ZERO.north(), Direction.SOUTH, ForgeCapabilities.ITEM_HANDLER, empty);
        UUID task = UUID.randomUUID();
        Assertions.assertFalse(first.logic.tryAcceptBatch(template, IActionSource.empty(), task));
        Assertions.assertTrue(second.logic.tryAcceptBatch(template, IActionSource.empty(), UUID.randomUUID()));
        limited.setStackInSlot(0, new ItemStack(Items.STONE, 61));
        Pp2mpOutputData firstData = Assertions.assertInstanceOf(Pp2mpOutputData.class, first.data);
        firstData.apply(InputConfig.builder(InputConfig.DEFAULT).inputPrecheck(false).build());
        Assertions.assertTrue(first.logic.tryAcceptBatch(template, IActionSource.empty(), task));
        Assertions.assertInstanceOf(Pp2mpOutputLogic.class, first.logic).drainPendingInputs();
        Assertions.assertEquals(2L, firstData.getPendingInputs().get(null).get(AEItemKey.of(Items.STONE)));
        second.processMachine(empty, 5, 1);
        Assertions.assertEquals(5L, template.externalInputs().get(null).get(AEItemKey.of(Items.STONE)));
        limited.setStackInSlot(0, ItemStack.EMPTY);
        first.processMachine(limited, 2, 1);
    }

    @Test
    void compiledDirectionalPlanRechecksSharedHandlerCapacityOnEveryAttempt() {
        AEKey material = AEItemKey.of(Items.STONE);
        ItemStack encoded = Pp2mpPatternItem.encodePattern(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(material, 2), new GenericStack(material, 4))).toArray(new GenericStack[0]),
                        (List.of(new GenericStack(PRODUCT, 1))).toArray(new GenericStack[0])),
                MaterialOutputAttr.EMPTY.withDirection(0, Direction.EAST).withDirection(1, Direction.UP));
        IPatternDetails pattern = new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
        Pp2mpTaskPlan.InputTemplate template = new Pp2mpTaskPlan.InputTemplate(pattern);
        for (boolean compiled : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(false);
            ItemStackHandler shared = new ItemStackHandler(1);
            shared.setStackInSlot(0, new ItemStack(Items.STONE, 59));
            CapabilityTestSupport capabilities = new CapabilityTestSupport(fixture.prepareOutput());
            capabilities.set(BlockPos.ZERO.north(), Direction.SOUTH, ForgeCapabilities.ITEM_HANDLER, shared);
            capabilities.set(BlockPos.ZERO.north(), Direction.EAST, ForgeCapabilities.ITEM_HANDLER, shared);
            capabilities.set(BlockPos.ZERO.north(), Direction.UP, ForgeCapabilities.ITEM_HANDLER, shared);
            UUID task = UUID.randomUUID();
            Assertions.assertFalse(compiled
                    ? fixture.logic.tryAcceptBatch(template, IActionSource.empty(), task)
                    : fixture.logic.tryAcceptTask(pattern, template.offer(), IActionSource.empty(), task));
            Assertions.assertEquals(59, shared.getStackInSlot(0).getCount());
            shared.setStackInSlot(0, ItemStack.EMPTY);
            Assertions.assertTrue(compiled
                    ? fixture.logic.tryAcceptBatch(template, IActionSource.empty(), task)
                    : fixture.logic.tryAcceptTask(pattern, template.offer(), IActionSource.empty(), task));
            fixture.processMachine(shared, 6, 1);
        }
        Assertions.assertEquals(Map.of(material, 2L), template.externalInputs().get(Direction.EAST));
        Assertions.assertEquals(Map.of(material, 4L), template.externalInputs().get(Direction.UP));
    }

    @Test
    void rejectedCraftingMachineCannotMutateTheNextBatchOrInputOwnership() {
        Fixture fixture = new Fixture(false);
        Pp2mpInputData input = new Pp2mpInputData(() -> {
        }, () -> {
        });
        Pp2mpInputLogic logic = fixture.input(input, new ItemStackHandler(1));
        ServerLevel level = Assertions.assertInstanceOf(ServerLevel.class, fixture.part.getLevel());
        ICraftingMachine machine = Mockito.mock(ICraftingMachine.class);
        new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, Capabilities.CRAFTING_MACHINE, machine);
        Mockito.when(machine.acceptsPlans()).thenReturn(true);
        List<KeyCounter[]> offers = new ArrayList<>();
        Mockito.when(machine.pushPattern(Mockito.any(IPatternDetails.class),
                Mockito.any(KeyCounter[].class), Mockito.eq(Direction.SOUTH))).thenAnswer(call -> {
            KeyCounter[] offered = call.getArgument(1, KeyCounter[].class);
            Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 5L), Pp2mpTaskPlan.amounts(offered));
            offers.add(offered);
            offered[0].clear();
            return offers.size() > 1;
        });
        Assertions.assertTrue(logic.pushPattern(TaskLifecycleTest.recipe(5, 1), TaskLifecycleTest.materials(10)));
        Assertions.assertFalse(logic.dispatchBatchTask());
        Assertions.assertEquals(10, input.getBatchInputs()[0].get(AEItemKey.of(Items.STONE)));
        for (int tick = 1; tick <= 2; tick++) {
            Mockito.when(level.getGameTime()).thenReturn((long) tick);
            logic.wakeBatchDispatcher();
            Assertions.assertTrue(logic.dispatchBatchTask());
            Assertions.assertEquals(1, fixture.insert(PRODUCT, 1));
        }
        Assertions.assertFalse(input.hasBatchTask());
        Assertions.assertTrue(logic.storedInputs().isEmpty());
        Assertions.assertEquals(3, offers.size());
        Assertions.assertNotSame(offers.get(0), offers.get(1));
        Assertions.assertNotSame(offers.get(1)[0], offers.get(2)[0]);
    }

    @Test
    void craftingMachineGetsEachCompletePlanWithoutMergingConcurrentTasks() {
        Fixture fixture = new Fixture(false, false);
        Pp2mpOutputData data = Assertions.assertInstanceOf(Pp2mpOutputData.class, fixture.data);
        ServerLevel level = fixture.prepareOutput();
        ICraftingMachine machine = Mockito.mock(ICraftingMachine.class);
        new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, Capabilities.CRAFTING_MACHINE, machine);
        Mockito.when(machine.acceptsPlans()).thenReturn(true);
        Mockito.when(machine.pushPattern(Mockito.any(IPatternDetails.class),
                Mockito.any(KeyCounter[].class), Mockito.any(Direction.class))).thenReturn(true);
        AEKey material = AEItemKey.of(Items.STONE);
        IPatternDetails pattern = PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(material, 5))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(PRODUCT, 5))).toArray(new GenericStack[0])));
        KeyCounter[] inputs = {new KeyCounter()};
        inputs[0].add(material, 5);
        for (int index = 0; index < 2; index++) {
            Assertions.assertTrue(fixture.logic.tryAcceptTask(pattern, inputs, IActionSource.empty(), UUID.randomUUID()));
        }
        Mockito.verify(machine, Mockito.times(2)).pushPattern(
                Mockito.same(pattern), Mockito.same(inputs), Mockito.eq(Direction.SOUTH));
        Assertions.assertEquals(2, data.getTasks().size());
        Assertions.assertEquals(5, fixture.insert(PRODUCT, 5));
        Assertions.assertEquals(1, data.getTasks().size());
        Assertions.assertEquals(Map.of(PRODUCT, 5L), TaskTestSupport.remaining(data));
    }

    @Test
    void unrelatedTasksMayFinishOutOfOrderWithoutLosingTheDelivery() {
        for (boolean manager : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(manager);
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            fixture.data.begin(Map.of(PRODUCT, 9L), PRODUCT, first, null);
            fixture.data.begin(Map.of(BYPRODUCT, 3L), BYPRODUCT, second, null);
            Assertions.assertEquals(3, fixture.insert(BYPRODUCT, 3));
            Assertions.assertEquals(Set.of(first), fixture.data.getTasks().keySet());
            Assertions.assertTrue(fixture.logic.hasAcceptedTask(first));
            Assertions.assertTrue(fixture.logic.hasAcceptedTask(second));
            Assertions.assertEquals(64, fixture.insert(PRODUCT, 64));
            Assertions.assertEquals(64L, fixture.stored.get(PRODUCT));
            Assertions.assertFalse(fixture.data.isTaskActive());
        }
    }

    @Test
    void resettingMultipleTasksRecoversOnlyMaterialsStillOwnedByEndpoint() {
        for (boolean manager : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(manager);
            fixture.data.begin(Map.of(PRODUCT, 9L), PRODUCT, UUID.randomUUID(), null);
            fixture.data.begin(Map.of(BYPRODUCT, 3L), BYPRODUCT, UUID.randomUUID(), null);
            if (fixture.data instanceof Pp2mpUnitManagerData data) {
                data.getPlannedSend().add(new PendingMaterial(
                        new GenericStack(PRODUCT, 2), MaterialOutputMode.NORMAL, 0));
            } else if (fixture.data instanceof Pp2mpOutputData data) {
                data.getPendingInputs().put(null, new LinkedHashMap<>(Map.of(PRODUCT, 2L)));
            }
            fixture.logic.resetTaskState();
            Assertions.assertTrue(fixture.data.isCancelRequested());
            Assertions.assertEquals(Map.of(PRODUCT, 2L), fixture.data.getInputRecovery());
            fixture.logic.drainTaskRecovery();
            Assertions.assertFalse(fixture.data.isTaskActive());
            Assertions.assertEquals(Map.of(PRODUCT, 2L), fixture.stored);
        }
    }

    /* 两类端点都接收完整交付：拆批后等待五个产物，整单交付等待一百个。 */
    @Test
    void bothEndpointsUseDeliveredPatternAmountsForBatchAndFullTasks() {
        for (boolean manager : new boolean[]{false, true}) {
            for (boolean batch : new boolean[]{false, true}) {
                Fixture fixture = new Fixture(manager);
                AEKey material = AEItemKey.of(Items.STONE);
                AEKey second = AEItemKey.of(Items.DIRT);
                ItemStack encoded = Pp2mpPatternItem.encodePattern(
                        PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(material, 100), new GenericStack(second, 100))).toArray(new GenericStack[0]),
                                (List.of(new GenericStack(PRODUCT, 100))).toArray(new GenericStack[0])), MaterialOutputAttr.EMPTY);
                ItemStackData.set(encoded, ComponentRegistry.PATTERN_BATCH_COUNT, Codec.LONG, 20L);
                IPatternDetails pattern = new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
                KeyCounter[] inputs = {new KeyCounter(), new KeyCounter()};
                inputs[0].add(material, 100);
                inputs[1].add(second, 100);
                if (batch) {
                    Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(pattern, inputs, null);
                    pattern = Pp2mpTaskPlan.restore(plan.pattern(), null);
                    inputs = new Pp2mpTaskPlan.InputTemplate(pattern).offer(plan.inputs());
                }
                long amount = batch ? 5 : 100;
                ICraftingMachine machine = Mockito.mock(ICraftingMachine.class);
                if (manager) {
                    Pp2mpUnitOutputTypePortPart port = Mockito.mock(Pp2mpUnitOutputTypePortPart.class);
                    Pp2mpUnitOutputTypePortData portData = new Pp2mpUnitOutputTypePortData(() -> {
                    }, () -> {
                    });
                    portData.setSyncEnabled(false);
                    Mockito.when(port.getType()).thenReturn(UnitPortType.TRANSFER);
                    Mockito.when(port.getEndpointId()).thenReturn("transfer");
                    Mockito.when(port.getData()).thenReturn(portData);
                    Mockito.when(port.output(Mockito.any(Pp2mpUnitManagerPart.class),
                                    Mockito.any(GenericStack.class), Mockito.any(MaterialOutputMode.class),
                                    Mockito.any(Actionable.class)))
                            .thenAnswer(call -> call.getArgument(1, GenericStack.class).amount());
                    Pp2mpGridService service = fixture.grid.getService(Pp2mpGridService.class);
                    Mockito.when(service.getOutputPorts(Mockito.anyShort(), Mockito.anyShort(),
                            Mockito.eq(UnitPortType.TRANSFER))).thenReturn(List.of(port));
                } else {
                    ServerLevel level = fixture.prepareOutput();
                    new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, Capabilities.CRAFTING_MACHINE, machine);
                    Mockito.when(machine.acceptsPlans()).thenReturn(true);
                    Mockito.when(machine.pushPattern(Mockito.any(IPatternDetails.class),
                            Mockito.any(KeyCounter[].class), Mockito.any(Direction.class))).thenReturn(true);
                }
                Assertions.assertTrue(fixture.logic.tryAcceptTask(
                        pattern, inputs, IActionSource.empty(), UUID.randomUUID()));
                Assertions.assertEquals(Map.of(PRODUCT, amount), TaskTestSupport.remaining(fixture.data));
                if (fixture.data instanceof Pp2mpUnitManagerData data) {
                    Assertions.assertEquals(List.of(
                                    new GenericStack(material, amount), new GenericStack(second, amount)),
                            data.getPlannedSend().stream().map(entry -> entry.stack()).toList());
                    data.getPlannedSend().clear();
                } else {
                    Mockito.verify(machine).pushPattern(
                            Mockito.same(pattern), Mockito.same(inputs), Mockito.eq(Direction.SOUTH));
                    Assertions.assertEquals(Map.of(material, amount, second, amount),
                            Pp2mpTaskPlan.amounts(inputs));
                }
                Assertions.assertEquals(amount - 1, fixture.insert(PRODUCT, amount - 1));
                Assertions.assertTrue(fixture.data.isTaskActive());
                Assertions.assertEquals(1, fixture.insert(PRODUCT, 1));
                Assertions.assertFalse(fixture.data.isTaskActive());
            }
        }
    }

    @Test
    void ordinaryInputDispatchDoesNotConsultConflictingConverters() {
        Pp2mpInputPart part = Mockito.mock(Pp2mpInputPart.class);
        Pp2mpInputData data = new Pp2mpInputData(() -> {
        }, () -> {
        });
        IManagedGridNode node = Mockito.mock(IManagedGridNode.class);
        IGrid grid = Mockito.mock(IGrid.class);
        Pp2mpGridService service = Mockito.mock(Pp2mpGridService.class);
        Pp2mpTaskEndpoint endpoint = Mockito.mock(Pp2mpTaskEndpoint.class);
        Mockito.when(part.getData()).thenReturn(data);
        Mockito.when(part.getHost()).thenReturn(Mockito.mock(IPartHost.class));
        Mockito.when(part.getFrequency()).thenReturn((short) 1);
        Mockito.when(node.isActive()).thenReturn(true);
        Mockito.when(node.getGrid()).thenReturn(grid);
        Mockito.when(grid.getService(Pp2mpGridService.class)).thenReturn(service);
        Mockito.when(service.getEndpoints((short) 1)).thenReturn(List.of(endpoint));
        Mockito.when(endpoint.tryAcceptTask(Mockito.any(IPatternDetails.class), Mockito.any(KeyCounter[].class),
                        Mockito.any(IActionSource.class), Mockito.any(UUID.class)))
                .thenReturn(true);
        IPatternDetails pattern = PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(AEItemKey.of(Items.STONE), 1))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(PRODUCT, 1))).toArray(new GenericStack[0])));
        KeyCounter[] inputs = {new KeyCounter()};
        inputs[0].add(AEItemKey.of(Items.STONE), 1);
        Assertions.assertTrue(new Pp2mpInputLogic(part, node).pushPattern(pattern, inputs));
        Mockito.verify(service, Mockito.never()).findFakeCraftingConverter(Mockito.anyShort());
        Mockito.verify(grid, Mockito.never()).getMachines(FakeCraftingConverterBlockEntity.class);
    }

    /* 覆盖实际接单入口，两条链路都将外部一百二十五份合并任务逐份交付。 */
    @Test
    void fullModeDispatchesMergedRecipesThroughBothChainsWithoutExceedingMachineCapacity() {
        for (boolean manager : new boolean[]{false, true}) {
            for (boolean wrapped : new boolean[]{false, true}) {
                Fixture fixture = new Fixture(manager);
                Pp2mpInputData input = new Pp2mpInputData(() -> {
                }, () -> {
                });
                ItemStackHandler machine = new ItemStackHandler(1);
                Pp2mpInputLogic logic = fixture.input(input, machine);
                IPatternDetails original = TaskLifecycleTest.recipe(1, 4);
                KeyCounter[] received = TaskLifecycleTest.materials(125);
                Assertions.assertTrue(logic.pushPattern(
                        wrapped ? new ScaledPattern(original, 125) : original, received));
                Assertions.assertTrue(machine.getStackInSlot(0).isEmpty());
                Assertions.assertTrue(fixture.data.getTasks().isEmpty());
                Assertions.assertFalse(logic.canAcceptPlans());
                Assertions.assertEquals(125, input.getBatchRemainingUnits());
                Assertions.assertEquals(original.getDefinition(), input.getBatchPattern());

                machine.setStackInSlot(0, new ItemStack(Items.DIRT, 64));
                Assertions.assertFalse(logic.dispatchBatchTask());
                Assertions.assertEquals(125, input.getBatchRemainingUnits());
                Assertions.assertFalse(fixture.data.isTaskActive());
                machine.setStackInSlot(0, ItemStack.EMPTY);
                logic.wakeBatchDispatcher();
                for (int copy = 0; copy < 125; copy++) {
                    Mockito.when(fixture.part.getLevel().getGameTime()).thenReturn((long) copy + 1);
                    Assertions.assertTrue(logic.dispatchBatchTask());
                    Assertions.assertFalse(logic.dispatchBatchTask());
                    Assertions.assertEquals(Map.of(PRODUCT, 4L), TaskTestSupport.remaining(fixture.data));
                    fixture.processMachine(machine, 1, 4);
                    Assertions.assertEquals(124 - copy, input.getBatchRemainingUnits());
                }
                Assertions.assertFalse(input.hasBatchTask());
                Assertions.assertTrue(logic.storedInputs().isEmpty());
                Assertions.assertEquals(500L, fixture.stored.get(PRODUCT));
                Assertions.assertEquals(125L, received[0].get(AEItemKey.of(Items.STONE)));
            }
        }
    }

    @Test
    void originalOversizedFullRecipeIsRejectedInsteadOfBeingSplit() {
        for (boolean manager : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(manager);
            Pp2mpInputData input = new Pp2mpInputData(() -> {
            }, () -> {
            });
            ItemStackHandler machine = new ItemStackHandler(1);
            Pp2mpInputLogic logic = fixture.input(input, machine);
            KeyCounter[] received = TaskLifecycleTest.materials(125);
            Assertions.assertFalse(logic.pushPattern(TaskLifecycleTest.recipe(125, 500), received));
            Assertions.assertFalse(input.hasBatchTask());
            Assertions.assertFalse(fixture.data.isTaskActive());
            Assertions.assertTrue(machine.getStackInSlot(0).isEmpty());
            Assertions.assertEquals(125L, received[0].get(AEItemKey.of(Items.STONE)));
        }
    }

    /* 存档保存的是派发模板；中途切换模式不能重新解释已经接管的材料。 */
    @Test
    void mergedConfiguredBatchesKeepTheirAcceptedMeaningAfterReloadAndModeChange() {
        HolderLookup.Provider registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        for (boolean manager : new boolean[]{false, true}) {
            for (TaskSplitMode mode : TaskSplitMode.values()) {
                Fixture fixture = new Fixture(manager);
                Pp2mpInputData input = new Pp2mpInputData(() -> {
                }, () -> {
                });
                input.update(InputConfig.builder(InputConfig.DEFAULT).taskSplitMode(mode).build());
                ItemStackHandler machine = new ItemStackHandler(1);
                Pp2mpInputLogic logic = fixture.input(input, machine);
                ItemStack encoded = Pp2mpPatternItem.encodePattern(
                        TaskLifecycleTest.recipe(20, 10).getDefinition().toStack(), MaterialOutputAttr.EMPTY);
                ItemStackData.set(encoded, ComponentRegistry.PATTERN_BATCH_COUNT, Codec.LONG, 10L);
                IPatternDetails original = new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
                Assertions.assertTrue(logic.pushPattern(
                        new ScaledPattern(original, 50), TaskLifecycleTest.materials(1000)));
                int units = mode == TaskSplitMode.FULL ? 50 : 500;
                int material = mode == TaskSplitMode.FULL ? 20 : 2;
                int product = mode == TaskSplitMode.FULL ? 10 : 1;
                Assertions.assertEquals(units, input.getBatchTotalUnits());
                Assertions.assertTrue(logic.dispatchBatchTask());
                fixture.processMachine(machine, material, product);
                AEItemKey template = input.getBatchPattern();
                UUID rootId = input.getBatchRootId();
                CompoundTag saved = new CompoundTag();
                input.writeToNBT(saved);
                Pp2mpInputData restored = new Pp2mpInputData(() -> {
                }, () -> {
                });
                restored.readFromNBT(saved);
                restored.update(InputConfig.builder(restored.getConfig())
                        .taskSplitMode(mode == TaskSplitMode.FULL ? TaskSplitMode.BATCH : TaskSplitMode.FULL)
                        .build());
                Pp2mpInputLogic resumed = fixture.input(restored, machine);
                Assertions.assertEquals(template, restored.getBatchPattern());
                Assertions.assertEquals(rootId, restored.getBatchRootId());
                Assertions.assertEquals(units - 1, restored.getBatchRemainingUnits());
                Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 1000L - material),
                        resumed.storedInputs());
                for (int copy = 1; copy < units; copy++) {
                    Mockito.when(fixture.part.getLevel().getGameTime()).thenReturn((long) copy);
                    Assertions.assertTrue(resumed.dispatchBatchTask());
                    fixture.processMachine(machine, material, product);
                }
                Assertions.assertFalse(restored.hasBatchTask());
                Assertions.assertTrue(resumed.storedInputs().isEmpty());
                Assertions.assertEquals(500L, fixture.stored.get(PRODUCT));
            }
        }
    }

    @Test
    void singleAndUnknownFullPatternsRetainDirectDispatch() {
        IPatternDetails original = TaskLifecycleTest.recipe(1, 4);
        IPatternDetails custom = new ScaledPattern(original, 1) {
            @Override
            public AEItemKey getDefinition() {
                return AEItemKey.of(Items.PAPER);
            }
        };
        for (IPatternDetails pattern : List.of(original, new ScaledPattern(original, 1), custom)) {
            Fixture fixture = new Fixture(false);
            Pp2mpInputData input = new Pp2mpInputData(() -> {
            }, () -> {
            });
            ItemStackHandler machine = new ItemStackHandler(1);
            Assertions.assertTrue(fixture.input(input, machine).pushPattern(pattern, TaskLifecycleTest.materials(1)));
            Assertions.assertFalse(input.hasBatchTask());
            Assertions.assertTrue(fixture.data.isTaskActive());
            fixture.processMachine(machine, 1, 4);
        }
    }

    @Test
    void malformedMergedTasksAreRejectedBeforeTakingOwnership() {
        Fixture fixture = new Fixture(false);
        Pp2mpInputData input = new Pp2mpInputData(() -> {
        }, () -> {
        });
        ItemStackHandler machine = new ItemStackHandler(1);
        Pp2mpInputLogic logic = fixture.input(input, machine);
        IPatternDetails original = TaskLifecycleTest.recipe(2, 4);
        for (IPatternDetails pattern : List.of(
                new ScaledPattern(original, 2), new ScaledPattern(original, Long.MAX_VALUE))) {
            KeyCounter[] received = TaskLifecycleTest.materials(3);
            Assertions.assertFalse(logic.pushPattern(pattern, received));
            Assertions.assertFalse(input.hasBatchTask());
            Assertions.assertFalse(fixture.data.isTaskActive());
            Assertions.assertTrue(machine.getStackInSlot(0).isEmpty());
            Assertions.assertEquals(3L, received[0].get(AEItemKey.of(Items.STONE)));
        }
    }

    @Test
    void strictReturnsRemainAllowedAfterOneProductReachesItsTarget() {
        for (boolean manager : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(manager);
            fixture.data.begin(Map.of(PRODUCT, 6L, BYPRODUCT, 1L), null, UUID.randomUUID(), null);
            Assertions.assertEquals(6, fixture.insert(PRODUCT, 6));
            Assertions.assertEquals(64, fixture.insert(PRODUCT, 64));
            Assertions.assertTrue(fixture.data.isTaskActive());
            Assertions.assertFalse(TaskTestSupport.record(fixture.data).getProgress().remaining().containsKey(PRODUCT));
            Assertions.assertTrue(TaskTestSupport.record(fixture.data).getProgress().declared().containsKey(PRODUCT));
            Assertions.assertEquals(1, fixture.insert(BYPRODUCT, 1));
            Assertions.assertFalse(fixture.data.isTaskActive());
            Assertions.assertEquals(70, fixture.stored.get(PRODUCT));
            Assertions.assertEquals(0, fixture.insert(PRODUCT, 1));
        }
    }

    @Test
    void extractedOverflowKeepsItsTaskUntilTheRecoveryIsSettled() {
        for (boolean manager : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(manager);
            UUID taskId = UUID.randomUUID();
            fixture.data.begin(Map.of(PRODUCT, 5L), null, taskId, null);
            fixture.actualLimit = 5;
            AtomicLong sourceAmount = new AtomicLong(8);
            MEStorage source = new MEStorage() {
                @Override
                public void getAvailableStacks(KeyCounter counter) {
                    counter.add(PRODUCT, sourceAmount.get());
                }

                @Override
                public long extract(AEKey key, long amount, Actionable mode, IActionSource actionSource) {
                    long taken = Math.min(amount, sourceAmount.get());
                    if (mode == Actionable.MODULATE) {
                        sourceAmount.addAndGet(-taken);
                    }
                    return taken;
                }

                @Override
                public Component getDescription() {
                    return Component.empty();
                }
            };
            ProductExtractor.extract(Map.of(AEKeyType.items(), source), fixture.receiver, 8, 8,
                    IActionSource.empty(), fixture.logic::allowsReturned, fixture.logic::retainExtracted);
            Assertions.assertEquals(Map.of(PRODUCT, 3L), fixture.data.getExtractionRecovery());
            Assertions.assertTrue(fixture.data.isTaskActive());
            Assertions.assertTrue(fixture.logic.hasTaskState());
            Assertions.assertNull(fixture.data.getLastTaskId());
            fixture.actualLimit = Long.MAX_VALUE;
            fixture.logic.drainTaskRecovery();
            Assertions.assertFalse(fixture.data.isTaskActive());
            Assertions.assertEquals(taskId, fixture.data.getLastTaskId());
            Assertions.assertEquals(8, fixture.stored.get(PRODUCT));
            Assertions.assertTrue(fixture.data.getExtractionRecovery().isEmpty());
        }
    }

    @Test
    void missingConverterCannotBeMistakenForAnOrdinaryCompletedTask() {
        for (boolean manager : new boolean[]{false, true}) {
            Fixture fixture = new Fixture(manager);
            FakeCraftingConverterBlockEntity converter = new FakeCraftingConverterBlockEntity(
                    BlockPos.ZERO, BlockRegistry.FAKE_CRAFTING_CONVERTER.get().defaultBlockState());
            ItemStack input = new ItemStack(Items.PAPER);
            input.setHoverName(Component.literal("input"));
            ItemStack output = new ItemStack(Items.PAPER);
            output.setHoverName(Component.literal("output"));
            converter.setMarker(0, AEItemKey.of(input));
            converter.setMarker(9, AEItemKey.of(output));
            UUID taskId = UUID.randomUUID();
            Assertions.assertTrue(converter.acceptTaskInputs(taskId,
                    new FakeCraftingConverterBlockEntity.TicketPlan(new KeyCounter[0], Map.of(0, 1L), true)));
            fixture.data.begin(Map.of(PRODUCT, 1L), PRODUCT, taskId, converter.getConverterId());
            fixture.insert(PRODUCT, 1);
            if (!manager) {
                Assertions.assertEquals(1, fixture.wakes.get());
            }
            fixture.logic.retryTaskCompletion();
            if (!manager) {
                Assertions.assertEquals(1, fixture.wakes.get());
            }
            Assertions.assertTrue(fixture.data.isTaskActive());
            Assertions.assertNull(fixture.data.getLastTaskId());
            Mockito.when(fixture.grid.getMachines(FakeCraftingConverterBlockEntity.class)).thenReturn(Set.of(converter));
            fixture.logic.retryTaskCompletion();
            fixture.logic.retryTaskCompletion();
            Assertions.assertFalse(fixture.data.isTaskActive());
            Assertions.assertEquals(1, fixture.stored.get(AEItemKey.of(output)));
        }
    }

    @Test
    void exactExtractionDoesNotEnumerateTheMachineAndStillReturnsExcess() {
        Fixture fixture = new Fixture(false);
        fixture.data.begin(Map.of(PRODUCT, 6L), null, UUID.randomUUID(), null);
        AtomicInteger enumerations = new AtomicInteger();
        MEStorage source = new MEStorage() {
            private long remaining = 64;

            @Override
            public void getAvailableStacks(KeyCounter counter) {
                enumerations.incrementAndGet();
            }

            @Override
            public long extract(AEKey key, long amount, Actionable mode, IActionSource actionSource) {
                long taken = Math.min(amount, this.remaining);
                if (mode == Actionable.MODULATE) {
                    this.remaining -= taken;
                }
                return taken;
            }

            @Override
            public Component getDescription() {
                return Component.empty();
            }
        };
        ProductExtractor.extract(Map.of(AEKeyType.items(), source), fixture.receiver, 64, 64,
                IActionSource.empty(), fixture.logic::allowsReturned, fixture.logic::retainExtracted,
                fixture.logic.exactReturnKeys());
        Assertions.assertEquals(0, enumerations.get());
        Assertions.assertEquals(64, fixture.stored.get(PRODUCT));
        Assertions.assertFalse(fixture.data.isTaskActive());
    }

    private static final class Fixture {
        private final IGrid grid = Mockito.mock(IGrid.class);
        private final AEBasePart part;
        private final Pp2mpTaskData data;
        private final Pp2mpTaskLogic logic;
        private final ReceiveInventory receiver;
        private final Map<AEKey, Long> stored = new HashMap<>();
        private final AtomicInteger wakes = new AtomicInteger();
        private long actualLimit = Long.MAX_VALUE;

        private Fixture(boolean manager) {
            this(manager, true);
        }

        private Fixture(boolean manager, boolean blocking) {
            IManagedGridNode node = Mockito.mock(IManagedGridNode.class);
            Mockito.when(node.getGrid()).thenReturn(this.grid);
            Mockito.when(node.isActive()).thenReturn(true);
            Mockito.when(this.grid.getService(Pp2mpGridService.class)).thenReturn(Mockito.mock(Pp2mpGridService.class));
            InputConfig config = InputConfig.builder(InputConfig.DEFAULT)
                    .returnMode(ReturnMode.STRICT_FULL).blocking(blocking).build();
            if (manager) {
                Pp2mpUnitManagerPart part = Mockito.mock(Pp2mpUnitManagerPart.class);
                Pp2mpUnitManagerData data = new Pp2mpUnitManagerData(Items.STONE, () -> {
                }, () -> {
                });
                data.apply(config);
                Mockito.when(part.getData()).thenReturn(data);
                Mockito.when(part.getHost()).thenReturn(Mockito.mock(IPartHost.class));
                Mockito.when(part.validFrequency()).thenReturn(true);
                Mockito.when(part.getLevel()).thenReturn(Mockito.mock(ServerLevel.class));
                this.data = data;
                this.part = part;
                this.logic = new Pp2mpUnitManagerLogic(node, part);
                this.receiver = this.receiver();
                Mockito.when(part.getReceiveInventory()).thenReturn(this.receiver);
            } else {
                Pp2mpOutputPart part = Mockito.mock(Pp2mpOutputPart.class);
                Pp2mpOutputData data = new Pp2mpOutputData(() -> {
                }, () -> {
                }, () -> {
                });
                data.apply(config);
                Mockito.when(part.getData()).thenReturn(data);
                Mockito.when(part.getMainNode()).thenReturn(node);
                Mockito.when(part.getHost()).thenReturn(Mockito.mock(IPartHost.class));
                Mockito.when(part.validFrequency()).thenReturn(true);
                Mockito.when(part.getSide()).thenReturn(Direction.NORTH);
                Mockito.when(part.getLevel()).thenReturn(Mockito.mock(ServerLevel.class));
                this.data = data;
                this.part = part;
                this.logic = new Pp2mpOutputLogic(part, data);
                Mockito.doAnswer(call -> {
                    this.wakes.incrementAndGet();
                    return null;
                }).when(part).wakeProductExtractor();
                this.receiver = this.receiver();
                Mockito.when(part.getReceiveInventory()).thenReturn(this.receiver);
            }
        }

        private ReceiveInventory receiver() {
            MEStorage target = new MEStorage() {
                @Override
                public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                    long inserted = mode == Actionable.SIMULATE ? amount
                            : Math.min(amount, Fixture.this.actualLimit);
                    if (mode == Actionable.MODULATE) {
                        Fixture.this.stored.merge(key, inserted, Math::addExact);
                    }
                    return inserted;
                }

                @Override
                public Component getDescription() {
                    return Component.empty();
                }
            };
            return new ReceiveInventory(() -> null,
                    () -> Map.of(AEKeyType.items(), (extractable, listener) -> target),
                    this.logic::allowsReturned, this.logic::onReturnedInserted,
                    IActionSource.empty(), () -> {
            }, this.logic::beginReturn, this.logic::endReturn);
        }

        private ServerLevel prepareOutput() {
            Pp2mpOutputLogic output = Assertions.assertInstanceOf(Pp2mpOutputLogic.class, this.logic);
            Pp2mpOutputPart part = output.getPart();
            ServerLevel level = Assertions.assertInstanceOf(ServerLevel.class, part.getLevel());
            ChestBlockEntity blockEntity = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            blockEntity.setLevel(level);
            IPartHost host = part.getHost();
            Mockito.doCallRealMethod().when(part).setPartHostInfo(Direction.NORTH, host, blockEntity);
            part.setPartHostInfo(Direction.NORTH, host, blockEntity);
            Mockito.when(part.getBlockEntity()).thenReturn(blockEntity);
            Mockito.when(level.isLoaded(Mockito.any(BlockPos.class))).thenReturn(true);
            Mockito.when(level.hasChunkAt(Mockito.any(BlockPos.class))).thenReturn(true);
            return level;
        }

        private Pp2mpInputLogic input(Pp2mpInputData data, ItemStackHandler machine) {
            ServerLevel level = Assertions.assertInstanceOf(ServerLevel.class, this.part.getLevel());
            Mockito.when(level.dimension()).thenReturn(Level.OVERWORLD);
            Mockito.when(level.isLoaded(Mockito.any(BlockPos.class))).thenReturn(true);
            Mockito.when(level.hasChunkAt(Mockito.any(BlockPos.class))).thenReturn(true);
            new CapabilityTestSupport(level).set(BlockPos.ZERO.north(), Direction.SOUTH, ForgeCapabilities.ITEM_HANDLER, machine);
            if (this.part instanceof Pp2mpUnitManagerPart manager) {
                ChestBlockEntity entity = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
                entity.setLevel(level);
                IPartHost host = manager.getHost();
                Mockito.doCallRealMethod().when(manager).setPartHostInfo(Direction.NORTH, host, entity);
                manager.setPartHostInfo(Direction.NORTH, host, entity);
                Mockito.when(manager.getBlockEntity()).thenReturn(entity);
                Mockito.when(manager.getLogic()).thenReturn((Pp2mpUnitManagerLogic) this.logic);
                Mockito.when(manager.getFrequency()).thenReturn((short) 1);
                Mockito.when(manager.getUnitId()).thenReturn((short) 2);
                Pp2mpUnitTransferPortPart port =
                        new Pp2mpUnitTransferPortPart(ItemRegistry.PP2MP_UNIT_PORT_TRANSFER.get());
                port.setPartHostInfo(Direction.NORTH, manager.getHost(), entity);
                port.applyPlacerAttr((short) 1, (short) 2);
                port.getData().apply(manager.getData().getConfig());
                Mockito.when(this.grid.getService(Pp2mpGridService.class).getOutputPorts(
                                Mockito.anyShort(), Mockito.anyShort(), Mockito.eq(UnitPortType.TRANSFER)))
                        .thenReturn(List.of(port));
            } else {
                this.prepareOutput();
            }
            Pp2mpInputPart input = Mockito.mock(Pp2mpInputPart.class);
            IManagedGridNode node = Mockito.mock(IManagedGridNode.class);
            Mockito.when(input.getData()).thenReturn(data);
            Mockito.when(input.getHost()).thenReturn(Mockito.mock(IPartHost.class));
            Mockito.when(input.getLevel()).thenReturn(level);
            Mockito.when(input.getFrequency()).thenReturn((short) 1);
            Mockito.when(node.isActive()).thenReturn(true);
            Mockito.when(node.getGrid()).thenReturn(this.grid);
            Mockito.when(this.grid.getService(Pp2mpGridService.class).getEndpoints((short) 1))
                    .thenReturn(List.of(this.logic));
            return new Pp2mpInputLogic(input, node);
        }

        private void processMachine(ItemStackHandler machine, int materials, int products) {
            if (this.logic instanceof Pp2mpUnitManagerLogic manager) {
                manager.tick(1);
            } else {
                Assertions.assertInstanceOf(Pp2mpOutputLogic.class, this.logic).drainPendingInputs();
            }
            Assertions.assertEquals(materials, machine.getStackInSlot(0).getCount());
            Assertions.assertTrue(machine.getStackInSlot(0).is(Items.STONE));
            machine.setStackInSlot(0, ItemStack.EMPTY);
            Assertions.assertEquals(products, this.insert(PRODUCT, products));
            Assertions.assertFalse(this.data.isTaskActive());
        }

        private long insert(AEKey key, long amount) {
            return this.receiver.insert(key, amount, Actionable.MODULATE, IActionSource.empty());
        }
    }
}
