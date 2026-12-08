package org.ae2bc.pattern;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.core.definitions.AEItems;
import appeng.crafting.pattern.AEProcessingPattern;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.ae2bc.common.Utils;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.core.dispatch.TaskSplitMode;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.registry.component.ComponentRegistry;
import org.ae2bc.storage.PendingMaterial;

import java.util.*;

/**
 * 接单时还原外部合并并按派发模式生成计划，资源数量始终来自此次实际交付。
 */
public record Pp2mpTaskPlan(IPatternDetails details, KeyCounter[] inputs, long totalUnits) {
    /* 仅保留非末尾空槽的输出方式，供直接接单与批次模板共同使用。 */
    public static void collectEmptySlots(
            AEProcessingPattern pattern, MaterialOutputAttr config, NavigableMap<Integer, MaterialOutputMode> result
    ) {
        GenericStack[] sparse = pattern.getSparseInputs();
        int lastSlot = sparse.length - 1;
        while (lastSlot >= 0 && sparse[lastSlot] == null) {
            lastSlot--;
        }
        for (int slot = 0; slot < lastSlot; slot++) {
            if (sparse[slot] == null) {
                MaterialOutputMode mode = config.mode(slot);
                result.put(slot, mode == MaterialOutputMode.FAKE_CRAFTING_CONVERTER
                        ? MaterialOutputMode.NORMAL : mode);
            }
        }
    }

    /* 只恢复已知物品的处理样板，不通过反射猜测第三方包装器的字段。 */
    public static IPatternDetails restore(AEItemKey definition, Level level) {
        if (definition.getItem() instanceof Pp2mpPatternItem) {
            return new Pp2mpPatternDetails(definition, level);
        }
        if (definition.getItem() == AEItems.PROCESSING_PATTERN.asItem()) {
            return new AEProcessingPattern(definition);
        }
        throw new IllegalArgumentException("Unsupported processing pattern definition");
    }

    public static AEProcessingPattern processing(IPatternDetails pattern) {
        if (pattern instanceof Pp2mpPatternDetails details
                && details.getDelegate() instanceof AEProcessingPattern processing) {
            return processing;
        }
        if (pattern != null && pattern.getClass() == AEProcessingPattern.class) {
            return (AEProcessingPattern) pattern;
        }
        throw new IllegalArgumentException("Unsupported processing pattern semantics");
    }

    /* 普通单份任务不构造计划；已知处理样板的包装器或额外实收材料需校验。 */
    public static boolean requiresPlanning(IPatternDetails execution, KeyCounter[] received) {
        if (execution.getClass() != AEProcessingPattern.class && !(execution instanceof Pp2mpPatternDetails)) {
            AEItemKey definition = execution.getDefinition();
            return definition != null && (definition.getItem() instanceof Pp2mpPatternItem
                    || definition.getItem() == AEItems.PROCESSING_PATTERN.asItem());
        }
        IPatternDetails.IInput[] inputs = execution.getInputs();
        if (received.length != inputs.length) {
            return true;
        }
        for (int slot = 0; slot < inputs.length; slot++) {
            GenericStack[] variants = inputs[slot].getPossibleInputs();
            KeyCounter counter = received[slot];
            if (variants.length != 1 || counter == null || counter.size() != 1
                    || counter.get(variants[0].what())
                    != Math.multiplyExact(variants[0].amount(), inputs[slot].getMultiplier())) {
                return true;
            }
        }
        return false;
    }

    public static Pp2mpTaskPlan resolve(IPatternDetails execution, KeyCounter[] received, Level level) {
        return Pp2mpTaskPlan.resolve(execution, received, level, TaskSplitMode.BATCH);
    }

