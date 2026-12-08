package org.ae2bc.pattern;


import appeng.core.definitions.AEItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import org.ae2bc.registry.RecipeRegistry;
import org.jspecify.annotations.NonNull;

public final class Pp2mpPatternConversionRecipe extends CustomRecipe {
    private static final RecipeSerializer<Pp2mpPatternConversionRecipe> SERIALIZER = new SimpleCraftingRecipeSerializer<>(Pp2mpPatternConversionRecipe::new);

    public Pp2mpPatternConversionRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    public static void register() {
        RecipeRegistry.RECIPE_SERIALIZERS.register(
                "pp2mp_pattern_conversion",
                () -> Pp2mpPatternConversionRecipe.SERIALIZER
        );
    }

    @Override
    public boolean matches(CraftingContainer input, @NonNull Level level) {
        int found = 0;
        for (int slot = 0; slot < input.getContainerSize(); slot++) {
            ItemStack stack = input.getItem(slot);
            if (!stack.isEmpty()) {
                if (!(stack.getItem() instanceof Pp2mpPatternItem) || ++found > 1) {
                    return false;
                }
            }
        }
        return found == 1;
    }

    @Override
    public @NonNull ItemStack assemble(CraftingContainer input, @NonNull RegistryAccess registries) {
        for (int slot = 0; slot < input.getContainerSize(); slot++) {
            ItemStack stack = input.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }

            return Pp2mpPatternItem.hasPatternData(stack)
                    ? Pp2mpPatternItem.toVanillaPattern(stack) : AEItems.BLANK_PATTERN.stack();
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width > 0 && height > 0;
    }

    @Override
    public @NonNull RecipeSerializer<?> getSerializer() {
        return Pp2mpPatternConversionRecipe.SERIALIZER;
    }
}
