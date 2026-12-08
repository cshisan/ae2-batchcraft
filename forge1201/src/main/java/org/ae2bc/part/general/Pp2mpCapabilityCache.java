package org.ae2bc.part.general;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.NonNullConsumer;
import org.jetbrains.annotations.Nullable;

/* Forge 的能力监听必须随目标解绑，防止旧机器失效时唤醒已经换向的部件。 */
final class Pp2mpCapabilityCache<T> {
    private final Capability<T> capability;
    private final Runnable changed;
    private final NonNullConsumer<LazyOptional<T>> invalidated = this::onInvalidated;
    private @Nullable LazyOptional<T> current;

    Pp2mpCapabilityCache(Capability<T> capability, Runnable changed) {
        this.capability = capability;
        this.changed = changed;
    }

    /* 每次查询确认能力身份，只为同一个 LazyOptional 登记一次失效监听。 */
    @Nullable T find(Pp2mpAdjacentTarget.Target target) {
        LazyOptional<T> next = target.withLevel(level -> {
            BlockEntity entity = level.getBlockEntity(target.pos());
            return entity == null ? LazyOptional.empty() : entity.getCapability(this.capability, target.side());
        });
        if (this.current != next) {
            boolean replaced = this.current != null;
            this.clear();
            this.current = next;
            if (next.isPresent()) {
                next.addListener(this.invalidated);
            }
            if (replaced) {
                this.changed.run();
            }
        }
        return next.orElse(null);
    }

    private void onInvalidated(LazyOptional<T> previous) {
        if (this.current == previous) {
            this.current = null;
            this.changed.run();
        }
    }

    void clear() {
        if (this.current != null) {
            this.current.removeListener(this.invalidated);
            this.current = null;
        }
    }
}
