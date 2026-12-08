package org.ae2bc.client.screen;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.client.Point;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.me.common.TerminalSettingsScreen;
import appeng.client.gui.me.items.SetProcessingPatternAmountScreen;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.TabButton;
import appeng.core.localization.GuiText;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import guideme.Guide;
import guideme.Guides;
import guideme.compiler.ParsedGuidePage;
import guideme.indices.ItemIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import org.ae2bc.client.screen.component.DirectionLayout;
import org.ae2bc.client.screen.component.ModernGui;
import org.ae2bc.fake_crafting_converter.FakeCraftingConverterBlockEntity;
import org.ae2bc.fake_crafting_converter.FakeCraftingConverterMenu;
import org.ae2bc.ioport.Ae2bcIoPortBlockEntity;
import org.ae2bc.ioport.Ae2bcIoPortMenu;
import org.ae2bc.pattern.Pp2mpEncodingTermMenu;
import org.ae2bc.pattern.Pp2mpPatternMenuHost;
import org.ae2bc.placer.ComponentPlacerMenu;
import org.ae2bc.placer.ComponentPlacerMenuHost;
import org.ae2bc.registry.BlockRegistry;
import org.ae2bc.registry.ItemRegistry;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

class ScreenCompatibilityTest {
    /* 离屏绘制并保存图片；设置当前界面，确保与实际打开 GUI 时的绘制范围一致。 */
    static void render(Screen screen, Minecraft client) {
        ScreenCompatibilityTest.render(screen, client, screen.getClass().getSimpleName());
    }

    static void render(Screen screen, Minecraft client, String name) {
        ScreenCompatibilityTest.render(screen, client, name, true);
    }

    static void render(Screen screen, Minecraft client, String name, boolean modern) {
        Screen previous = client.screen;
        LocalPlayer previousPlayer = client.player;
        double previousScale = client.getWindow().getGuiScale();
        int width = client.getWindow().getWidth();
        int height = client.getWindow().getHeight();
        TextureTarget target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
        Map<Slot, Point> slotPositions = new IdentityHashMap<>();
        PoseStack modelView = RenderSystem.getModelViewStack();
        RenderSystem.backupProjectionMatrix();
        modelView.pushPose();
        try {
            if (client.player == null && ModList.get().isLoaded("invtweaks")) {
                client.player = ScreenCompatibilityTest.createClientPlayer();
            }
            client.screen = screen;
            client.getWindow().setGuiScale(1);
            if (screen instanceof AESubScreen<?, ?> subScreen) {
                for (Slot slot : subScreen.getMenu().slots) {
                    slotPositions.put(slot, new Point(slot.x, slot.y));
                    ScreenCompatibilityTest.moveSlot(slot, new Point(-10000, -10000));
                }
            }
            screen.init(client, width, height);
            Assertions.assertFalse(screen.children().isEmpty(), screen.getClass().getSimpleName());
            if (screen instanceof AEBaseScreen<?> aeScreen) {
                Assertions.assertEquals(modern, ModernGui.owns(aeScreen));
                ResourceLocation oldBackground = ResourceLocation.fromNamespaceAndPath("ae2", "textures/guis/background.png");
                Assertions.assertEquals(modern ? ModernGui.texture("background") : oldBackground,
                        ModernGui.resolveTexture(oldBackground));
            }
            target.setClearColor(0.1f, 0.1f, 0.1f, 1);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, width, height, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
            modelView.setIdentity();
            modelView.translate(0, 0, -20000);
            RenderSystem.applyModelViewMatrix();
            GuiGraphics graphics = new GuiGraphics(client, client.renderBuffers().bufferSource());
            screen.render(graphics, -1, -1, 0);
            graphics.flush();
            Path screenshots = Path.of(System.getProperty("ae2bc.test.results"), "screens");
            Files.createDirectories(screenshots);
            try (NativeImage image = Screenshot.takeScreenshot(target)) {
                image.writeToFile(screenshots.resolve(name + ".png"));
                if (screen instanceof AEBaseScreen<?> aeScreen
                        && (screen instanceof ComponentPlacerScreen || screen instanceof Pp2mpCompactPatternScreen)) {
                    ScreenCompatibilityTest.assertModernCorners(image, aeScreen, client);
                }
            }
        } catch (IOException exception) {
            throw new AssertionError("Failed to save GUI rendering", exception);
        } finally {
            target.destroyBuffers();
            client.getMainRenderTarget().bindWrite(true);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            client.getWindow().setGuiScale(previousScale);
            client.screen = previous;
            client.player = previousPlayer;
            slotPositions.forEach(ScreenCompatibilityTest::moveSlot);
        }
    }

