package org.ae2bc.client.screen;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.me.items.SetProcessingPatternAmountScreen;
import appeng.client.gui.style.StyleManager;
import appeng.menu.SlotSemantics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModList;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.pattern.MaterialOutputAttr;
import org.ae2bc.pattern.Pp2mpEncodingTermMenu;
import org.ae2bc.pattern.Pp2mpPatternMenuHost;
import org.ae2bc.registry.ItemRegistry;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.List;

class PatternMiddleClickTest {
    /* 真实派发 Forge 点击事件，兼容模组存在时也必须先通过它们的拦截。 */
    private static void checkShortcuts(boolean compact) {
        Minecraft client = Minecraft.getInstance();
        Screen previous = client.screen;
        LocalPlayer previousPlayer = client.player;
        try (MockedStatic<?> sorting = PatternMiddleClickTest.mockSorting();
             MockedStatic<Screen> keys = Mockito.mockStatic(Screen.class, Mockito.CALLS_REAL_METHODS)) {
            keys.when(Screen::hasControlDown).thenReturn(false);
            keys.when(Screen::hasShiftDown).thenReturn(false);
            for (int scenario = 0; scenario < 7; scenario++) {
                ClientLevel level = Mockito.mock(ClientLevel.class);
                LocalPlayer player = ScreenCompatibilityTest.createClientPlayer();
                Inventory inventory = new Inventory(player);
                Mockito.when(level.isClientSide()).thenReturn(true);
                Mockito.when(level.getRecipeManager()).thenReturn(new RecipeManager());
                Mockito.when(player.level()).thenReturn(level);
                Mockito.when(player.getCommandSenderWorld()).thenReturn(level);
                Mockito.when(player.getDirection()).thenReturn(Direction.NORTH);
                Mockito.when(player.getInventory()).thenReturn(inventory);
                client.player = player;
                ItemStack pattern = new ItemStack(ItemRegistry.PP2MP_PATTERN.get());
                inventory.setItem(0, pattern);
                Pp2mpPatternMenuHost host = new Pp2mpPatternMenuHost(ItemRegistry.PP2MP_PATTERN.get(), player, 0,
                        pattern, null);
                host.getLogic().getEncodedInputInv().setStack(0, new GenericStack(AEItemKey.of(Items.IRON_INGOT), 8));
                host.getLogic().getEncodedInputInv().setStack(1, new GenericStack(AEFluidKey.of(Fluids.WATER), 1000));
                host.getLogic().getEncodedOutputInv().setStack(0, new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1));
                host.setOutputAttr(MaterialOutputAttr.EMPTY.withMode(0, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
                host.getRealOutputMarker().setStack(0, new GenericStack(AEItemKey.of(Items.DIAMOND), 1));
                Pp2mpEncodingTermMenu menu = new Pp2mpEncodingTermMenu(1, inventory, host);
                Pp2mpPatternScreen screen = compact
                        ? new Pp2mpCompactPatternScreen(menu, inventory, pattern.getHoverName(),
                        StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_encoding_terminal.json"))
                        : new Pp2mpPatternScreen(menu, inventory, pattern.getHoverName(),
                        StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_network_encoding_terminal.json"));
                client.screen = screen;
                screen.init(client, client.getWindow().getGuiScaledWidth(), client.getWindow().getGuiScaledHeight());
                client.player = null;
                Slot slot = switch (scenario) {
                    case 0, 3 -> menu.getSlots(SlotSemantics.PROCESSING_INPUTS).get(0);
                    case 1 -> menu.getSlots(SlotSemantics.PROCESSING_INPUTS).get(1);
                    case 2 -> menu.getRealOutputMarkerSlot();
                    case 4 -> menu.getSlots(SlotSemantics.PROCESSING_INPUTS).get(2);
                    default -> menu.getSlots(SlotSemantics.PROCESSING_OUTPUTS).get(0);
                };
                keys.when(Screen::hasControlDown).thenReturn(scenario >= 3 && scenario <= 5);
                double x = screen.getGuiLeft() + slot.x + 8;
                double y = screen.getGuiTop() + slot.y + 8;
                GuiGraphics graphics = new GuiGraphics(client, client.renderBuffers().bufferSource());
                screen.render(graphics, (int) x, (int) y, 0);
                graphics.flush();
                Assertions.assertSame(slot, screen.getSlotUnderMouse(), "Scenario " + scenario);
                int button = client.options.keyPickItem.getKey().getValue();
                ScreenEvent.MouseButtonPressed.Pre event = new ScreenEvent.MouseButtonPressed.Pre(screen, x, y, button);
                // 隔离整理请求，避免测试向不存在的服务器发送数据。
                MinecraftForge.EVENT_BUS.post(event);
                client.player = player;
                Assertions.assertFalse(event.isCanceled(), "Encoding shortcut swallowed in scenario " + scenario);
                Assertions.assertTrue(screen.mouseClicked(x, y, button));
                Class<? extends Screen> expected = switch (scenario) {
                    case 3, 4 -> Pp2mpMaterialOutputAttrScreen.class;
                    case 5 -> Pp2mpPatternBatchAttrScreen.class;
                    default -> SetProcessingPatternAmountScreen.class;
                };
                Assertions.assertInstanceOf(expected, client.screen, "Scenario " + scenario);
            }
        } finally {
            client.screen = previous;
            client.player = previousPlayer;
        }
    }

    private static @Nullable MockedStatic<?> mockSorting() {
        if (!ModList.get().isLoaded("invtweaks")) {
            return null;
        }
        try {
            return Mockito.mockStatic(Class.forName("invtweaks.util.Sorting"));
        } catch (ClassNotFoundException exception) {
            throw new AssertionError("Inventory Tweaks is loaded without its sorting implementation", exception);
        }
    }

    @Test
    void compactPatternKeepsAmountAndAttributeShortcuts() {
        PatternMiddleClickTest.checkShortcuts(true);
    }

    @Test
    void networkPatternKeepsAmountAndAttributeShortcuts() {
        PatternMiddleClickTest.checkShortcuts(false);
    }

    @Test
    void inventorySortingAndOtherMouseButtonsKeepTheirOriginalBehavior() {
        Minecraft client = Minecraft.getInstance();
        Screen previous = client.screen;
        LocalPlayer previousPlayer = client.player;
        Pp2mpPatternScreen pattern = Mockito.mock(Pp2mpPatternScreen.class);
        Mockito.when(pattern.getMenu()).thenReturn(Mockito.mock(Pp2mpEncodingTermMenu.class));
        Slot slot = new Slot(new Inventory(Mockito.mock(Player.class)), 0, 0, 0);
        List<AbstractContainerScreen<?>> screens = List.of(pattern, Mockito.mock(ComponentPlacerScreen.class));
        try (MockedStatic<?> sorting = PatternMiddleClickTest.mockSorting()) {
            client.player = null;
            for (AbstractContainerScreen<?> screen : screens) {
                client.screen = screen;
                Mockito.when(screen.getSlotUnderMouse()).thenReturn(slot);
                ScreenEvent.MouseButtonPressed.Pre middle = new ScreenEvent.MouseButtonPressed.Pre(screen, 8, 8, 2);
                MinecraftForge.EVENT_BUS.post(middle);
                Assertions.assertEquals(ModList.get().isLoaded("invtweaks"), middle.isCanceled());
                ScreenEvent.MouseButtonPressed.Pre left = new ScreenEvent.MouseButtonPressed.Pre(screen, 8, 8, 0);
                MinecraftForge.EVENT_BUS.post(left);
                Assertions.assertFalse(left.isCanceled());
            }
        } finally {
            client.screen = previous;
            client.player = previousPlayer;
        }
    }
}
