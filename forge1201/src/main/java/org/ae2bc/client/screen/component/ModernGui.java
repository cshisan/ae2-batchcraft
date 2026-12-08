package org.ae2bc.client.screen.component;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.Icon;
import appeng.client.gui.WidgetContainer;
import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.menu.AEBaseMenu;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.ae2bc.Ae2bcMod;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

public final class ModernGui {
    private static final ResourceLocation STATES = ModernGui.texture("states");
    public static final Blitter COG = ModernGui.icon(32, 64, 16, 16);
    public static final Blitter PRIORITY = ModernGui.icon(144, 64, 16, 16);
    public static final Blitter BACK = ModernGui.icon(96, 16, 16, 16);
    private static final Map<ResourceLocation, ResourceLocation> TEXTURES = ModernGui.createTextures();
    private static final Set<String> NATIVE_STYLES = Set.of("priority.json", "set_processing_pattern_amount.json",
            "set_stock_amount.json", "terminals/terminal_settings.json", "craft_amount.json", "craft_confirm.json",
            "craft_error.json", "crafting_status.json", "crafting_cpu.json");
    private static final Map<ScreenStyle, String> STYLE_PATHS = new WeakHashMap<>();

    private ModernGui() {
    }

    public static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(Ae2bcMod.MOD_ID, "textures/gui/modern/" + name + ".png");
    }

    public static Blitter icon(int x, int y, int width, int height) {
        return Blitter.texture(ModernGui.STATES, 256, 256).src(x, y, width, height);
    }

    private static Map<ResourceLocation, ResourceLocation> createTextures() {
        Map<ResourceLocation, ResourceLocation> textures = new HashMap<>();
        for (String name : new String[]{"background", "states", "pattern", "pattern_modes", "extra_panels",
                "toolbox", "text_field", "priority", "craft_amt", "terminal", "cpu_selector",
                "craftingreport", "craftingcpu", "craft_error", "checkbox"}) {
            textures.put(ResourceLocation.fromNamespaceAndPath("ae2", "textures/guis/" + name + ".png"),
                    ModernGui.texture(name));
        }
        return Map.copyOf(textures);
    }

    /* 仅替换本模组及其原生 AE2 子界面的素材，不覆盖其他 AE2 设备。 */
    public static boolean owns(AEBaseScreen<?> screen) {
        return screen.getClass().getName().startsWith("org.ae2bc.")
                || ModernGui.owns(screen.getMenu());
    }

    public static boolean owns(AEBaseMenu menu) {
        Object host = menu.getTarget();
        return menu.getClass().getName().startsWith("org.ae2bc.")
                || host != null && host.getClass().getName().startsWith("org.ae2bc.");
    }

    public static void registerStyle(String path, ScreenStyle style) {
        if (path.startsWith("/screens/") && ModernGui.NATIVE_STYLES.contains(path.substring("/screens/".length()))) {
            ModernGui.STYLE_PATHS.put(style, path.substring("/screens/".length()));
        }
    }

    /* 原生子界面只在菜单属于本模组时换用对应新版样式。 */
    public static ScreenStyle modernStyle(AEBaseMenu menu, ScreenStyle style) {
        String path = ModernGui.STYLE_PATHS.get(style);
        return ModernGui.owns(menu) && path != null
                ? StyleManager.loadStyleDoc("/screens/ae2_batchcraft/modern/" + path) : style;
    }

    public static boolean active() {
        return Minecraft.getInstance().screen instanceof AEBaseScreen<?> screen && ModernGui.owns(screen);
    }

    public static ResourceLocation resolveTexture(ResourceLocation original) {
        return ModernGui.active() ? ModernGui.TEXTURES.getOrDefault(original, original) : original;
    }

    public static Blitter toolbarBackground(boolean hovered, boolean focused) {
        return ModernGui.icon(hovered ? 212 : focused ? 194 : 176, 128, 18, 20);
    }

    public static Blitter smallIcon(Icon icon) {
        return switch (icon) {
            case CLEAR -> ModernGui.icon(224, 200, 8, 8);
            case SCHEDULING_DEFAULT -> ModernGui.icon(232, 200, 8, 8);
            case SUBSTITUTION_ENABLED -> ModernGui.icon(224, 208, 8, 8);
            case SUBSTITUTION_DISABLED -> ModernGui.icon(232, 208, 8, 8);
            case FLUID_SUBSTITUTION_ENABLED -> ModernGui.icon(224, 216, 8, 8);
            case FLUID_SUBSTITUTION_DISABLED -> ModernGui.icon(232, 216, 8, 8);
            default -> icon.getBlitter();
        };
    }

    public static void blit(GuiGraphics graphics, Blitter image, int z) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, z);
        image.blit(graphics);
        graphics.pose().popPose();
    }

    /* 用 1.20.1 的九宫格绘制保留新版 AE2 按钮边框，避免拉伸边缘。 */
    public static void button(GuiGraphics graphics, int x, int y, int width, int height,
                              boolean active, boolean highlighted) {
        String sprite = !active ? "button_disabled" : highlighted ? "button_highlighted" : "button";
        Blitter image = Blitter.texture(ModernGui.texture(sprite), 200, 20);
        int[] sourceX = {0, 3, 197, 200};
        int[] sourceY = {0, 3, 17, 20};
        int[] targetX = {x, x + 3, x + width - 3, x + width};
        int[] targetY = {y, y + 3, y + height - 3, y + height};
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                image.copy().src(sourceX[column], sourceY[row],
                                sourceX[column + 1] - sourceX[column], sourceY[row + 1] - sourceY[row])
                        .dest(targetX[column], targetY[row],
                                targetX[column + 1] - targetX[column], targetY[row + 1] - targetY[row]).blit(graphics);
            }
        }
    }

    public static void rightToolbar(GuiGraphics graphics, int x, int y, int width, int height) {
        ModernGui.toolbar(graphics, x, y, width, height, true);
    }

    public static void toolbar(GuiGraphics graphics, int x, int y, int width, int height, boolean right) {
        if (width <= 0 || height <= 0) {
            return;
        }
        Blitter image = Blitter.texture(ModernGui.texture(right ? "vertical_buttons_bg_right" : "vertical_buttons_bg"), 21, 26);
        ModernGui.blit(graphics, image.copy().src(0, 0, 21, 2).dest(x, y, width, 2), 1);
        ModernGui.blit(graphics, image.copy().src(0, 2, 21, 20).dest(x, y + 2, width, height - 6), 1);
        ModernGui.blit(graphics, image.copy().src(0, 22, 21, 4).dest(x, y + height - 4, width, 4), 1);
    }

    public static Button addButton(WidgetContainer widgets, String id, Component message, Runnable action) {
        ScrollingAE2Button button = new ScrollingAE2Button(message, ignored -> action.run());
        widgets.add(id, button);
        return button;
    }
}
