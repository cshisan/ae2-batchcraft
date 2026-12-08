package org.ae2bc.part.unit.port;

import appeng.api.behaviors.PickupSink;
import appeng.api.behaviors.PickupStrategy;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.util.SettingsFrom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.ae2bc.part.general.Pp2mpAdjacentTarget;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerLogic;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerPart;
import org.ae2bc.part.unit.port.part.Pp2mpUnitBreakPortPart;
import org.ae2bc.registry.ItemRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@SuppressWarnings("UnstableApiUsage")
class BreakPortEnchantmentsTest {
    private static Map<Enchantment, Integer> enchantments(Enchantment enchantment, int level) {
        return Map.of(enchantment, level);
    }

    private static CompoundTag enchantmentTag(Map<Enchantment, Integer> enchantments) {
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        EnchantmentHelper.setEnchantments(enchantments, tool);
        return Objects.requireNonNull(tool.getTag());
    }

    private static CompoundTag export(Pp2mpUnitBreakPortPart port, SettingsFrom from) {
        CompoundTag result = new CompoundTag();
        port.exportSettings(from, result);
        return result;
    }

    @Test
    void nativeEnchantingAndBookRulesRecognizeTheSameMiningEnchantments() {
        ItemStack stack = new ItemStack(ItemRegistry.PP2MP_UNIT_PORT_BREAK.get());
        Assertions.assertTrue(stack.isEnchantable());
        Assertions.assertEquals(10, stack.getEnchantmentValue());
        for (Enchantment enchantment : List.of(
                Enchantments.SILK_TOUCH, Enchantments.BLOCK_FORTUNE, Enchantments.BLOCK_EFFICIENCY, Enchantments.UNBREAKING)) {
            Assertions.assertTrue(stack.canApplyAtEnchantingTable(enchantment), enchantment.getDescriptionId());
            Assertions.assertFalse(EnchantmentHelper.getAvailableEnchantmentResults(30, stack, false)
                    .isEmpty(), enchantment.getDescriptionId());
        }
        Assertions.assertFalse(stack.canApplyAtEnchantingTable(Enchantments.SHARPNESS));
    }

    @Test
    void placedEnchantmentsSurviveSavingBothDropPathsAndReinstallation() {
        Fixture fixture = new Fixture();
        ItemStack original = new ItemStack(ItemRegistry.PP2MP_UNIT_PORT_BREAK.get());
        Map<Enchantment, Integer> enchantments = BreakPortEnchantmentsTest.enchantments(Enchantments.SILK_TOUCH, 1);
        EnchantmentHelper.setEnchantments(enchantments, original);
        original.setHoverName(Component.literal("测试破坏端口"));
        fixture.port.importSettings(SettingsFrom.DISMANTLE_ITEM, original.getOrCreateTag(), null);
        CompoundTag saved = new CompoundTag();
        fixture.port.writeToNBT(saved);
        Fixture restored = new Fixture();
        restored.port.readFromNBT(saved);

        for (boolean wrenched : List.of(false, true)) {
            List<ItemStack> drops = new ArrayList<>();
            restored.port.addPartDrop(drops, wrenched);
            Assertions.assertEquals(1, drops.size());
            ItemStack dropped = drops.get(0);
            Assertions.assertEquals(enchantments, EnchantmentHelper.getEnchantments(dropped));
            Assertions.assertEquals((original.hasCustomHoverName() ? original.getHoverName() : null), (dropped.hasCustomHoverName() ? dropped.getHoverName() : null));
            Fixture placedAgain = new Fixture();
            placedAgain.port.importSettings(SettingsFrom.DISMANTLE_ITEM, dropped.getOrCreateTag(), null);
            Assertions.assertEquals(enchantments, EnchantmentHelper.deserializeEnchantments(BreakPortEnchantmentsTest.export(placedAgain.port, SettingsFrom.DISMANTLE_ITEM).getList("Enchantments", 10)));
        }
    }

    @Test
    void memoryCardsDoNotExportOrReplaceEnchantments() {
        Fixture fixture = new Fixture();
        Map<Enchantment, Integer> silk = BreakPortEnchantmentsTest.enchantments(Enchantments.SILK_TOUCH, 1);
        fixture.port.importSettings(SettingsFrom.DISMANTLE_ITEM,
                BreakPortEnchantmentsTest.enchantmentTag(silk), null);
        Assertions.assertNull(BreakPortEnchantmentsTest.export(fixture.port, SettingsFrom.MEMORY_CARD).get("Enchantments"));
        fixture.port.importSettings(SettingsFrom.MEMORY_CARD, BreakPortEnchantmentsTest.enchantmentTag(BreakPortEnchantmentsTest.enchantments(Enchantments.BLOCK_FORTUNE, 3)), null);
        Assertions.assertEquals(silk, EnchantmentHelper.deserializeEnchantments(
                BreakPortEnchantmentsTest.export(fixture.port, SettingsFrom.DISMANTLE_ITEM).getList("Enchantments", 10)));
    }

