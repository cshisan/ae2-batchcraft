package org.ae2bc.pattern;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.*;
import appeng.crafting.pattern.AEProcessingPattern;
import com.mojang.serialization.Codec;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.core.dispatch.TaskSplitMode;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.pattern.PatternTestSupport.ScaledPattern;
import org.ae2bc.registry.component.ComponentRegistry;
import org.ae2bc.storage.PendingMaterial;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

class Pp2mpTaskPlanTest {
    private static IPatternDetails vanilla(long a, long b, long output) {
        return PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(AEItemKey.of(Items.STONE), a),
                        new GenericStack(AEItemKey.of(Items.DIRT), b))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), output))).toArray(new GenericStack[0])));
    }

    private static IPatternDetails pp2mp(long a, long b, long output, long batches) {
        ItemStack encoded = Pp2mpPatternItem.encodePattern(
                Pp2mpTaskPlanTest.vanilla(a, b, output).getDefinition().toStack(),
                MaterialOutputAttr.EMPTY.withMode(1, MaterialOutputMode.DROP));
        ItemStackData.set(encoded, ComponentRegistry.PATTERN_BATCH_COUNT, Codec.LONG, batches);
        return new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
    }

    private static KeyCounter[] inputs(long a, long b) {
        KeyCounter[] inputs = {new KeyCounter(), new KeyCounter()};
        inputs[0].add(AEItemKey.of(Items.STONE), a);
        inputs[1].add(AEItemKey.of(Items.DIRT), b);
        return inputs;
    }

    @Test
    void compiledMaterialsPreserveSparseSlotsDirectionsAndIndependentMachineOffers() {
        AEKey stone = AEItemKey.of(Items.STONE);
        AEKey water = AEFluidKey.of(Fluids.WATER);
        MaterialOutputAttr config = MaterialOutputAttr.EMPTY
                .withDirection(0, Direction.EAST).withDirection(2, Direction.NORTH)
                .withMode(1, MaterialOutputMode.DROP).withMode(2, MaterialOutputMode.PLACE);
        ItemStack encoded = Pp2mpPatternItem.encodePattern(PatternDetailsHelper.encodeProcessingPattern((Arrays.asList(new GenericStack(stone, 2), null, new GenericStack(stone, 4),
                        new GenericStack(water, 1000), null)).toArray(new GenericStack[0]),
                (List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1))).toArray(new GenericStack[0])), config);
        IPatternDetails pattern = new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
        Pp2mpTaskPlan.InputTemplate template = new Pp2mpTaskPlan.InputTemplate(pattern);
        Assertions.assertTrue(template.hasMaterialPlan());
        Assertions.assertEquals(List.of(
                new PendingMaterial(new GenericStack(stone, 2), MaterialOutputMode.NORMAL, 0),
                new PendingMaterial(new GenericStack(stone, 4), MaterialOutputMode.PLACE, 2),
                new PendingMaterial(new GenericStack(water, 1000), MaterialOutputMode.NORMAL, 3)), template.materials());
        Assertions.assertEquals(Map.of(1, MaterialOutputMode.DROP), template.emptySlots());
        Assertions.assertEquals(Arrays.asList(Direction.EAST, Direction.NORTH, null),
                template.externalInputs().keySet().stream().toList());
        Assertions.assertEquals(Map.of(stone, 2L), template.externalInputs().get(Direction.EAST));
        Assertions.assertEquals(Map.of(stone, 4L), template.externalInputs().get(Direction.NORTH));
        Assertions.assertEquals(Map.of(water, 1000L), template.externalInputs().get(null));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> template.materials().clear());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> template.emptySlots().clear());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> template.externalInputs().clear());
        Assertions.assertThrows(UnsupportedOperationException.class,
                () -> template.externalInputs().get(Direction.EAST).clear());

        KeyCounter[] first = template.offer();
        for (KeyCounter counter : first) {
            counter.clear();
        }
        KeyCounter[] second = template.offer();
        Assertions.assertNotSame(first, second);
        Assertions.assertNotSame(first[0], second[0]);
        Assertions.assertEquals(Map.of(stone, 6L, water, 1000L), Pp2mpTaskPlan.amounts(second));
        Pp2mpTaskPlan.InputTemplate restored = new Pp2mpTaskPlan.InputTemplate(
                Pp2mpTaskPlan.restore(pattern.getDefinition(), null));
        Assertions.assertEquals(template.materials(), restored.materials());
        Assertions.assertEquals(template.emptySlots(), restored.emptySlots());
        Assertions.assertEquals(template.externalInputs(), restored.externalInputs());
        Assertions.assertThrows(IllegalArgumentException.class, () -> template.validate(first));
    }

    @Test
    void unknownAndFakePatternsKeepTheirExistingCounterAndTicketPath() {
        IPatternDetails base = Pp2mpTaskPlanTest.vanilla(2, 2, 1);
        Pp2mpTaskPlan.InputTemplate unknown = new Pp2mpTaskPlan.InputTemplate(new ScaledPattern(base, 2));
        Assertions.assertFalse(unknown.hasMaterialPlan());
        Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 4L, AEItemKey.of(Items.DIRT), 4L),
                Pp2mpTaskPlan.amounts(unknown.offer()));
        ItemStack fake = Pp2mpPatternItem.encodePattern(base.getDefinition().toStack(),
                MaterialOutputAttr.EMPTY.withMode(1, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
        Pp2mpTaskPlan.InputTemplate tickets = new Pp2mpTaskPlan.InputTemplate(
                new Pp2mpPatternDetails(AEItemKey.of(fake), null));
        Assertions.assertFalse(tickets.hasMaterialPlan());
        Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 2L, AEItemKey.of(Items.DIRT), 2L),
                Pp2mpTaskPlan.amounts(tickets.offer()));
    }

    @Test
    void incompleteBatchCannotPartiallyDeductEarlierSlots() {
        Pp2mpTaskPlan.InputTemplate template = new Pp2mpTaskPlan.InputTemplate(
                Pp2mpTaskPlanTest.vanilla(2, 2, 1));
        KeyCounter[] remaining = Pp2mpTaskPlanTest.inputs(4, 1);
        Map<AEKey, Long> before = Pp2mpTaskPlan.amounts(remaining);
        Assertions.assertThrows(IllegalArgumentException.class, () -> template.deduct(remaining));
        Assertions.assertEquals(before, Pp2mpTaskPlan.amounts(remaining));
    }

    @Test
    void ecoStyleMergedVanillaPatternIsSplitIntoOriginalRecipes() {
        IPatternDetails base = Pp2mpTaskPlanTest.vanilla(2, 2, 1);
        IPatternDetails merged = new ScaledPattern(base, 64);
        KeyCounter[] received = Pp2mpTaskPlanTest.inputs(128, 128);
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(merged, received, null);
        Assertions.assertEquals(64, plan.totalUnits());
        IPatternDetails single = Pp2mpTaskPlan.restore(plan.pattern(), null);
        Assertions.assertEquals(1, single.getPrimaryOutput().amount());
        Assertions.assertEquals(Pp2mpTaskPlan.amounts(Pp2mpTaskPlanTest.inputs(2, 2)),
                Pp2mpTaskPlan.amounts(new Pp2mpTaskPlan.InputTemplate(single).offer(plan.inputs())));
        Assertions.assertEquals(128, received[0].get(AEItemKey.of(Items.STONE)));
    }

    @Test
    void pp2mpConfiguredBatchesMultiplyWithExternalCopiesExactlyOnce() {
        IPatternDetails original = Pp2mpTaskPlanTest.pp2mp(20, 20, 10, 10);
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(
                new ScaledPattern(original, 50), Pp2mpTaskPlanTest.inputs(1000, 1000), null);
        Assertions.assertEquals(500, plan.totalUnits());
        IPatternDetails single = Pp2mpTaskPlan.restore(plan.pattern(), null);
        Assertions.assertEquals(1, Pp2mpTaskBatch.configuredBatchCount(single));
        Assertions.assertEquals(1, single.getPrimaryOutput().amount());
        Assertions.assertEquals(2, single.getInputs()[0].getMultiplier());
        Assertions.assertEquals(MaterialOutputMode.DROP, MaterialOutputModeResolver.resolve(single, 1));
    }

    @Test
    void fullModeRestoresExternalCopiesWithoutSplittingConfiguredBatches() {
        IPatternDetails original = Pp2mpTaskPlanTest.pp2mp(20, 20, 10, 10);
        IPatternDetails merged = new ScaledPattern(original, 50);
        KeyCounter[] received = Pp2mpTaskPlanTest.inputs(1000, 1000);
        Assertions.assertTrue(Pp2mpTaskPlan.requiresPlanning(merged, received));
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(merged, received, null, TaskSplitMode.FULL);
        Assertions.assertEquals(50, plan.totalUnits());
        Assertions.assertEquals(original.getDefinition(), plan.pattern());
        IPatternDetails single = Pp2mpTaskPlan.restore(plan.pattern(), null);
        Assertions.assertEquals(10, Pp2mpTaskBatch.configuredBatchCount(single));
        Assertions.assertEquals(10, single.getPrimaryOutput().amount());
        Assertions.assertEquals(MaterialOutputMode.DROP, MaterialOutputModeResolver.resolve(single, 1));
        Pp2mpTaskPlan.InputTemplate template = new Pp2mpTaskPlan.InputTemplate(single);
        for (long copy = 0; copy < plan.totalUnits(); copy++) {
            Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 20L, AEItemKey.of(Items.DIRT), 20L),
                    Pp2mpTaskPlan.amounts(template.offer(plan.inputs())));
            template.deduct(plan.inputs());
        }
        Assertions.assertTrue(Pp2mpTaskPlan.amounts(plan.inputs()).isEmpty());
        Assertions.assertEquals(1000, received[0].get(AEItemKey.of(Items.STONE)));
    }

    @Test
    void ordinarySingleRecipesSkipPlanningButMergedCountersDoNot() {
        for (IPatternDetails original : List.of(Pp2mpTaskPlanTest.vanilla(20, 20, 10),
                Pp2mpTaskPlanTest.pp2mp(20, 20, 10, 10))) {
            Assertions.assertFalse(Pp2mpTaskPlan.requiresPlanning(original, Pp2mpTaskPlanTest.inputs(20, 20)));
            KeyCounter[] received = Pp2mpTaskPlanTest.inputs(1000, 1000);
            Assertions.assertTrue(Pp2mpTaskPlan.requiresPlanning(original, received));
            Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(original, received, null, TaskSplitMode.FULL);
            Assertions.assertEquals(50, plan.totalUnits());
            Assertions.assertEquals(original.getDefinition(), plan.pattern());
        }
    }

    @Test
    void fullModeRejectsNonlinearOutputsAndOverflowWithoutChangingReceivedMaterials() {
        IPatternDetails original = Pp2mpTaskPlanTest.vanilla(2, 2, 1);
        IPatternDetails nonlinear = new ScaledPattern(original, 10) {
            @Override
            public GenericStack[] getOutputs() {
                return new GenericStack[]{new GenericStack(AEItemKey.of(Items.DIAMOND), 11)};
            }
        };
        KeyCounter[] received = Pp2mpTaskPlanTest.inputs(20, 20);
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> Pp2mpTaskPlan.resolve(nonlinear, received, null, TaskSplitMode.FULL));
        Assertions.assertThrows(ArithmeticException.class,
                () -> Pp2mpTaskPlan.resolve(new ScaledPattern(original, Long.MAX_VALUE),
                        received, null, TaskSplitMode.FULL));
        Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 20L, AEItemKey.of(Items.DIRT), 20L),
                Pp2mpTaskPlan.amounts(received));
    }

    /* 独立标记按原子批次归一，第三方合并倍数只增加批数，不重复放大标记。 */
    @Test
    void independentMarkerDividesOnceAndSurvivesDefinitionPersistence() {
        ItemStack encoded = Pp2mpPatternItem.encodePattern(
                Pp2mpTaskPlanTest.vanilla(20, 20, 10).getDefinition().toStack(),
                MaterialOutputAttr.EMPTY.withMode(1, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
        GenericStack marker = new GenericStack(AEFluidKey.of(Fluids.WATER), 10000);
        ItemStackData.setGenericStack(encoded, ComponentRegistry.REAL_OUTPUT_MARKER, marker);
        ItemStackData.set(encoded, ComponentRegistry.PATTERN_BATCH_COUNT, Codec.LONG, 10L);
        IPatternDetails original = new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(
                new ScaledPattern(original, 50), Pp2mpTaskPlanTest.inputs(1000, 1000), null);
        Assertions.assertEquals(500, plan.totalUnits());
        IPatternDetails single = Pp2mpTaskPlan.restore(plan.pattern(), null);
        Assertions.assertEquals(new GenericStack(marker.what(), 1000),
                ItemStackData.getGenericStack(single.getDefinition().getTag(), ComponentRegistry.REAL_OUTPUT_MARKER));
        Assertions.assertArrayEquals(new GenericStack[]{new GenericStack(AEItemKey.of(Items.DIAMOND), 1)}, single.getOutputs());
        Assertions.assertEquals(marker, ItemStackData.getGenericStack(original.getDefinition().getTag(), ComponentRegistry.REAL_OUTPUT_MARKER));
        Assertions.assertEquals(plan.pattern(), Pp2mpTaskPlan.singleDefinition(single));
        Pp2mpTaskPlan full = Pp2mpTaskPlan.resolve(
                new ScaledPattern(original, 50), Pp2mpTaskPlanTest.inputs(1000, 1000), null, TaskSplitMode.FULL);
        Assertions.assertEquals(50, full.totalUnits());
        Assertions.assertEquals(original.getDefinition(), full.pattern());
        Assertions.assertEquals(marker, ItemStackData.getGenericStack(full.pattern().getTag(), ComponentRegistry.REAL_OUTPUT_MARKER));
    }

    @Test
    void missingNonPositiveOrNonDivisibleMarkerCannotStartABatch() {
        for (Long amount : Arrays.asList(null, 0L, -1L, 3L)) {
            ItemStack encoded = Pp2mpPatternItem.encodePattern(
                    Pp2mpTaskPlanTest.vanilla(20, 20, 10).getDefinition().toStack(),
                    MaterialOutputAttr.EMPTY.withMode(1, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
            ItemStackData.set(encoded, ComponentRegistry.PATTERN_BATCH_COUNT, Codec.LONG, 10L);
            if (amount != null) {
                ItemStackData.setGenericStack(encoded, ComponentRegistry.REAL_OUTPUT_MARKER, new GenericStack(AEItemKey.of(Items.EMERALD), amount));
            }
            IPatternDetails pattern = new Pp2mpPatternDetails(AEItemKey.of(encoded), null);
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> Pp2mpTaskPlan.resolve(pattern, Pp2mpTaskPlanTest.inputs(20, 20), null));
        }
    }

    /* 每批交付配置切分后的完整材料，不再拆成配方的最小整数比例。 */
    @Test
    void twentyBatchesDeliverFiveOfEachMaterialAndExpectFiveProducts() {
        for (long copies : new long[]{1, 3}) {
            IPatternDetails original = Pp2mpTaskPlanTest.pp2mp(100, 100, 100, 20);
            Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(
                    new ScaledPattern(original, copies),
                    Pp2mpTaskPlanTest.inputs(100 * copies, 100 * copies), null);
            IPatternDetails single = Pp2mpTaskPlan.restore(plan.pattern(), null);
            Pp2mpTaskPlan.InputTemplate template = new Pp2mpTaskPlan.InputTemplate(single);
            Pp2mpTaskBatch.OutputPlan outputs = Pp2mpTaskBatch.planOutputs(single, Set.of());
            Assertions.assertNotNull(outputs);
            Assertions.assertEquals(Map.of(AEItemKey.of(Items.DIAMOND), 5L), outputs.pending());
            Assertions.assertEquals(20 * copies, plan.totalUnits());
            for (long batch = 0; batch < plan.totalUnits(); batch++) {
                Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 5L, AEItemKey.of(Items.DIRT), 5L),
                        Pp2mpTaskPlan.amounts(template.offer(plan.inputs())));
                template.deduct(plan.inputs());
            }
            Assertions.assertTrue(Pp2mpTaskPlan.amounts(plan.inputs()).isEmpty());
        }
    }

    @Test
    void unchangedPatternWithMergedCountersAlsoUsesActualInputAmount() {
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(
                Pp2mpTaskPlanTest.vanilla(2, 2, 1), Pp2mpTaskPlanTest.inputs(20, 20), null);
        Assertions.assertEquals(10, plan.totalUnits());
    }

    @Test
    void duplicateSparseInputsAndEmptySlotsKeepTheirOriginalSlots() {
        AEKey stone = AEItemKey.of(Items.STONE);
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern((Arrays.asList(new GenericStack(stone, 2), null, new GenericStack(stone, 4))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 2))).toArray(new GenericStack[0]));
        IPatternDetails base = PatternTestSupport.processing(encoded);
        KeyCounter[] received = new KeyCounter[]{new KeyCounter()};
        received[0].add(stone, 60);
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(new ScaledPattern(base, 10), received, null);
        AEProcessingPattern single = Pp2mpTaskPlan.processing(Pp2mpTaskPlan.restore(plan.pattern(), null));
        List<Pp2mpPatternSlotMapper.SlotInput> slots = Pp2mpPatternSlotMapper.map(
                single, new Pp2mpTaskPlan.InputTemplate(single).offer(plan.inputs()));
        Assertions.assertNotNull(slots);
        Assertions.assertEquals(List.of(
                new Pp2mpPatternSlotMapper.SlotInput(0, new GenericStack(stone, 2)),
                new Pp2mpPatternSlotMapper.SlotInput(2, new GenericStack(stone, 4))), slots);
    }

    @Test
    void fluidAndItemAmountsRemainInTheirOwnUnits() {
        AEKey water = AEFluidKey.of(Fluids.WATER);
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern((List.of(new GenericStack(AEItemKey.of(Items.STONE), 2), new GenericStack(water, 1000))).toArray(new GenericStack[0]),
                (List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1))).toArray(new GenericStack[0]));
        KeyCounter[] received = new KeyCounter[]{new KeyCounter(), new KeyCounter()};
        received[0].add(AEItemKey.of(Items.STONE), 200);
        received[1].add(water, 100000);
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(
                new ScaledPattern(PatternTestSupport.processing(encoded), 100), received, null);
        Assertions.assertEquals(100, plan.totalUnits());
        Assertions.assertEquals(Map.of(AEItemKey.of(Items.STONE), 2L, water, 1000L),
                Pp2mpTaskPlan.amounts(new Pp2mpTaskPlan.InputTemplate(
                        Pp2mpTaskPlan.restore(plan.pattern(), null)).offer(plan.inputs())));
    }

    @Test
    void tenMillionCopiesDoNotExpandIntoTenMillionTasks() {
        Pp2mpTaskPlan plan = Pp2mpTaskPlan.resolve(new ScaledPattern(
                        Pp2mpTaskPlanTest.vanilla(2, 2, 1), 10_000_000),
                Pp2mpTaskPlanTest.inputs(20_000_000, 20_000_000), null);
        Assertions.assertEquals(10_000_000, plan.totalUnits());
        Assertions.assertEquals(2, plan.inputs().length);
        Assertions.assertEquals(1, plan.inputs()[0].size());
    }

    @Test
    void rejectsMismatchedRatiosAndNonDivisibleConfiguredBatch() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> Pp2mpTaskPlan.resolve(
                new ScaledPattern(Pp2mpTaskPlanTest.vanilla(2, 2, 1), 10),
                Pp2mpTaskPlanTest.inputs(20, 18), null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> Pp2mpTaskPlan.resolve(
                Pp2mpTaskPlanTest.pp2mp(3, 4, 2, 2), Pp2mpTaskPlanTest.inputs(3, 4), null));
    }

    @Test
    void rejectsUnaccountedResourcesAndChangedWrapperEmissions() {
        KeyCounter[] inputs = Pp2mpTaskPlanTest.inputs(4, 4);
        inputs[0].add(AEItemKey.of(Items.PAPER), 1);
        Assertions.assertThrows(IllegalArgumentException.class, () -> Pp2mpTaskPlan.resolve(
                new ScaledPattern(Pp2mpTaskPlanTest.vanilla(2, 2, 1), 2), inputs, null));
        IPatternDetails incorrect = new ScaledPattern(Pp2mpTaskPlanTest.vanilla(2, 2, 1), 2) {
            @Override
            public void pushInputsToExternalInventory(KeyCounter[] inputs, PatternInputSink sink) {
                sink.pushInput(AEItemKey.of(Items.STONE), 1);
            }
        };
        Assertions.assertThrows(IllegalArgumentException.class, () -> Pp2mpTaskPlan.resolve(
                incorrect, Pp2mpTaskPlanTest.inputs(4, 4), null));
    }
}
