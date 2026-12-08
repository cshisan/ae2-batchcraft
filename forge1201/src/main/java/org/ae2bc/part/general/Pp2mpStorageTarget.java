package org.ae2bc.part.general;

import appeng.api.behaviors.ExternalStorageStrategy;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypes;
import appeng.api.storage.MEStorage;
import appeng.capabilities.Capabilities;
import appeng.parts.automation.StackWorldBehaviors;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;

@SuppressWarnings("UnstableApiUsage")
public final class Pp2mpStorageTarget {
    private final Pp2mpAdjacentTarget adjacentTarget;
    private final Runnable contentsChanged;
    private final boolean extractableOnly;
    private final Pp2mpCapabilityCache<MEStorage> storageCache;
    private final Pp2mpCapabilityCache<IItemHandler> itemCache;
    private final Pp2mpCapabilityCache<IFluidHandler> fluidCache;
    private @Nullable Map<AEKeyType, ExternalStorageStrategy> strategies;
    private long cachedGeneration = Long.MIN_VALUE;

    public Pp2mpStorageTarget(
            Pp2mpAdjacentTarget adjacentTarget, Runnable contentsChanged,
            Runnable capabilityChanged, boolean extractableOnly
    ) {
        this.adjacentTarget = adjacentTarget;
        this.contentsChanged = contentsChanged;
        this.storageCache = new Pp2mpCapabilityCache<>(Capabilities.STORAGE, capabilityChanged);
        this.itemCache = new Pp2mpCapabilityCache<>(ForgeCapabilities.ITEM_HANDLER, capabilityChanged);
        this.fluidCache = new Pp2mpCapabilityCache<>(ForgeCapabilities.FLUID_HANDLER, capabilityChanged);
        this.extractableOnly = extractableOnly;
    }

    /* 共享能力缓存与策略解析，每次操作重新获取包装器，不缓存库存数量。 */
    public Map<AEKeyType, MEStorage> findStorages() {
        Pp2mpAdjacentTarget.Target target = this.adjacentTarget.resolve();
        if (target == null) {
            this.clear();
            return Map.of();
        }
        this.refreshCaches(target);

        Map<AEKeyType, MEStorage> result = new IdentityHashMap<>();
        MEStorage direct = this.storageCache.find(target);
        if (direct != null) {
            for (AEKeyType type : AEKeyTypes.getAll()) {
                result.put(type, direct);
            }
        } else if (this.strategies != null) {
            for (Map.Entry<AEKeyType, ExternalStorageStrategy> entry : this.strategies.entrySet()) {
                this.observeType(target, entry.getKey());
                MEStorage wrapper = entry.getValue().createWrapper(this.extractableOnly, this.contentsChanged);
                if (wrapper != null) {
                    result.put(entry.getKey(), wrapper);
                }
            }
        }
        return result;
    }

    /* 只解析请求类型，避免单资源供应操作创建所有类型的包装器。 */
    public @Nullable MEStorage findStorage(AEKeyType type) {
        Pp2mpAdjacentTarget.Target target = this.adjacentTarget.resolve();
        if (target == null) {
            this.clear();
            return null;
        }
        this.refreshCaches(target);
        MEStorage direct = this.storageCache.find(target);
        if (direct != null) {
            return direct;
        }
        this.observeType(target, type);
        ExternalStorageStrategy strategy = this.strategies == null ? null : this.strategies.get(type);
        return strategy == null ? null : strategy.createWrapper(this.extractableOnly, this.contentsChanged);
    }

    /* 相同目标复用能力监听器；失效通知和收发回调仅唤醒，不销毁缓存。 */
    private void refreshCaches(Pp2mpAdjacentTarget.Target target) {
        if (this.cachedGeneration != target.generation()) {
            this.clear();
            this.strategies = target.withLevel(level -> StackWorldBehaviors.createExternalStorageStrategies(
                    level, target.pos(), target.side()
            ));
            this.cachedGeneration = target.generation();
        }
    }

    /* Forge 仅为实际访问的资源能力订阅失效通知。 */
    private void observeType(Pp2mpAdjacentTarget.Target target, AEKeyType type) {
        if (type == AEKeyType.items()) {
            this.itemCache.find(target);
        } else if (type == AEKeyType.fluids()) {
            this.fluidCache.find(target);
        }
    }

    public void clear() {
        this.storageCache.clear();
        this.itemCache.clear();
        this.fluidCache.clear();
        this.strategies = null;
        this.cachedGeneration = Long.MIN_VALUE;
    }
}
