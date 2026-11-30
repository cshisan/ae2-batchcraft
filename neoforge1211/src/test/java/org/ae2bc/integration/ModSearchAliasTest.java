package org.ae2bc.integration;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.client.gui.me.search.RepoSearch;
import appeng.menu.me.common.GridInventoryEntry;
import mezz.jei.library.load.registration.ModInfoRegistration;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.DeferredHolder;
import org.ae2bc.Ae2bcMod;
import org.ae2bc.integration.jei.Ae2bcJeiPlugin;
import org.ae2bc.registry.ItemRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;

class ModSearchAliasTest {
    @Test
    void aliasMatchesEveryRegisteredItemAndIgnoresCase() {
        RepoSearch search = new RepoSearch();
        search.setSearchString("  @AE2BC  ");
        long serial = 0;
        for (DeferredHolder<Item, ? extends Item> item : ItemRegistry.ITEMS.getEntries()) {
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
    void jeiRegistersNewAliasAlongsideExistingAliases() {
        ModInfoRegistration registration = new ModInfoRegistration();
        new Ae2bcJeiPlugin().registerModInfo(registration);
        Assertions.assertEquals(Set.of("ae2bc", "aebc", "batchcraft", "aebatchcraft"),
                registration.getModAliases().get(Ae2bcMod.MOD_ID));
    }

    private static GridInventoryEntry pattern() {
        return new GridInventoryEntry(1, AEItemKey.of(ItemRegistry.PP2MP_PATTERN.get()), 1, 0, false);
    }

    private static GridInventoryEntry stone() {
        return new GridInventoryEntry(2, AEItemKey.of(Items.STONE), 1, 0, false);
    }
}
