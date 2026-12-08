package org.ae2bc.integration;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.client.gui.me.search.RepoSearch;
import appeng.menu.me.common.GridInventoryEntry;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.helpers.IModIdHelper;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.ingredients.ListElementInfo;
import mezz.jei.library.ingredients.TypedIngredient;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.RegistryObject;
import org.ae2bc.Ae2bcMod;
import org.ae2bc.registry.ItemRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

class ModSearchAliasTest {
    private static GridInventoryEntry pattern() {
        return new GridInventoryEntry(1, AEItemKey.of(ItemRegistry.PP2MP_PATTERN.get()), 1, 0, false);
    }

    private static GridInventoryEntry stone() {
        return new GridInventoryEntry(2, AEItemKey.of(Items.STONE), 1, 0, false);
    }

    @Test
    void aliasMatchesEveryRegisteredItemAndIgnoresCase() {
        RepoSearch search = new RepoSearch();
        search.setSearchString("  @AE2BC  ");
        long serial = 0;
        for (RegistryObject<? extends Item> item : ItemRegistry.ITEMS.getEntries()) {
            AEItemKey key = AEItemKey.of(item.get());
            Assertions.assertTrue(search.matches(new GridInventoryEntry(serial++, key, 1, 0, false)));
        }
    }

    @Test
    void aliasDoesNotMatchUnrelatedResourcesOrLongerTerms() {
        GridInventoryEntry own = ModSearchAliasTest.pattern();
        GridInventoryEntry stone = ModSearchAliasTest.stone();
        RepoSearch search = new RepoSearch();
        search.setSearchString("@ae2bc");
        Assertions.assertTrue(search.matches(own));
        Assertions.assertFalse(search.matches(stone));
        search.setSearchString("@ae2bc_extra");
        Assertions.assertFalse(search.matches(own));
        search.setSearchString("@minecraft");
        Assertions.assertFalse(search.matches(own));
        Assertions.assertTrue(search.matches(stone));
        search.setSearchString("@" + Ae2bcMod.MOD_ID);
        Assertions.assertTrue(search.matches(own));
        search.setSearchString("@batchcraft");
        Assertions.assertTrue(search.matches(own));
    }

    @Test
    void addedAliasesAndTheirFragmentsMatchOnlyOwnMod() {
        GridInventoryEntry own = ModSearchAliasTest.pattern();
        GridInventoryEntry stone = ModSearchAliasTest.stone();
        RepoSearch search = new RepoSearch();
        for (String query : List.of("@aebc", "@aebatchcraft", "@bc", "@e2b", "@ebat")) {
            search.setSearchString(query);
            Assertions.assertTrue(search.matches(own), query);
            Assertions.assertFalse(search.matches(stone), query);
        }
    }

    @Test
    void compoundQueriesAndSearchCacheKeepNativeBehavior() {
        GridInventoryEntry own = ModSearchAliasTest.pattern();
        GridInventoryEntry stone = ModSearchAliasTest.stone();
        RepoSearch search = new RepoSearch();
        search.setSearchString("@ae2bc *" + ItemRegistry.PP2MP_PATTERN.getId().getPath());
        Assertions.assertTrue(search.matches(own));
        Assertions.assertFalse(search.matches(stone));
        search.setSearchString("@ae2bc @minecraft");
        Assertions.assertFalse(search.matches(own));
        Assertions.assertFalse(search.matches(stone));
        search.setSearchString("@ae2bc | @minecraft");
        Assertions.assertTrue(search.matches(own));
        Assertions.assertTrue(search.matches(stone));
        search.setSearchString("");
        Assertions.assertTrue(search.matches(own));
        Assertions.assertTrue(search.matches(stone));
    }

    @Test
    void otherModsCanStillMatchAliasThroughTheirOwnId() {
        AEKey key = Mockito.mock(AEKey.class);
        Mockito.when(key.getModId()).thenReturn("another_ae2bc_mod");
        RepoSearch search = new RepoSearch();
        search.setSearchString("@ae2bc");
        Assertions.assertTrue(search.matches(new GridInventoryEntry(1, key, 1, 0, false)));
    }

    @Test
    void jeiIndexesAliasesForOwnIngredientsOnly() {
        IIngredientManager manager = Mockito.mock(IIngredientManager.class);
        IIngredientHelper<ItemStack> helper = Mockito.mock(ItemHelper.class);
        IModIdHelper mods = Mockito.mock(IModIdHelper.class);
        Mockito.when(manager.getIngredientHelper(VanillaTypes.ITEM_STACK)).thenReturn(helper);
        Mockito.when(mods.getModNameForModId(Mockito.anyString())).thenAnswer(call -> call.getArgument(0));
        for (String id : List.of(Ae2bcMod.MOD_ID, "minecraft")) {
            ItemStack stack = new ItemStack(Items.STONE);
            Mockito.when(helper.getResourceLocation(Mockito.any(ItemStack.class))).thenReturn(new ResourceLocation(id, "test"));
            Mockito.when(helper.getDisplayModId(Mockito.any(ItemStack.class))).thenReturn(id);
            Mockito.when(helper.getDisplayName(Mockito.any(ItemStack.class))).thenReturn("test");
            IListElementInfo<ItemStack> info = ListElementInfo.create(
                    TypedIngredient.createUnvalidated(VanillaTypes.ITEM_STACK, stack), manager, mods);
            Assertions.assertNotNull(info);
            for (String alias : List.of("ae2bc", "aebc", "batchcraft", "aebatchcraft")) {
                Assertions.assertEquals(id.equals(Ae2bcMod.MOD_ID), info.getModNames().contains(alias));
            }
        }
    }

    public abstract static class ItemHelper implements IIngredientHelper<ItemStack> {
    }
}