    @Test
    void changingEnchantmentsRebuildsOnlyTheCachedStrategies() {
        Fixture fixture = new Fixture();
        List<PickupStrategy> before = fixture.port.strategies();
        Assertions.assertSame(before, fixture.port.strategies());
        Assertions.assertTrue(before.stream().anyMatch(Pp2mpBlockPickupStrategy.class::isInstance));
        fixture.port.importSettings(SettingsFrom.DISMANTLE_ITEM, BreakPortEnchantmentsTest.enchantmentTag(BreakPortEnchantmentsTest.enchantments(Enchantments.BLOCK_FORTUNE, 3)), null);
        Assertions.assertNotSame(before, fixture.port.strategies());
    }

    @Test
    void pickupToggleRoutesTheSameStrategyWithoutReturningDropsWhenDisabled() {
        Fixture fixture = new Fixture();
        PickupStrategy strategy = Mockito.mock(PickupStrategy.class);
        Mockito.when(strategy.tryPickup(Mockito.any(), Mockito.any())).thenAnswer(invocation -> {
            PickupSink sink = invocation.getArgument(1);
            long simulated = sink.insert(AEItemKey.of(Items.STONE), 2, Actionable.SIMULATE);
            long actual = sink.insert(AEItemKey.of(Items.STONE), 2, Actionable.MODULATE);
            Assertions.assertEquals(2, simulated);
            Assertions.assertEquals(fixture.port.expectedPickup ? 2 : 0, actual);
            return PickupStrategy.Result.PICKED_UP;
        });
        fixture.port.testStrategies = List.of(strategy);
        Assertions.assertTrue(fixture.port.breakAdjacentBlock(false));
        Assertions.assertEquals(0, fixture.port.returned);
        fixture.port.expectedPickup = true;
        Assertions.assertTrue(fixture.port.breakAdjacentBlock(true));
        Assertions.assertEquals(2, fixture.port.returned);
        Mockito.verify(fixture.level, Mockito.never()).destroyBlock(Mockito.any(), Mockito.anyBoolean());
        Assertions.assertFalse(fixture.port.collectProducts(64));
    }

    private static final class Fixture {
        private final ServerLevel level = Mockito.mock(ServerLevel.class);
        private final TestPort port = new TestPort();

        private Fixture() {
            ChestBlockEntity host = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            host.setLevel(this.level);
            this.port.setPartHostInfo(Direction.NORTH, Mockito.mock(IPartHost.class), host);
            Mockito.when(this.level.hasChunkAt(BlockPos.ZERO.north())).thenReturn(true);
            Mockito.when(this.level.getBlockState(BlockPos.ZERO.north())).thenReturn(Blocks.STONE.defaultBlockState());
        }
    }

    private static final class TestPort extends Pp2mpUnitBreakPortPart {
        private final Pp2mpUnitManagerPart manager = Mockito.mock(Pp2mpUnitManagerPart.class);
        private final IGrid testGrid = Mockito.mock(IGrid.class);
        private List<PickupStrategy> testStrategies;
        private boolean expectedPickup;
        private long returned;

        private TestPort() {
            super(ItemRegistry.PP2MP_UNIT_PORT_BREAK.get());
            Pp2mpUnitManagerLogic logic = Mockito.mock(
                    Pp2mpUnitManagerLogic.class, Mockito.withSettings().mockMaker(MockMakers.INLINE));
            Mockito.when(this.manager.getLogic()).thenReturn(logic);
            Mockito.when(logic.isTaskOperational()).thenReturn(true);
        }

        private List<PickupStrategy> strategies() {
            return this.getPickupStrategies(Objects.requireNonNull(this.adjacentTarget.resolve()));
        }

        @Override
        public IGrid grid() {
            return this.testGrid;
        }

        @Override
        protected Pp2mpUnitManagerPart findManager() {
            return this.manager;
        }

        @Override
        public boolean isBoundTo(Pp2mpUnitManagerPart candidate) {
            return candidate == this.manager;
        }

        @Override
        protected List<PickupStrategy> getPickupStrategies(Pp2mpAdjacentTarget.Target target) {
            return this.testStrategies == null ? super.getPickupStrategies(target) : this.testStrategies;
        }

        @Override
        protected long insertCollected(AEKey key, long amount, Actionable mode) {
            if (mode == Actionable.MODULATE) {
                this.returned += amount;
            }
            return amount;
        }
    }
}
