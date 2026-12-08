package org.ae2bc.part.general;

import appeng.api.crafting.IPatternDetails;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.stacks.KeyCounter;
import appeng.capabilities.Capabilities;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

public final class Pp2mpCraftingTarget {
    private final Pp2mpAdjacentTarget adjacentTarget;
    private final Pp2mpCapabilityCache<ICraftingMachine> machineCache;
    private long cachedGeneration = Long.MIN_VALUE;

    public Pp2mpCraftingTarget(Pp2mpAdjacentTarget adjacentTarget, Runnable changed) {
        this.adjacentTarget = adjacentTarget;
        this.machineCache = new Pp2mpCapabilityCache<>(Capabilities.CRAFTING_MACHINE, changed);
    }

    /* 复用相同地址的能力缓存，能力失效后在正常调用中重新查询。 */
    public @Nullable ICraftingMachine findMachine() {
        Pp2mpAdjacentTarget.Target target = this.adjacentTarget.resolve();
        if (target == null) {
            this.clear();
            return null;
        }

        if (this.cachedGeneration != target.generation()) {
            this.machineCache.clear();
            this.cachedGeneration = target.generation();
        }

        return this.machineCache.find(target);
    }

    public boolean acceptsPlans() {
        ICraftingMachine machine = this.findMachine();
        return machine != null && machine.acceptsPlans();
    }

    public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs, Direction direction) {
        ICraftingMachine machine = this.findMachine();
        return machine != null && machine.acceptsPlans()
                && machine.pushPattern(pattern, inputs, direction);
    }

    public void clear() {
        this.machineCache.clear();
        this.cachedGeneration = Long.MIN_VALUE;
    }
}
