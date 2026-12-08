package org.ae2bc.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.Nullable;
import org.mockito.Mockito;

import java.util.HashMap;
import java.util.Map;

public final class CapabilityTestSupport {
    private final Level level;
    private final Map<BlockPos, BlockEntity> blocks = new HashMap<>();
    private final Map<Key, LazyOptional<?>> values = new HashMap<>();

    public CapabilityTestSupport(Level level) {
        this.level = level;
    }

    /* 为目标机器提供真实 LazyOptional，以覆盖 Forge 的能力替换和失效回调。 */
    public <T> LazyOptional<T> set(BlockPos pos, @Nullable Direction side, Capability<T> capability, @Nullable T value) {
        this.blocks.computeIfAbsent(pos, target -> {
            BlockEntity block = Mockito.mock(BlockEntity.class);
            Mockito.when(this.level.getBlockEntity(target)).thenReturn(block);
            Mockito.when(block.getCapability(Mockito.any(), Mockito.any())).thenAnswer(call -> {
                Capability<?> requested = call.getArgument(0);
                Direction face = call.getArgument(1);
                return this.values.getOrDefault(new Key(target, face, requested), LazyOptional.empty()).cast();
            });
            Mockito.when(block.getCapability(Mockito.any())).thenAnswer(call -> {
                Capability<?> requested = call.getArgument(0);
                return this.values.getOrDefault(new Key(target, null, requested), LazyOptional.empty()).cast();
            });
            return block;
        });
        Key key = new Key(pos, side, capability);
        LazyOptional<T> next = value == null ? LazyOptional.empty() : LazyOptional.of(() -> value);
        LazyOptional<?> previous = this.values.put(key, next);
        if (previous != null) {
            previous.invalidate();
        }
        return next;
    }

    private record Key(BlockPos pos, @Nullable Direction side, Capability<?> capability) {
    }
}
