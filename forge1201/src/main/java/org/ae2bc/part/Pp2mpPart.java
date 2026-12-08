package org.ae2bc.part;

import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import appeng.api.parts.IPart;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jspecify.annotations.Nullable;

public interface Pp2mpPart extends IPart {
    IManagedGridNode getMainNode();

    short getFrequency();

    default @Nullable IGrid grid() {
        return this.getMainNode().getGrid();
    }

    default boolean versionEq(short v1, short v2) {
        return v1 != 0 && v1 == v2;
    }

    default boolean validFrequency() {
        return this.getFrequency() != 0;
    }

    default boolean noFrequency() {
        return this.getFrequency() == 0;
    }

    default @Nullable Pp2mpPartCapabilities getPartCapabilities() {
        return null;
    }

    @Override
    default <T> LazyOptional<T> getCapability(Capability<T> capability) {
        Pp2mpPartCapabilities provider = this.getPartCapabilities();
        return provider == null ? LazyOptional.empty() : provider.get(capability);
    }
}