    /* 整理模组初始化界面时需要玩家身份，物品绘制还需要冷却状态。 */
    static LocalPlayer createClientPlayer() {
        LocalPlayer player = Mockito.mock(LocalPlayer.class);
        Mockito.when(player.getUUID()).thenReturn(new UUID(0, 1));
        Mockito.when(player.getAbilities()).thenReturn(new Abilities());
        Mockito.when(player.getCooldowns()).thenReturn(new ItemCooldowns());
        return player;
    }

    /* AE2 的访问转换器在运行期允许移动槽位，测试编译路径仍保留原版 final 声明。 */
    private static void moveSlot(Slot slot, Point position) {
        try {
            Slot.class.getField("x").setInt(slot, position.getX());
            Slot.class.getField("y").setInt(slot, position.getY());
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Failed to prepare sub-screen slots", exception);
        }
    }

    /* 比对未被工具栏遮挡的边角，并验证紧凑界面顶边及工具栏对齐。 */
    private static void assertModernCorners(NativeImage actual, AEBaseScreen<?> screen, Minecraft client) throws IOException {
        try (InputStream stream = client.getResourceManager().open(ModernGui.texture("background"));
             NativeImage expected = NativeImage.read(stream)) {
            int width = screen.getXSize();
            int height = screen.getYSize();
            int left = screen.getGuiLeft();
            int top = screen.getGuiTop();
            int firstCorner = screen instanceof Pp2mpCompactPatternScreen ? 1 : 2;
            for (int corner = firstCorner; corner < 4; corner++) {
                for (int y = 0; y < 4; y++) {
                    for (int x = 0; x < 4; x++) {
                        int pixel = expected.getPixelRGBA((corner % 2 == 0 ? 0 : 252) + x,
                                (corner < 2 ? 0 : 252) + y);
                        if (pixel >>> 24 == 255) {
                            Assertions.assertEquals(pixel, actual.getPixelRGBA(left + (corner % 2 == 0 ? 0 : width - 4) + x,
                                    top + (corner < 2 ? 0 : height - 4) + y), "GUI corner " + corner + " at " + x + "," + y);
                        }
                    }
                }
            }
            if (screen instanceof Pp2mpCompactPatternScreen) {
                for (int y = 0; y < 4; y++) {
                    for (int x = 4; x < width - 4; x++) {
                        Assertions.assertEquals(expected.getPixelRGBA(x, y), actual.getPixelRGBA(left + x, top + y),
                                "Compact GUI top border at " + x + "," + y);
                    }
                }
                Assertions.assertEquals(expected.getPixelRGBA(4, 0), actual.getPixelRGBA(left - 10, top),
                        "Compact toolbar must align with the top border");
            }
        }
    }

