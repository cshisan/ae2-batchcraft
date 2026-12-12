package org.ae2bc.integration.jei;

import appeng.api.integrations.jei.IngredientConverter;
import appeng.api.integrations.jei.IngredientConverters;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.core.sync.BasePacket;
import appeng.core.sync.network.NetworkHandler;
import appeng.integration.modules.jei.FluidIngredientConverter;
import appeng.integration.modules.jei.GenericEntryStackHelper;
import appeng.integration.modules.jei.ItemIngredientConverter;
import appeng.menu.me.common.IClientRepo;
import appeng.menu.slot.FakeSlot;
import appeng.parts.encoding.EncodingMode;
import appeng.util.inv.AppEngInternalInventory;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import org.ae2bc.pattern.Pp2mpEncodingTermMenu;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.lang.reflect.Proxy;
import java.util.Set;

class Pp2mpPatternTransferHandlerTest {
    private static final IIngredientType<GenericStack> CUSTOM_RESOURCE = () -> GenericStack.class;

    @BeforeAll
    static void registerIngredientConverters() {
        IngredientConverters.register(new ItemIngredientConverter());
        IngredientConverters.register(new FluidIngredientConverter());
        IngredientConverters.register(new IngredientConverter<GenericStack>() {
            @Override
            public @NonNull IIngredientType<GenericStack> getIngredientType() {
                return Pp2mpPatternTransferHandlerTest.CUSTOM_RESOURCE;
            }

            @Override
            public GenericStack getIngredientFromStack(GenericStack stack) {
                return stack;
            }

            @Override
            public GenericStack getStackFromIngredient(GenericStack ingredient) {
                return ingredient;
            }
        });
    }

