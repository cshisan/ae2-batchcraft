package org.ae2bc.pattern;

import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AEProcessingPattern;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.ae2bc.core.pattern.PatternBatchCount;

import java.util.*;

public record Pp2mpPatternDraft(
        List<GenericStack> inputs,
        List<GenericStack> outputs,
        MaterialOutputAttr outputAttr,
        long batchCount,
        Optional<GenericStack> realOutputMarker
) {
    public static final Codec<Pp2mpPatternDraft> CODEC = RecordCodecBuilder.create(builder -> builder.group(
            Pp2mpPatternDraft.slotsCodec(AEProcessingPattern.MAX_INPUT_SLOTS)
                    .fieldOf("inputs").forGetter(Pp2mpPatternDraft::inputs),
            Pp2mpPatternDraft.slotsCodec(AEProcessingPattern.MAX_OUTPUT_SLOTS)
                    .fieldOf("outputs").forGetter(Pp2mpPatternDraft::outputs),
            MaterialOutputAttr.CODEC.optionalFieldOf("output_attr", MaterialOutputAttr.EMPTY)
                    .forGetter(Pp2mpPatternDraft::outputAttr),
            Codec.LONG.validate(value -> value >= PatternBatchCount.DEFAULT
                            ? DataResult.success(value) : DataResult.error(() -> "Invalid pattern draft batch count"))
                    .optionalFieldOf("batch_count", PatternBatchCount.DEFAULT).forGetter(Pp2mpPatternDraft::batchCount),
            GenericStack.CODEC.validate(stack -> stack.amount() > 0
                            ? DataResult.success(stack) : DataResult.error(() -> "Invalid marker amount"))
                    .optionalFieldOf("real_output_marker").forGetter(Pp2mpPatternDraft::realOutputMarker)
    ).apply(builder, Pp2mpPatternDraft::new));

    public Pp2mpPatternDraft {
        inputs = inputs.stream().toList();
        outputs = outputs.stream().toList();
    }

    public boolean isEmpty() {
        return this.inputs.stream().allMatch(Objects::isNull)
                && this.outputs.stream().allMatch(Objects::isNull)
                && this.outputAttr.isEmpty()
                && this.batchCount == PatternBatchCount.DEFAULT
                && this.realOutputMarker.isEmpty();
    }

    /* 允许配方未完成，但拒绝越界槽位和非法数量。 */
    private static Codec<List<GenericStack>> slotsCodec(int maxSlots) {
        return GenericStack.FAULT_TOLERANT_NULLABLE_LIST_CODEC.validate(stacks -> {
            if (stacks.size() > maxSlots) {
                return DataResult.error(() -> "Too many pattern draft slots");
            }
            if (stacks.stream().anyMatch(stack -> stack != null && stack.amount() <= 0)) {
                return DataResult.error(() -> "Invalid pattern draft amount");
            }
            return DataResult.success(stacks);
        });
    }
}