    /* 确认附加指南被 AE2 收录、可编译，且物品快捷键能定位页面。 */
    @Test
    void bundledGuidePagesCompileAndItemsResolveToTheirPages() {
        ResourceLocation index = ResourceLocation.fromNamespaceAndPath("ae2_batchcraft", "index.md");
        Guide guide = Guides.getAll().stream().filter(candidate -> candidate.pageExists(index))
                .findFirst().orElseThrow(() -> new AssertionError("AE2 guide did not include BatchCraft pages"));
        List<ParsedGuidePage> pages = guide.getPages().stream()
                .filter(page -> "ae2_batchcraft".equals(page.getId().getNamespace())).toList();
        Assertions.assertTrue(pages.size() >= 20, "BatchCraft guide pages are missing");
        for (ParsedGuidePage page : pages) {
            Assertions.assertNotNull(guide.getPage(page.getId()), page.getId().toString());
        }
        ItemIndex items = guide.getIndex(ItemIndex.class);
        for (String item : List.of("component_placer", "fake_crafting_converter", "io_port", "pp2mp_input",
                "pp2mp_output", "pp2mp_resource_intake", "pp2mp_pattern")) {
            Assertions.assertNotNull(items.get(ResourceLocation.fromNamespaceAndPath("ae2_batchcraft", item)), item);
        }
    }

    @Test
    void allScreenStylesLoadWithAe2Fifteen() {
        for (String name : List.of("component_placer", "fake_crafting_converter", "io_port", "io_port_output_sides",
                "pp2mp_input", "pp2mp_output", "pp2mp_unit", "pp2mp_resource_intake", "pp2mp_provider_filter",
                "pp2mp_unit_port_input_type", "pp2mp_unit_port_output_type", "pp2mp_encoding_terminal",
                "pp2mp_network_encoding_terminal", "pp2mp_material_output_config", "pp2mp_pattern_batch_config",
                "pp2mp_provider_amount", "task_reset_confirmation")) {
            Assertions.assertDoesNotThrow(() -> StyleManager.loadStyleDoc("/screens/ae2_batchcraft/" + name + ".json"), name);
        }
        for (String name : List.of("priority", "set_processing_pattern_amount", "set_stock_amount",
                "terminals/terminal_settings", "craft_amount", "craft_confirm", "craft_error", "crafting_status", "crafting_cpu")) {
            Assertions.assertDoesNotThrow(() -> StyleManager.loadStyleDoc("/screens/ae2_batchcraft/modern/" + name + ".json"), name);
        }
    }

