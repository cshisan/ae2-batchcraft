package org.ae2bc.part.codec;

import net.minecraft.network.FriendlyByteBuf;
import org.ae2bc.core.part.OutputPageConfig;

public interface OutputPageAttrPacket {
    static void write(FriendlyByteBuf data, OutputPageConfig config) {
        data.writeBoolean(config.productExtraction());
    }

    static OutputPageConfig read(FriendlyByteBuf data) {
        return new OutputPageConfig(data.readBoolean());
    }
}
