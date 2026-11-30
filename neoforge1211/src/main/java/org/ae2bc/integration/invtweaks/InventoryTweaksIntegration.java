package org.ae2bc.integration.invtweaks;

import net.neoforged.fml.InterModComms;
import net.neoforged.fml.event.lifecycle.InterModEnqueueEvent;
import org.ae2bc.Ae2bcMod;
import org.ae2bc.client.screen.Pp2mpCompactPatternScreen;
import org.ae2bc.client.screen.Pp2mpPatternScreen;

public final class InventoryTweaksIntegration {
    private InventoryTweaksIntegration() {
    }

    /* 禁用样板界面的容器整理，避免整理模组拦截 Ctrl＋中键配置操作。 */
    public static void register(InterModEnqueueEvent event) {
        InterModComms.sendTo(Ae2bcMod.MOD_ID, "invtweaks", "blacklist-screen", Pp2mpPatternScreen.class::getName);
        InterModComms.sendTo(Ae2bcMod.MOD_ID, "invtweaks", "blacklist-screen", Pp2mpCompactPatternScreen.class::getName);
    }
}
