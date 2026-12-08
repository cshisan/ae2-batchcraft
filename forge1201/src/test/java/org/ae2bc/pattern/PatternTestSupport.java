package org.ae2bc.pattern;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.pattern.AEProcessingPattern;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Assertions;

import java.util.Arrays;

public final class PatternTestSupport {
    private PatternTestSupport() {
    }

    /* 先验证测试样板实际生成了物品，再交给 AE2 解析。 */
    public static AEProcessingPattern processing(ItemStack encoded) {
        AEItemKey definition = AEItemKey.of(encoded);
        Assertions.assertNotNull(definition, "Processing pattern encoding returned an empty stack");
        return new AEProcessingPattern(definition);
    }

    public static class ScaledPattern implements IPatternDetails {
        private final IPatternDetails original;
        private final long copies;

        public ScaledPattern(IPatternDetails original, long copies) {
            this.original = original;
            this.copies = copies;
        }

        @Override
        public AEItemKey getDefinition() {
            return this.original.getDefinition();
        }

        @Override
        public IInput[] getInputs() {
            IInput[] base = this.original.getInputs();
            IInput[] result = new IInput[base.length];
            for (int slot = 0; slot < base.length; slot++) {
                IInput input = base[slot];
                result[slot] = new IInput() {
                    public GenericStack[] getPossibleInputs() {
                        return input.getPossibleInputs();
                    }

                    public long getMultiplier() {
                        return Math.multiplyExact(input.getMultiplier(), ScaledPattern.this.copies);
                    }

                    public boolean isValid(AEKey key, Level level) {
                        return input.isValid(key, level);
                    }

                    public AEKey getRemainingKey(AEKey key) {
                        return input.getRemainingKey(key);
                    }
                };
            }
            return result;
        }

        @Override
        public GenericStack[] getOutputs() {
            return Arrays.stream(this.original.getOutputs())
                    .map(stack -> new GenericStack(stack.what(), Math.multiplyExact(stack.amount(), this.copies)))
                    .toArray(GenericStack[]::new);
        }
    }
}
