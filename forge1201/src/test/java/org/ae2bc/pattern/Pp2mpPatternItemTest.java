package org.ae2bc.pattern;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.core.AppEng;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.hooks.GuiGraphicsHooks;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import org.ae2bc.common.utils.ItemStackData;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.component.ComponentRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

class Pp2mpPatternItemTest {
    private static final Level LEVEL = Mockito.mock(Level.class);

    private static Pp2mpPatternDraft draft() {
        return new Pp2mpPatternDraft(Arrays.asList(null, new GenericStack(AEItemKey.of(Items.DIRT), 16)),
                List.of(), MaterialOutputAttr.EMPTY, 1, Optional.empty());
    }

    private static ItemStack encodedPattern() {
        return Pp2mpPatternItem.encodePattern(PatternDetailsHelper.encodeProcessingPattern(
                        new GenericStack[]{new GenericStack(AEItemKey.of(Items.STONE), 3), null,
                                new GenericStack(AEFluidKey.of(Fluids.WATER), 1000)},
                        new GenericStack[]{new GenericStack(AEItemKey.of(Items.GRAVEL), 2)}),
                MaterialOutputAttr.EMPTY.withDirection(0, Direction.UP).withMode(1, MaterialOutputMode.DROP));
    }

    private static List<ListTag> invalidResources() {
        ListTag emptySlots = new ListTag();
        emptySlots.add(new CompoundTag());
        ListTag missingResource = new ListTag();
        CompoundTag missing = GenericStack.writeTag(new GenericStack(AEItemKey.of(Items.STONE), 1));
        missing.putString("id", "ae2_batchcraft:missing_resource");
        missingResource.add(missing);
        return List.of(new ListTag(), emptySlots, missingResource);
    }

    /* 走 AE2 实际的 Shift 物品渲染入口，草稿不得被当作正式样板解析。 */
    @Test
    void shiftRenderingBlankAndDraftPatternsPreservesTheirData() {
        ItemStack blank = new ItemStack(ItemRegistry.PP2MP_PATTERN.get());
        ItemStack renamed = blank.copy();
        renamed.setHoverName(Component.literal("Draft"));
        ItemStack draft = blank.copy();
        ItemStackData.set(draft, ComponentRegistry.PATTERN_DRAFT,
                Pp2mpPatternDraft.CODEC, Pp2mpPatternItemTest.draft());
        ItemStack configured = blank.copy();
        ItemStackData.set(configured, ComponentRegistry.MATERIAL_OUTPUT_CONFIG, MaterialOutputAttr.CODEC,
                MaterialOutputAttr.EMPTY.withMode(0, MaterialOutputMode.DROP));
        AppEng app = Mockito.mock(AppEng.class);
        Mockito.when(app.getClientLevel()).thenReturn(Pp2mpPatternItemTest.LEVEL);
        GuiGraphics graphics = Mockito.mock(GuiGraphics.class);
        try (MockedStatic<AppEng> applications = Mockito.mockStatic(
                AppEng.class, Mockito.withSettings().mockMaker(MockMakers.INLINE));
             MockedStatic<Screen> screens = Mockito.mockStatic(
                     Screen.class, Mockito.withSettings().mockMaker(MockMakers.INLINE))) {
            applications.when(AppEng::instance).thenReturn(app);
            screens.when(Screen::hasShiftDown).thenReturn(true);
            for (ItemStack stack : List.of(blank, renamed, draft, configured)) {
                CompoundTag before = stack.save(new CompoundTag());
                Pp2mpPatternItem item = ItemRegistry.PP2MP_PATTERN.get();
                Assertions.assertFalse(GuiGraphicsHooks.onRenderGuiItem(
                        graphics, null, Pp2mpPatternItemTest.LEVEL, stack, 0, 0, 0, 0));
                Assertions.assertNull(item.decode(stack, Pp2mpPatternItemTest.LEVEL, false));
                Assertions.assertNull(item.decode(AEItemKey.of(stack), Pp2mpPatternItemTest.LEVEL));
                item.appendHoverText(stack, Pp2mpPatternItemTest.LEVEL, new ArrayList<>(), TooltipFlag.Default.NORMAL);
                Assertions.assertEquals(before, stack.save(new CompoundTag()));
            }
            Mockito.verifyNoInteractions(graphics);
        }
    }