    /* 外部合并始终还原；只有批次分发才继续拆分样板内部批次。 */
    public static Pp2mpTaskPlan resolve(
            IPatternDetails execution, KeyCounter[] received, Level level, TaskSplitMode splitMode
    ) {
        IPatternDetails original = execution.getClass() == AEProcessingPattern.class
                || execution instanceof Pp2mpPatternDetails
                ? execution : Pp2mpTaskPlan.restore(execution.getDefinition(), level);
        AEProcessingPattern processing = Pp2mpTaskPlan.processing(original);
        IPatternDetails.IInput[] baseInputs = original.getInputs();
        IPatternDetails.IInput[] executionInputs = execution.getInputs();
        if (!execution.supportsPushInputsToExternalInventory()
                || executionInputs.length != baseInputs.length || baseInputs.length == 0) {
            throw new IllegalArgumentException("Unsupported execution input shape");
        }
        long executionCopies = -1;
        for (int slot = 0; slot < baseInputs.length; slot++) {
            IPatternDetails.IInput base = baseInputs[slot];
            IPatternDetails.IInput scaled = executionInputs[slot];
            GenericStack[] originals = base.getPossibleInputs();
            GenericStack[] variants = scaled.getPossibleInputs();
            if (originals.length != variants.length) {
                throw new IllegalArgumentException("Execution substitutions changed");
            }
            for (int variant = 0; variant < originals.length; variant++) {
                GenericStack possible = originals[variant];
                GenericStack actual = variants[variant];
                long copies = Pp2mpTaskPlan.ratio(
                        Math.multiplyExact(actual.amount(), scaled.getMultiplier()),
                        Math.multiplyExact(possible.amount(), base.getMultiplier()));
                if (!possible.what().equals(actual.what())
                        || (executionCopies > 0 && executionCopies != copies)) {
                    throw new IllegalArgumentException("Non-linear execution inputs");
                }
                executionCopies = copies;
                if (!scaled.isValid(possible.what(), level) || scaled.getRemainingKey(possible.what()) != null) {
                    throw new IllegalArgumentException("Processing input remainder requires an adapter");
                }
            }
        }
        Map<AEKey, Long> expectedOutputs = Pp2mpTaskPlan.amounts(original.getOutputs());
        Map<AEKey, Long> actualOutputs = Pp2mpTaskPlan.amounts(execution.getOutputs());
        if (expectedOutputs.isEmpty() || !expectedOutputs.keySet().equals(actualOutputs.keySet())
                || !original.getPrimaryOutput().what().equals(execution.getPrimaryOutput().what())) {
            throw new IllegalArgumentException("Execution outputs changed");
        }
        for (Map.Entry<AEKey, Long> output : expectedOutputs.entrySet()) {
            if (Math.multiplyExact(output.getValue(), executionCopies) != actualOutputs.get(output.getKey())) {
                throw new IllegalArgumentException("Non-linear execution outputs");
            }
        }

        Map<AEKey, Long> held = Pp2mpTaskPlan.amounts(received);
        Map<AEKey, Long> encoded = Pp2mpTaskPlan.amounts(processing.getSparseInputs());
        if (!held.keySet().equals(encoded.keySet())) {
            throw new IllegalArgumentException("Received resources do not match the processing pattern");
        }
        long receivedCopies = -1;
        for (Map.Entry<AEKey, Long> input : encoded.entrySet()) {
            long copies = Pp2mpTaskPlan.ratio(held.get(input.getKey()), input.getValue());
            if (receivedCopies > 0 && receivedCopies != copies) {
                throw new IllegalArgumentException("Received input ratios differ");
            }
            receivedCopies = copies;
        }
        if (receivedCopies < executionCopies || receivedCopies % executionCopies != 0) {
            throw new IllegalArgumentException("Incomplete execution inputs");
        }
        // 验证第三方包装器的真实发料语义，不仅比较表面数量。
        if (execution.getClass() != original.getClass()) {
            KeyCounter[] probe = new KeyCounter[baseInputs.length];
            Map<AEKey, Long> offered = new LinkedHashMap<>();
            for (int slot = 0; slot < probe.length; slot++) {
                AEKey key = baseInputs[slot].getPossibleInputs()[0].what();
                long amount = Math.multiplyExact(baseInputs[slot].getMultiplier(), executionCopies);
                probe[slot] = new KeyCounter();
                probe[slot].add(key, amount);
                offered.merge(key, amount, Math::addExact);
            }
            Map<AEKey, Long> emitted = new LinkedHashMap<>();
            execution.pushInputsToExternalInventory(probe, (key, amount) -> {
                if (key == null || amount <= 0) {
                    throw new IllegalArgumentException("Invalid execution emission");
                }
                emitted.merge(key, amount, Math::addExact);
            });
            if (!offered.equals(emitted)) {
                throw new IllegalArgumentException("Execution changed the supplied resources");
            }
        }
        long batches = splitMode == TaskSplitMode.BATCH ? Pp2mpTaskBatch.configuredBatchCount(original) : 1;
        long units = Math.multiplyExact(receivedCopies, batches);
        AEItemKey definition = splitMode == TaskSplitMode.BATCH
                ? Pp2mpTaskPlan.singleDefinition(original) : original.getDefinition();
        IPatternDetails normalized = splitMode == TaskSplitMode.BATCH
                ? Pp2mpTaskPlan.restore(definition, level) : original;
        if (!Pp2mpTaskBatch.hasValidPrimaryOutput(normalized)) {
            throw new IllegalArgumentException("Invalid fake crafting primary output");
        }
        // 按单批样板的压缩输入顺序保存，每个计数器只持有真实交付的资源。
        IPatternDetails.IInput[] singleInputs = normalized.getInputs();
        KeyCounter[] pools = new KeyCounter[singleInputs.length];
        for (int slot = 0; slot < pools.length; slot++) {
            AEKey key = singleInputs[slot].getPossibleInputs()[0].what();
            pools[slot] = new KeyCounter();
            pools[slot].add(key, held.get(key));
        }
        return new Pp2mpTaskPlan(normalized, pools, units);
    }