    private static IRecipeSlotsView slots(List<IRecipeSlotView> inputs) {
        IRecipeSlotsView slots = Mockito.mock(IRecipeSlotsView.class);
        IRecipeSlotView output = Pp2mpPatternTransferHandlerTest.slot(
                Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.GRAVEL, 3)));
        Mockito.when(slots.getSlotViews(RecipeIngredientRole.INPUT)).thenReturn(inputs);
        Mockito.when(slots.getSlotViews(RecipeIngredientRole.OUTPUT)).thenReturn(List.of(output));
        return slots;
    }

    private static IRecipeSlotView slot(ITypedIngredient<?>... ingredients) {
        IRecipeSlotView slot = Mockito.mock(IRecipeSlotView.class);
        List<ITypedIngredient<?>> entries = List.of(ingredients);
        Mockito.when(slot.getAllIngredients()).thenAnswer(invocation -> entries.stream());
        return slot;
    }

    private static FakeSlot[] processingSlots(int firstIndex, int count) {
        AppEngInternalInventory inventory = new AppEngInternalInventory(count);
        FakeSlot[] slots = new FakeSlot[count];
        for (int index = 0; index < count; index++) {
            slots[index] = new FakeSlot(inventory, index);
            slots[index].index = firstIndex + index;
        }
        return slots;
    }

    @Test
    void independentMenuUsesBuiltInAe2Integration() {
        Pp2mpPatternTransferHandler handler = new Pp2mpPatternTransferHandler(
                Mockito.mock(IRecipeTransferHandlerHelper.class));
        Assertions.assertEquals(Pp2mpEncodingTermMenu.class, handler.getContainerClass());
        Assertions.assertSame(Pp2mpEncodingTermMenu.TYPE, handler.getMenuType().orElseThrow());
    }

    /* 自定义资源只能通过 AE2 注册的转换器编码，预检和实际发包必须走同一入口。 */
    @Test
    void transfersRegisteredCustomResourcesWithoutStandaloneAe2JeiIntegration() {
        IRecipeTransferHandlerHelper helper = Mockito.mock(IRecipeTransferHandlerHelper.class);
        Mockito.when(helper.createUserErrorWithTooltip(Mockito.any()))
                .thenReturn(Mockito.mock(IRecipeTransferError.class));
        Pp2mpPatternTransferHandler handler = new Pp2mpPatternTransferHandler(helper);
        GenericStack input = new GenericStack(AEFluidKey.of(Fluids.WATER), 10_000_000_000L);
        GenericStack output = new GenericStack(AEFluidKey.of(Fluids.LAVA), 20_000_000_000L);
        IRecipeSlotsView recipe = Pp2mpPatternTransferHandlerTest.slots(List.of(
                Pp2mpPatternTransferHandlerTest.slot(
                        Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.IRON_INGOT, 2))),
                Pp2mpPatternTransferHandlerTest.slot(
                        Pp2mpPatternTransferHandlerTest.typedIngredient(Pp2mpPatternTransferHandlerTest.CUSTOM_RESOURCE, input))));
        IRecipeSlotView outputSlot = Pp2mpPatternTransferHandlerTest.slot(
                Pp2mpPatternTransferHandlerTest.typedIngredient(Pp2mpPatternTransferHandlerTest.CUSTOM_RESOURCE, output));
        Mockito.when(recipe.getSlotViews(RecipeIngredientRole.OUTPUT)).thenReturn(List.of(outputSlot));
        Pp2mpEncodingTermMenu menu = Mockito.mock(Pp2mpEncodingTermMenu.class);
        IClientRepo repository = Mockito.mock(IClientRepo.class);
        Mockito.when(repository.getAllEntries()).thenReturn(Set.of());
        Mockito.when(menu.getClientRepo()).thenReturn(repository);
        ServerPlayer player = Mockito.mock(ServerPlayer.class);
        Mockito.when(menu.getPlayerInventory()).thenReturn(new Inventory(player));
        FakeSlot[] inputSlots = Pp2mpPatternTransferHandlerTest.processingSlots(0, 9);
        FakeSlot[] outputSlots = Pp2mpPatternTransferHandlerTest.processingSlots(9, 3);
        Mockito.when(menu.getProcessingInputSlots()).thenReturn(inputSlots);
        Mockito.when(menu.getProcessingOutputSlots()).thenReturn(outputSlots);
        player.containerMenu = menu;
        NetworkHandler network = Mockito.mock(NetworkHandler.class);
        Mockito.doAnswer(invocation -> {
            invocation.getArgument(0, BasePacket.class).serverPacketData(player);
            return null;
        }).when(network).sendToServer(Mockito.any());
        try (MockedStatic<NetworkHandler> networks = Mockito.mockStatic(NetworkHandler.class)) {
            networks.when(NetworkHandler::instance).thenReturn(network);
            Assertions.assertNull(handler.transferRecipe(menu, new Object(), recipe, player, false, false));
            Mockito.verify(menu, Mockito.never()).resetRecipeConfiguration();
            Mockito.verifyNoInteractions(network);

            Assertions.assertNull(handler.transferRecipe(menu, new Object(), recipe, player, false, true));
            Mockito.verify(menu).resetRecipeConfiguration();
            Mockito.verify(menu).setMode(EncodingMode.PROCESSING);
            Mockito.verify(network, Mockito.times(inputSlots.length + outputSlots.length)).sendToServer(Mockito.any());
            Mockito.verify(menu).setFilter(Mockito.eq(inputSlots[0].index), Mockito.argThat(stack ->
                    new GenericStack(AEItemKey.of(Items.IRON_INGOT), 2).equals(GenericStack.fromItemStack(stack))));
            Mockito.verify(menu).setFilter(Mockito.eq(inputSlots[1].index), Mockito.argThat(stack ->
                    input.equals(GenericStack.fromItemStack(stack))));
            Mockito.verify(menu).setFilter(Mockito.eq(outputSlots[0].index), Mockito.argThat(stack ->
                    output.equals(GenericStack.fromItemStack(stack))));
        }
    }

    @Test
    void mergesIngredientsBeforeCapacityCheckAndPreservesFluidAmount() {
        List<IRecipeSlotView> inputs = new ArrayList<>();
        for (int slot = 0; slot < 12; slot++) {
            inputs.add(Pp2mpPatternTransferHandlerTest.slot(
                    Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.STONE, 2))));
        }
        inputs.add(Pp2mpPatternTransferHandlerTest.slot(
                Pp2mpPatternTransferHandlerTest.typedIngredient(ForgeTypes.FLUID_STACK, new FluidStack(Fluids.WATER, 1000))));
        Pp2mpPatternTransferHandler.ProcessingRecipe plan = this.prepare(inputs, Map.of(), 2, 1);
        Assertions.assertNull(plan.errorKey());
        Assertions.assertEquals(List.of(new GenericStack(AEItemKey.of(Items.STONE), 24),
                new GenericStack(AEFluidKey.of(Fluids.WATER), 1000)), plan.inputs());
        Assertions.assertEquals(List.of(new GenericStack(AEItemKey.of(Items.GRAVEL), 3)), plan.outputs());
    }

    @Test
    void choosesPreferredInputWithoutCombiningAlternativeIngredients() {
        IRecipeSlotView alternatives = Pp2mpPatternTransferHandlerTest.slot(
                Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.STONE, 2)),
                Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.COBBLESTONE, 2)));
        Pp2mpPatternTransferHandler.ProcessingRecipe plan = this.prepare(
                List.of(alternatives), Map.of(AEItemKey.of(Items.COBBLESTONE), 5), 1, 1);
        Assertions.assertNull(plan.errorKey());
        Assertions.assertEquals(List.of(new GenericStack(AEItemKey.of(Items.COBBLESTONE), 2)), plan.inputs());
    }

    @Test
    void unsupportedResourceRejectsWholeRecipeInsteadOfDroppingOneSlot() {
        ITypedIngredient<?> unsupported = Pp2mpPatternTransferHandlerTest.typedIngredient(() -> String.class, "unsupported");
        Pp2mpPatternTransferHandler.ProcessingRecipe plan = this.prepare(
                List.of(Pp2mpPatternTransferHandlerTest.slot(
                                Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.STONE))),
                        Pp2mpPatternTransferHandlerTest.slot(unsupported)), Map.of(), 9, 3);
        Assertions.assertEquals("gui.ae2_batchcraft.pattern_transfer.unsupported", plan.errorKey());
        Assertions.assertTrue(plan.inputs().isEmpty());
        Assertions.assertTrue(plan.outputs().isEmpty());
    }

    @Test
    void rejectsOverflowAndExcessSlotsWithoutReturningPartialRecipe() {
        List<IRecipeSlotView> inputs = List.of(Pp2mpPatternTransferHandlerTest.slot(
                        Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.STONE))),
                Pp2mpPatternTransferHandlerTest.slot(
                        Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, new ItemStack(Items.COBBLESTONE))));
        Assertions.assertEquals("gui.ae2_batchcraft.pattern_transfer.too_large",
                this.prepare(inputs, Map.of(), 1, 1).errorKey());
        Assertions.assertEquals("gui.ae2_batchcraft.pattern_transfer.too_large",
                this.prepare(inputs, Map.of(), 9, 0).errorKey());
        Pp2mpPatternTransferHandler.ProcessingRecipe overflow = Pp2mpPatternTransferHandler.prepareRecipe(
                Pp2mpPatternTransferHandlerTest.slots(inputs),
                ingredient -> new GenericStack(AEItemKey.of(Items.STONE), Long.MAX_VALUE),
                Map.of(), 9, 3);
        Assertions.assertEquals("gui.ae2_batchcraft.pattern_transfer.amount_overflow", overflow.errorKey());
        Assertions.assertTrue(overflow.inputs().isEmpty());
    }

    @Test
    void inspectionDoesNotConsumeCarriedOrRecipeItems() {
        ItemStack stack = new ItemStack(Items.STONE, 32);
        IRecipeSlotView slot = Pp2mpPatternTransferHandlerTest.slot(Pp2mpPatternTransferHandlerTest.typedIngredient(VanillaTypes.ITEM_STACK, stack));
        Assertions.assertNull(this.prepare(List.of(slot), Map.of(), 9, 3).errorKey());
        Assertions.assertEquals(32, stack.getCount());
    }

    private Pp2mpPatternTransferHandler.ProcessingRecipe prepare(
            List<IRecipeSlotView> inputs, Map<AEKey, Integer> priorities, int inputSlots, int outputSlots
    ) {
        return Pp2mpPatternTransferHandler.prepareRecipe(Pp2mpPatternTransferHandlerTest.slots(inputs),
                GenericEntryStackHelper::ingredientToStack, priorities, inputSlots, outputSlots);
    }

    private static ITypedIngredient<?> typedIngredient(IIngredientType<?> type, Object ingredient) {
        Object proxy = Proxy.newProxyInstance(
                ITypedIngredient.class.getClassLoader(),
                new Class<?>[]{ITypedIngredient.class},
                (instance, method, arguments) -> switch (method.getName()) {
                    case "getType" -> type;
                    case "getIngredient" -> ingredient;
                    case "toString" -> "TypedIngredient[" + type + ", " + ingredient + "]";
                    case "hashCode" -> System.identityHashCode(instance);
                    case "equals" -> instance == arguments[0];
                    default -> throw new UnsupportedOperationException(method.toString());
                });
        return ITypedIngredient.class.cast(proxy);
    }
}
