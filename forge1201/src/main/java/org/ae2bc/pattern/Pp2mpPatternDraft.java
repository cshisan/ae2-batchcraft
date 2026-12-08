package org.ae2bc.pattern;

import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AEProcessingPattern;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.core.pattern.PatternBatchCount;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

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
            Codec.LONG.flatXmap(Pp2mpPatternDraft::validateBatchCount, Pp2mpPatternDraft::validateBatchCount)
                    .fieldOf("batch_count").forGetter(Pp2mpPatternDraft::batchCount),
            ItemStackData.STACK_CODEC
                    .optionalFieldOf("real_output_marker").forGetter(Pp2mpPatternDraft::realOutputMarker)
    ).apply(builder, Pp2mpPatternDraft::new));

    public Pp2mpPatternDraft {
        inputs = inputs.stream().toList();
        outputs = outputs.stream().toList();
    }

    /* 允许配方未完成，但拒绝越界槽位和非法数量。 */
    private static Codec<List<GenericStack>> slotsCodec(int maxSlots) {
        Codec<List<GenericStack>> codec = CompoundTag.CODEC.listOf().comapFlatMap(tags -> {
            List<GenericStack> stacks = new ArrayList<>(tags.size());
            for (CompoundTag tag : tags) {
                GenericStack stack = GenericStack.readTag(tag);
                if (!tag.isEmpty() && (stack == null || stack.amount() <= 0)) {
                    return DataResult.error(() -> "Invalid pattern draft slot");
                }
                stacks.add(stack);
            }
            return DataResult.success(stacks);
        }, stacks -> stacks.stream().map(GenericStack::writeTag).toList());
        return codec.flatXmap(stacks -> Pp2mpPatternDraft.validateSlots(stacks, maxSlots),
                stacks -> Pp2mpPatternDraft.validateSlots(stacks, maxSlots));
    }

    private static DataResult<Long> validateBatchCount(long value) {
        return value >= PatternBatchCount.DEFAULT ? DataResult.success(value)
                : DataResult.error(() -> "Invalid pattern draft batch count");
    }

    private static DataResult<List<GenericStack>> validateSlots(List<GenericStack> stacks, int maxSlots) {
        if (stacks.size() > maxSlots) {
            return DataResult.error(() -> "Too many pattern draft slots");
        }
        if (stacks.stream().anyMatch(stack -> stack != null && stack.amount() <= 0)) {
            return DataResult.error(() -> "Invalid pattern draft amount");
        }
        return DataResult.success(stacks);
    }

    public boolean isEmpty() {
        return this.inputs.stream().allMatch(Objects::isNull)
                && this.outputs.stream().allMatch(Objects::isNull)
                && this.outputAttr.isEmpty()
                && this.batchCount == PatternBatchCount.DEFAULT
                && this.realOutputMarker.isEmpty();
    }
}