    public static AEItemKey singleDefinition(IPatternDetails original) {
        AEProcessingPattern processing = Pp2mpTaskPlan.processing(original);
        long batches = Pp2mpTaskBatch.configuredBatchCount(original);
        ItemStack single = original.getDefinition().toStack();
        ItemStack encoded = PatternDetailsHelper.encodeProcessingPattern(
                Pp2mpTaskPlan.divide(processing.getSparseInputs(), batches),
                Pp2mpTaskPlan.divide(processing.getSparseOutputs(), batches));
        CompoundTag encodedTag = encoded.getTag();
        if (encodedTag == null) {
            throw new IllegalArgumentException("Normalized pattern has no recipe data");
        }
        single.getOrCreateTag().merge(encodedTag);
        if (single.getItem() instanceof Pp2mpPatternItem) {
            if (MaterialOutputModeResolver.hasFakeInputs(original)) {
                GenericStack marker = ItemStackData.getGenericStack(single, ComponentRegistry.REAL_OUTPUT_MARKER);
                if (marker == null) {
                    throw new IllegalArgumentException("Missing fake crafting real output marker");
                }
                ItemStackData.setGenericStack(single, ComponentRegistry.REAL_OUTPUT_MARKER,
                        new GenericStack(marker.what(), Pp2mpTaskPlan.ratio(marker.amount(), batches)));
            } else {
                ItemStackData.remove(single, ComponentRegistry.REAL_OUTPUT_MARKER);
            }
            ItemStackData.set(single, ComponentRegistry.PATTERN_BATCH_COUNT,
                    com.mojang.serialization.Codec.LONG, 1L);
        }
        AEItemKey definition = AEItemKey.of(single);
        if (definition == null) {
            throw new IllegalArgumentException("Normalized processing pattern must not be empty");
        }
        return definition;
    }

    private static long ratio(long amount, long base) {
        if (base <= 0 || amount <= 0 || amount % base != 0) {
            throw new IllegalArgumentException("Non-integral processing multiplier");
        }
        return amount / base;
    }

    private static GenericStack[] divide(GenericStack[] stacks, long divisor) {
        List<GenericStack> divided = new ArrayList<>(stacks.length);
        for (GenericStack stack : stacks) {
            divided.add(stack == null ? null
                    : new GenericStack(stack.what(), Pp2mpTaskPlan.ratio(stack.amount(), divisor)));
        }
        return divided.toArray(GenericStack[]::new);
    }

    private static Map<AEKey, Long> amounts(GenericStack[] stacks) {
        Map<AEKey, Long> result = new LinkedHashMap<>();
        for (GenericStack stack : stacks) {
            if (stack != null) {
                if (stack.amount() <= 0) {
                    throw new IllegalArgumentException("Non-positive pattern amount");
                }
                result.merge(stack.what(), stack.amount(), Math::addExact);
            }
        }
        return result;
    }

    public static Map<AEKey, Long> amounts(KeyCounter[] inputs) {
        Map<AEKey, Long> result = new LinkedHashMap<>();
        for (KeyCounter counter : inputs) {
            if (counter != null) {
                for (Object2LongMap.Entry<AEKey> entry : counter) {
                    if (entry.getLongValue() <= 0) {
                        throw new IllegalArgumentException("Non-positive received amount");
                    }
                    result.merge(entry.getKey(), entry.getLongValue(), Math::addExact);
                }
            }
        }
        return result;
    }

    public AEItemKey pattern() {
        return this.details.getDefinition();
    }

    /**
     * 单批材料模板只编译一次，扣账不依赖外部机器是否修改传入计数器。
     */
    public static final class InputTemplate {
        private final IPatternDetails pattern;
        private final List<GenericStack> slots;
        private final List<PendingMaterial> materials;
        private final NavigableMap<Integer, MaterialOutputMode> emptySlots;
        private final Map<Direction, Map<AEKey, Long>> externalInputs;