    @Test
    void stylesUseTheModernPaletteAndToolbarCoordinates() {
        ScreenStyle style = StyleManager.loadStyleDoc("/screens/ae2_batchcraft/component_placer.json");
        Assertions.assertEquals(0xFF413F54, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        Assertions.assertEquals(0xFFF2F2F2, style.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB());
        Assertions.assertEquals(3, style.getWidget("verticalToolbar").getLeft());
        Assertions.assertEquals(1, style.getWidget("verticalToolbar").getTop());
        ResourceLocation oldBackground = ResourceLocation.fromNamespaceAndPath("ae2", "textures/guis/background.png");
        Screen previous = Minecraft.getInstance().screen;
        try {
            Minecraft.getInstance().screen = null;
            Assertions.assertEquals(oldBackground, ModernGui.resolveTexture(oldBackground));
        } finally {
            Minecraft.getInstance().screen = previous;
        }
    }

    /* 在真实客户端资源环境初始化并绘制界面，发现旧 AE2 样式和控件 API 的运行期差异。 */
    @Test
    void complexScreensInitializeAndRenderWithThePortedStyles() {
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = Mockito.mock(ClientLevel.class);
        Player player = Mockito.mock(Player.class);
        Inventory inventory = new Inventory(player);
        Mockito.when(level.isClientSide()).thenReturn(true);
        Mockito.when(player.level()).thenReturn(level);
        Mockito.when(player.getCommandSenderWorld()).thenReturn(level);
        Mockito.when(player.getDirection()).thenReturn(Direction.NORTH);
        Mockito.when(player.getInventory()).thenReturn(inventory);
        Mockito.when(player.getAbilities()).thenReturn(new Abilities());

        ItemStack placer = new ItemStack(ItemRegistry.COMPONENT_PLACER.get());
        inventory.setItem(0, placer);
        ComponentPlacerMenuHost placerHost = new ComponentPlacerMenuHost(player, 0, placer, (owner, menu) -> {
        });
        ComponentPlacerScreen placerScreen = new ComponentPlacerScreen(new ComponentPlacerMenu(1, inventory, placerHost),
                inventory, placer.getHoverName(), StyleManager.loadStyleDoc("/screens/ae2_batchcraft/component_placer.json"));
        ScreenCompatibilityTest.render(placerScreen, client);

        FakeCraftingConverterBlockEntity converter = new FakeCraftingConverterBlockEntity(BlockPos.ZERO,
                BlockRegistry.FAKE_CRAFTING_CONVERTER.get().defaultBlockState());
        converter.setLevel(level);
        FakeCraftingConverterScreen converterScreen = new FakeCraftingConverterScreen(new FakeCraftingConverterMenu(
                FakeCraftingConverterMenu.TYPE, 2, inventory, converter), inventory,
                Component.translatable("block.ae2_batchcraft.fake_crafting_converter"),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/fake_crafting_converter.json"));
        ScreenCompatibilityTest.render(converterScreen, client);

        Ae2bcIoPortBlockEntity port = new Ae2bcIoPortBlockEntity(BlockPos.ZERO, BlockRegistry.IO_PORT.get().defaultBlockState());
        port.setLevel(level);
        Ae2bcIoPortScreen portScreen = new Ae2bcIoPortScreen(new Ae2bcIoPortMenu(3, inventory, port), inventory,
                Component.translatable("block.ae2_batchcraft.io_port"),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/io_port.json"));
        ScreenCompatibilityTest.render(portScreen, client);
        ScreenCompatibilityTest.render(new IoPortOutputSidesScreen(portScreen), client);

        inventory.setItem(0, new ItemStack(ItemRegistry.PP2MP_PATTERN.get()));
        Pp2mpPatternMenuHost patternHost = new Pp2mpPatternMenuHost(ItemRegistry.PP2MP_PATTERN.get(), player, 0,
                inventory.getItem(0), null);
        Pp2mpEncodingTermMenu patternMenu = new Pp2mpEncodingTermMenu(4, inventory, patternHost);
        Pp2mpCompactPatternScreen patternScreen = new Pp2mpCompactPatternScreen(patternMenu, inventory, inventory.getItem(0).getHoverName(),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_encoding_terminal.json"));
        ScreenCompatibilityTest.render(patternScreen, client);
        Assertions.assertFalse(patternScreen.children().stream().anyMatch(child -> child instanceof TabButton button
                && button.getMessage().equals(GuiText.CraftingStatus.text())), "Compact screen must not create crafting status");
        Pp2mpPatternScreen networkPatternScreen = new Pp2mpPatternScreen(patternMenu, inventory,
                inventory.getItem(0).getHoverName(),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_network_encoding_terminal.json"));
        ScreenCompatibilityTest.render(networkPatternScreen, client);
        Assertions.assertTrue(networkPatternScreen.children().stream().anyMatch(child -> child instanceof TabButton button
                        && button.visible && button.getMessage().equals(GuiText.CraftingStatus.text())),
                "Network screen must retain crafting status");
        ScreenCompatibilityTest.render(new Pp2mpMaterialOutputAttrScreen(patternScreen, 0,
                DirectionLayout.fromPlayerFacing(Direction.NORTH)), client);
        ScreenCompatibilityTest.render(new Pp2mpPatternBatchAttrScreen(patternScreen), client);
        ScreenCompatibilityTest.render(new SetProcessingPatternAmountScreen<>(patternScreen,
                new GenericStack(AEItemKey.of(Items.IRON_INGOT), 64), ignored -> {
        }), client);
        ScreenCompatibilityTest.render(new TerminalSettingsScreen<>(patternScreen), client);
    }
}