    @Test
    void emptyOrMissingResourcesReturnNoPatternAndKeepTheDraft() {
        for (String side : List.of("in", "out")) {
            for (ListTag invalid : Pp2mpPatternItemTest.invalidResources()) {
                ItemStack stack = Pp2mpPatternItemTest.encodedPattern();
                stack.getOrCreateTag().put(side, invalid.copy());
                ItemStackData.set(stack, ComponentRegistry.PATTERN_DRAFT,
                        Pp2mpPatternDraft.CODEC, Pp2mpPatternItemTest.draft());
                CompoundTag before = stack.save(new CompoundTag());
                Pp2mpPatternItem item = ItemRegistry.PP2MP_PATTERN.get();
                Assertions.assertNull(item.decode(stack, Pp2mpPatternItemTest.LEVEL, false));
                Assertions.assertNull(item.decode(AEItemKey.of(stack), Pp2mpPatternItemTest.LEVEL));
                Assertions.assertEquals(before, stack.save(new CompoundTag()));
            }
        }
    }

    /* 无效配方的自定义提示也必须安全，不能在原生提示已返回后再次抛异常。 */
    @Test
    void invalidPatternTooltipsPreserveRecipeAndDraftData() {
        Pp2mpPatternItem item = ItemRegistry.PP2MP_PATTERN.get();
        for (String side : List.of("in", "out")) {
            for (ListTag invalid : Pp2mpPatternItemTest.invalidResources()) {
                ItemStack stack = Pp2mpPatternItemTest.encodedPattern();
                stack.getOrCreateTag().put(side, invalid.copy());
                ItemStackData.set(stack, ComponentRegistry.PATTERN_DRAFT,
                        Pp2mpPatternDraft.CODEC, Pp2mpPatternItemTest.draft());
                CompoundTag before = stack.save(new CompoundTag());
                item.appendHoverText(stack, Pp2mpPatternItemTest.LEVEL, new ArrayList<>(), TooltipFlag.Default.NORMAL);
                CompoundTag after = stack.getTag();
                Assertions.assertNotNull(after);
                CompoundTag originalTag = before.getCompound("tag");
                for (String key : List.of("in", "out", "ae2_batchcraft")) {
                    Assertions.assertEquals(originalTag.get(key), after.get(key));
                }
                item.appendHoverText(stack, null, new ArrayList<>(), TooltipFlag.Default.NORMAL);
            }
        }
    }

    @Test
    void validPatternIgnoresUnfinishedDraftAndKeepsSparseSlotTooltips() {
        ItemStack stack = Pp2mpPatternItemTest.encodedPattern();
        ItemStackData.set(stack, ComponentRegistry.PATTERN_DRAFT,
                Pp2mpPatternDraft.CODEC, Pp2mpPatternItemTest.draft());
        CompoundTag before = stack.save(new CompoundTag());
        Pp2mpPatternItem item = ItemRegistry.PP2MP_PATTERN.get();
        Pp2mpPatternDetails details = item.decode(stack, Pp2mpPatternItemTest.LEVEL, false);
        Assertions.assertNotNull(details);
        AEProcessingPattern processing = Assertions.assertInstanceOf(AEProcessingPattern.class, details.getDelegate());
        Assertions.assertArrayEquals(new GenericStack[]{new GenericStack(AEItemKey.of(Items.STONE), 3),
                null, new GenericStack(AEFluidKey.of(Fluids.WATER), 1000)}, processing.getSparseInputs());
        Assertions.assertArrayEquals(new GenericStack[]{new GenericStack(AEItemKey.of(Items.GRAVEL), 2)},
                details.getOutputs());
        List<Component> lines = new ArrayList<>();
        item.appendHoverText(stack, Pp2mpPatternItemTest.LEVEL, lines, TooltipFlag.Default.NORMAL);
        List<TranslatableContents> configurations = lines.stream().map(Component::getContents)
                .filter(TranslatableContents.class::isInstance).map(TranslatableContents.class::cast)
                .filter(contents -> contents.getKey().equals("tooltip.ae2_batchcraft.material_output_config.entry"))
                .toList();
        Assertions.assertEquals(2, configurations.size());
        Component emptySlot = Assertions.assertInstanceOf(Component.class, configurations.get(1).getArgs()[0]);
        TranslatableContents emptySlotText = Assertions.assertInstanceOf(TranslatableContents.class, emptySlot.getContents());
        Assertions.assertEquals("gui.ae2_batchcraft.pattern.empty_input_slot", emptySlotText.getKey());
        Assertions.assertArrayEquals(new Object[]{2}, emptySlotText.getArgs());
        Assertions.assertEquals(before, stack.save(new CompoundTag()));
    }
}