        public InputTemplate(IPatternDetails pattern) {
            this.pattern = pattern;
            List<GenericStack> inputs = new ArrayList<>();
            for (IPatternDetails.IInput input : pattern.getInputs()) {
                inputs.add(new GenericStack(input.getPossibleInputs()[0].what(), input.getMultiplier()));
            }
            this.slots = List.copyOf(inputs);
            // 只有已知处理样板复用静态计划；假合成仍由每笔票据生成实际材料。
            if ((pattern.getClass() != AEProcessingPattern.class && !(pattern instanceof Pp2mpPatternDetails))
                    || MaterialOutputModeResolver.hasFakeInputs(pattern)) {
                this.materials = List.of();
                this.emptySlots = Collections.emptyNavigableMap();
                this.externalInputs = Map.of();
                return;
            }
            AEProcessingPattern processing = Pp2mpTaskPlan.processing(pattern);
            List<Pp2mpPatternSlotMapper.SlotInput> mapped = Pp2mpPatternSlotMapper.map(processing, this.offer());
            if (mapped == null) {
                throw new IllegalArgumentException("Invalid compiled batch inputs");
            }
            MaterialOutputAttr config = MaterialOutputModeResolver.attr(pattern);
            this.materials = mapped.stream()
                    .filter(input -> config.mode(input.slot()) != MaterialOutputMode.FAKE_CRAFTING_CONVERTER)
                    .map(input -> new PendingMaterial(input.stack(), config.mode(input.slot()), input.slot())).toList();
            NavigableMap<Integer, MaterialOutputMode> empty = new TreeMap<>();
            Pp2mpTaskPlan.collectEmptySlots(processing, config, empty);
            this.emptySlots = Collections.unmodifiableNavigableMap(empty);
            Map<Direction, Map<AEKey, Long>> external = new LinkedHashMap<>();
            if (pattern instanceof Pp2mpPatternDetails && config.hasExplicitDirections()) {
                for (Pp2mpPatternSlotMapper.SlotInput input : mapped) {
                    external.computeIfAbsent(config.direction(input.slot()), ignored -> new LinkedHashMap<>())
                            .merge(input.stack().what(), input.stack().amount(), Utils::saturatingAdd);
                }
            } else {
                Map<AEKey, Long> requested = new LinkedHashMap<>();
                for (GenericStack input : this.slots) {
                    requested.merge(input.what(), input.amount(), Utils::saturatingAdd);
                }
                external.put(null, requested);
            }
            external.replaceAll((direction, group) -> Collections.unmodifiableMap(group));
            // 默认方向使用 null；保留方向和材料的插入顺序。
            this.externalInputs = Collections.unmodifiableMap(external);
        }

        public IPatternDetails pattern() {
            return this.pattern;
        }

        public List<PendingMaterial> materials() {
            return this.materials;
        }

        public NavigableMap<Integer, MaterialOutputMode> emptySlots() {
            return this.emptySlots;
        }

        public Map<Direction, Map<AEKey, Long>> externalInputs() {
            return this.externalInputs;
        }

        public boolean hasMaterialPlan() {
            return !this.materials.isEmpty();
        }

        public void validate(KeyCounter[] remaining) {
            if (remaining.length != this.slots.size()) {
                throw new IllegalArgumentException("Persisted input shape changed");
            }
            for (int slot = 0; slot < remaining.length; slot++) {
                GenericStack required = this.slots.get(slot);
                if (remaining[slot] == null || remaining[slot].get(required.what()) < required.amount()) {
                    throw new IllegalArgumentException("Insufficient persisted batch inputs");
                }
            }
        }

        public KeyCounter[] offer(KeyCounter[] remaining) {
            this.validate(remaining);
            return this.offer();
        }

        /* 外部机器可以修改计数器，每次调用必须交付独立副本。 */
        public KeyCounter[] offer() {
            KeyCounter[] offered = new KeyCounter[this.slots.size()];
            for (int slot = 0; slot < offered.length; slot++) {
                GenericStack required = this.slots.get(slot);
                offered[slot] = new KeyCounter();
                offered[slot].add(required.what(), required.amount());
            }
            return offered;
        }

        public void deduct(KeyCounter[] remaining) {
            this.validate(remaining);
            for (int slot = 0; slot < remaining.length; slot++) {
                GenericStack required = this.slots.get(slot);
                remaining[slot].remove(required.what(), required.amount());
                remaining[slot].removeZeros();
            }
        }
    }
}
