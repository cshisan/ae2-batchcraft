package org.ae2bc.placer;

import appeng.api.config.Actionable;
import appeng.api.implementations.items.IMemoryCard;
import appeng.api.networking.IGrid;
import appeng.api.parts.IPartHost;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.helpers.IPriorityHost;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.me.service.P2PService;
import appeng.parts.AEBasePart;
import appeng.parts.p2p.ItemP2PTunnelPart;
import appeng.parts.p2p.MEP2PTunnelPart;
import appeng.util.SettingsFrom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import org.ae2bc.part.general.Pp2mpGridService;
import org.ae2bc.part.input.Pp2mpInputPart;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerPart;
import org.ae2bc.part.unit.port.part.Pp2mpUnitTransferPortPart;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.component.Pp2mpUnitManagerRegistry;
import org.ae2bc.test.MenuTestSupport;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;
import java.util.UUID;

class ComponentPlacerMemoryCardTest {
    private static Fixture savedSettings() {
        Fixture fixture = new Fixture();
        fixture.stack.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 1234);
        fixture.stack.getOrCreateTagElement("Data").putString("p2pType", BuiltInRegistries.ITEM.getKey(AEParts.ITEM_P2P_TUNNEL.asItem()).toString());
        fixture.stack.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 5678);
        ComponentPlacerMemoryCardTest.colors(fixture.stack, new AEColor[]{
                AEColor.WHITE, AEColor.WHITE, AEColor.RED, AEColor.RED,
                AEColor.BLUE, AEColor.BLUE, AEColor.GREEN, AEColor.GREEN});
        fixture.item.injectAEPower(fixture.stack, 100, Actionable.MODULATE);
        return fixture;
    }

    private static CompoundTag settings(@Nullable Item type, short frequency) {
        CompoundTag data = new CompoundTag();
        if (type != null) {
            data.putString("p2pType", BuiltInRegistries.ITEM.getKey(type).toString());
        }
        if (frequency != 0) {
            data.putShort("p2pFreq", frequency);
        }
        return data;
    }

    private static @Nullable Item type(ItemStack stack) {
        ResourceLocation id = ResourceLocation.tryParse(stack.getOrCreateTagElement("Data").getString("p2pType"));
        return id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
    }

    private static void colors(ItemStack stack, AEColor[] colors) {
        int[] ordinals = new int[colors.length];
        for (int index = 0; index < colors.length; index++) {
            ordinals[index] = colors[index].ordinal();
        }
        stack.getOrCreateTagElement("Data").putIntArray(IMemoryCard.NBT_COLOR_CODE, ordinals);
    }

    @Test
    void readingAndClearingAbsentCardSettingsNeverChangesTheStack() {
        ItemStack stack = new ItemStack(ItemRegistry.COMPONENT_PLACER.get());
        ItemStack before = stack.copy();
        Assertions.assertEquals(0, ComponentPlacerData.frequency(stack));
        Assertions.assertEquals(0, ComponentPlacerData.unitId(stack));
        ComponentPlacerData.clearFrequency(stack);
        ComponentPlacerData.clearUnitId(stack);
        Assertions.assertTrue(ItemStack.matches(before, stack));
    }

    @Test
    void frequencyModeLeavesNativeBlockInteractionAndRestrictionsIntact() {
        Fixture fixture = new Fixture();
        ComponentPlacerData.frequencyMode(fixture.stack, true);
        Assertions.assertInstanceOf(IMemoryCard.class, fixture.stack.getItem());
        for (boolean shift : List.of(false, true)) {
            fixture.shift(shift);
            PlayerInteractEvent.RightClickBlock event = fixture.event(InteractionHand.MAIN_HAND);
            ComponentPlacerItem.onRightClickBlock(event);
            Assertions.assertFalse(event.isCanceled());
            Assertions.assertEquals(Event.Result.DEFAULT, event.getUseBlock());
            Assertions.assertTrue(fixture.item.doesSneakBypassUse(
                    fixture.stack, fixture.level, BlockPos.ZERO, fixture.player));
            Assertions.assertNull(ComponentPlacerData.selection(fixture.stack));
        }
        PlayerInteractEvent.RightClickBlock denied = fixture.event(InteractionHand.MAIN_HAND);
        denied.setUseBlock(Event.Result.DENY);
        ComponentPlacerItem.onRightClickBlock(denied);
        Assertions.assertEquals(Event.Result.DENY, denied.getUseBlock());
    }

    @Test
    void placementModeStillSelectsWithEitherHandAndConsumesTheInteraction() {
        for (InteractionHand hand : InteractionHand.values()) {
            Fixture fixture = new Fixture();
            ComponentPlacerData.pose(fixture.stack, ComponentPlacerPose.DEFAULT
                    .withDirection(Direction.NORTH).withOffsets(2, 3, 4));
            fixture.hold(hand);
            fixture.shift(true);
            PlayerInteractEvent.RightClickBlock event = fixture.event(InteractionHand.MAIN_HAND);
            ComponentPlacerItem.onRightClickBlock(event);
            Assertions.assertTrue(event.isCanceled());
            Assertions.assertEquals(InteractionResult.CONSUME, event.getCancellationResult());
            ComponentPlacerSelection selection = ComponentPlacerData.selection(fixture.stack);
            Assertions.assertNotNull(selection);
            Assertions.assertEquals(BlockPos.ZERO, selection.first());
            ComponentPlacerPose pose = ComponentPlacerData.pose(fixture.stack);
            Assertions.assertEquals(ComponentPlacerPose.DEFAULT.pos(), pose.pos());
            Assertions.assertEquals(Direction.NORTH, pose.direction());
            fixture.shift(false);
            ComponentPlacerItem.onRightClickBlock(fixture.event(InteractionHand.MAIN_HAND));
            ComponentPlacerSelection completed = ComponentPlacerData.selection(fixture.stack);
            Assertions.assertNotNull(completed);
            Assertions.assertEquals(List.of(BlockPos.ZERO), completed.positions(pose));
            Assertions.assertFalse(fixture.item.doesSneakBypassUse(
                    fixture.stack, fixture.level, BlockPos.ZERO, fixture.player));
        }
    }

    @Test
    void vanillaP2pSavesAndLoadsFrequencyAndOutputRole() {
        Fixture fixture = new Fixture();
        ComponentPlacerData.frequencyMode(fixture.stack, true);
        ItemP2PTunnelPart source = AEParts.ITEM_P2P_TUNNEL.asItem().createPart();
        fixture.install(source);
        source.setFrequency((short) 1234);
        fixture.shift(true);
        Assertions.assertTrue(fixture.activate(source, fixture.stack));
        Assertions.assertEquals((short) 1234, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertSame(AEParts.ITEM_P2P_TUNNEL.asItem(), ComponentPlacerMemoryCardTest.type(fixture.stack));
        Assertions.assertFalse(source.isOutput());

        ItemP2PTunnelPart target = AEParts.ITEM_P2P_TUNNEL.asItem().createPart();
        fixture.install(target);
        fixture.shift(false);
        Assertions.assertTrue(fixture.activate(target, fixture.stack));
        Assertions.assertEquals((short) 1234, target.getFrequency());
        Assertions.assertTrue(target.isOutput());
        fixture.activate(source, fixture.stack);
        Assertions.assertFalse(source.isOutput(), "加载自身频率不能把输入端变成输出端");
    }

    @Test
    void vanillaP2pCanReplaceTheTargetTunnelType() {
        Fixture fixture = new Fixture();
        fixture.stack.getOrCreateTagElement("Data").putString("p2pType", BuiltInRegistries.ITEM.getKey(AEParts.ITEM_P2P_TUNNEL.asItem()).toString());
        fixture.stack.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 2345);
        MEP2PTunnelPart target = AEParts.ME_P2P_TUNNEL.asItem().createPart();
        IPartHost host = fixture.install(target);
        ItemP2PTunnelPart replacement = AEParts.ITEM_P2P_TUNNEL.asItem().createPart();
        fixture.install(replacement);
        Mockito.when(host.replacePart(
                        AEParts.ITEM_P2P_TUNNEL.asItem(), Direction.NORTH, fixture.player, InteractionHand.MAIN_HAND))
                .thenReturn(replacement);
        Assertions.assertTrue(fixture.activate(target, fixture.stack));
        Mockito.verify(host).replacePart(
                AEParts.ITEM_P2P_TUNNEL.asItem(), Direction.NORTH, fixture.player, InteractionHand.MAIN_HAND);
        Assertions.assertEquals((short) 2345, replacement.getFrequency());
        Assertions.assertTrue(replacement.isOutput());
    }

    @Test
    void genericMemoryCardSettingsReplacePreviousFrequencyAndUnitId() {
        Fixture fixture = new Fixture();
        fixture.stack.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 1234);
        fixture.stack.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 5678);
        AEBasePart source = AEParts.STORAGE_BUS.asItem().createPart();
        fixture.install(source);
        IPriorityHost sourcePriority = Assertions.assertInstanceOf(IPriorityHost.class, source);
        sourcePriority.setPriority(42);
        fixture.shift(true);
        Assertions.assertTrue(fixture.activate(source, fixture.stack));
        Assertions.assertEquals(0, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertEquals(0, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertEquals(42, fixture.stack.getOrCreateTagElement("Data").getInt("priority"));

        AEBasePart target = AEParts.STORAGE_BUS.asItem().createPart();
        fixture.install(target);
        fixture.shift(false);
        Assertions.assertTrue(fixture.activate(target, fixture.stack));
        Assertions.assertEquals(42, Assertions.assertInstanceOf(IPriorityHost.class, target).getPriority());
    }

    @Test
    void managerExportsUnitIdThroughTheExistingMemoryCardHandler() {
        Fixture fixture = new Fixture();
        Pp2mpUnitManagerPart manager = fixture.manager(AEColor.WHITE, (short) 1234, (short) 5678);
        CompoundTag settings = new CompoundTag();
        manager.exportSettings(SettingsFrom.MEMORY_CARD, settings);
        Assertions.assertEquals((short) 1234, settings.getShort("p2pFreq"));
        Assertions.assertEquals((short) 5678, settings.getShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID));
        Assertions.assertSame(manager.getPartItem().asItem(), BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(settings.getString("p2pType"))));
        CompoundTag dismantled = new CompoundTag();
        manager.exportSettings(SettingsFrom.DISMANTLE_ITEM, dismantled);
        Assertions.assertFalse(dismantled.contains("p2pType"));
        Assertions.assertFalse(dismantled.contains(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID));
        fixture.shift(true);
        Assertions.assertTrue(fixture.activate(manager, fixture.stack));
        Assertions.assertEquals((short) 1234, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertEquals((short) 5678, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertEquals((short) 5678, ComponentPlacerData.createDataModel(fixture.stack, false).unitId());
        Assertions.assertSame(manager.getPartItem().asItem(), ComponentPlacerMemoryCardTest.type(fixture.stack));
        Assertions.assertEquals(manager.getPartItem().asItem().getDescriptionId(),
                fixture.item.getSettingsName(fixture.stack));
    }

    @Test
    void managerLoadsAcrossColorsAndPreservesItsOwnUnitIdWithEitherCard() {
        Fixture fixture = new Fixture();
        Pp2mpUnitManagerPart source = fixture.manager(AEColor.WHITE, (short) 1234, (short) 5678);
        for (ItemStack card : List.of(fixture.stack, AEItems.MEMORY_CARD.stack())) {
            Pp2mpUnitManagerPart target = fixture.manager(AEColor.RED, (short) 4321, (short) 8765);
            fixture.shift(true);
            Assertions.assertTrue(fixture.activate(source, card));
            fixture.shift(false);
            Assertions.assertTrue(fixture.activate(target, card));
            Assertions.assertEquals((short) 1234, target.getFrequency());
            Assertions.assertEquals((short) 8765, target.getUnitId());
            Assertions.assertSame(ItemRegistry.PP2MP_UNIT_MANAGERS.get(AEColor.RED).get(), target.getPartItem());
        }
    }

    @Test
    void managerLoadsInputFrequencyButRejectsChangesWhileWorking() {
        Fixture fixture = new Fixture();
        Pp2mpInputPart input = Mockito.spy(ItemRegistry.PP2MP_INPUT.get().createPart());
        fixture.install(input);
        IGrid grid = Mockito.mock(IGrid.class);
        Mockito.when(grid.getService(P2PService.class)).thenReturn(Mockito.mock(P2PService.class));
        Mockito.doReturn(grid).when(input).grid();
        input.setFrequency((short) 1234);
        for (ItemStack card : List.of(fixture.stack, AEItems.MEMORY_CARD.stack())) {
            Pp2mpUnitManagerPart manager = fixture.manager(AEColor.WHITE, (short) 4321, (short) 5678);
            fixture.shift(true);
            Assertions.assertTrue(fixture.activate(input, card));
            Assertions.assertSame(ItemRegistry.PP2MP_INPUT.get(), ComponentPlacerMemoryCardTest.type(card));
            Assertions.assertEquals((short) 1234, card.getOrCreateTagElement("Data").getShort("p2pFreq"));
            fixture.shift(false);
            manager.getData().begin(Map.of(), null, UUID.randomUUID(), null);
            Assertions.assertTrue(fixture.activate(manager, card));
            Assertions.assertEquals((short) 4321, manager.getFrequency());
            Assertions.assertEquals((short) 5678, manager.getUnitId());
            manager.getData().getTasks().clear();
            manager.getData().afterCompletion();
            Assertions.assertTrue(fixture.activate(manager, card));
            Assertions.assertEquals((short) 1234, manager.getFrequency());
            Assertions.assertEquals((short) 5678, manager.getUnitId());
        }
        Mockito.verify(fixture.player, Mockito.times(2)).displayClientMessage(
                Component.translatable("message.ae2_batchcraft.load_frequency.working"), true);
    }

    @Test
    void managerRejectsIncompleteOrUnrelatedCards() {
        Fixture fixture = new Fixture();
        Pp2mpUnitManagerPart manager = fixture.manager(AEColor.WHITE, (short) 4321, (short) 5678);
        for (CompoundTag settings : List.of(new CompoundTag(),
                ComponentPlacerMemoryCardTest.settings(null, (short) 1234),
                ComponentPlacerMemoryCardTest.settings(ItemRegistry.PP2MP_INPUT.get(), (short) 0),
                ComponentPlacerMemoryCardTest.settings(AEParts.ITEM_P2P_TUNNEL.asItem(), (short) 1234))) {
            ItemStack card = AEItems.MEMORY_CARD.stack();
            ((IMemoryCard) card.getItem()).setMemoryCardContents(card, "invalid", settings);
            Assertions.assertTrue(fixture.activate(manager, card));
            Assertions.assertEquals((short) 4321, manager.getFrequency());
            Assertions.assertEquals((short) 5678, manager.getUnitId());
        }
    }

    @Test
    void unboundManagerSaveClearsPreviousFrequencyAndOtherSettings() {
        Fixture fixture = ComponentPlacerMemoryCardTest.savedSettings();
        Pp2mpUnitManagerPart manager = fixture.manager(AEColor.WHITE, (short) 0, (short) 6789);
        fixture.stack.getOrCreateTagElement("Data").putInt("priority", 42);
        fixture.shift(true);
        Assertions.assertTrue(fixture.activate(manager, fixture.stack));
        Assertions.assertFalse(fixture.stack.getOrCreateTagElement("Data").contains("p2pFreq"));
        Assertions.assertFalse(fixture.stack.getOrCreateTagElement("Data").contains("priority"));
        Assertions.assertNull(fixture.stack.getOrCreateTagElement("Data").get(IMemoryCard.NBT_COLOR_CODE));
        Assertions.assertSame(manager.getPartItem().asItem(), ComponentPlacerMemoryCardTest.type(fixture.stack));
        Assertions.assertEquals((short) 6789, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertEquals(100, fixture.item.getAECurrentPower(fixture.stack));
    }

    @Test
    void managerCardsBindPortsWithoutAddingPortSaveBehavior() {
        Fixture fixture = new Fixture();
        Pp2mpUnitManagerPart manager = fixture.manager(AEColor.WHITE, (short) 1234, (short) 5678);
        IGrid grid = Mockito.mock(IGrid.class);
        Pp2mpGridService service = Mockito.mock(Pp2mpGridService.class);
        Mockito.when(grid.getService(Pp2mpGridService.class)).thenReturn(service);
        Mockito.when(service.findManager((short) 1234, (short) 5678)).thenReturn(manager);
        for (ItemStack card : List.of(fixture.stack, AEItems.MEMORY_CARD.stack())) {
            Pp2mpUnitTransferPortPart port = Mockito.spy(ItemRegistry.PP2MP_UNIT_PORT_TRANSFER.get().createPart());
            fixture.install(port);
            Mockito.doReturn(grid).when(port).grid();
            fixture.shift(true);
            Assertions.assertTrue(fixture.activate(manager, card));
            fixture.shift(false);
            Assertions.assertTrue(fixture.activate(port, card));
            Assertions.assertEquals((short) 1234, port.getFrequency());
            Assertions.assertEquals((short) 5678, port.getUnitId());
            ItemStack saved = card.copy();
            fixture.shift(true);
            Assertions.assertTrue(fixture.activate(port, card));
            Assertions.assertTrue(ItemStack.isSameItemSameTags(saved, card));
        }
        Mockito.verify(service, Mockito.times(2)).topologyChanged();
    }

    @Test
    void clearingSettingsPreservesTheToolsEnergyUpgradesLinkAndSelection() {
        Fixture fixture = new Fixture();
        ComponentPlacerData.frequencyMode(fixture.stack, true);
        fixture.item.injectAEPower(fixture.stack, 100, Actionable.MODULATE);
        fixture.item.getUpgrades(fixture.stack).setItemDirect(0, AEItems.CRAFTING_CARD.stack());
        GlobalPos link = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3));
        WirelessTerminalItem.LINKABLE_HANDLER.link(fixture.stack, link);
        ComponentPlacerSelection selection = ComponentPlacerSelection.start(
                Level.OVERWORLD.location(), new BlockPos(4, 5, 6));
        ComponentPlacerData.selection(fixture.stack, selection);
        ComponentPlacerPose pose = ComponentPlacerPose.DEFAULT.withOffsets(2, 3, 4);
        ComponentPlacerData.pose(fixture.stack, pose);
        fixture.stack.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 1234);
        fixture.stack.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 5678);
        fixture.shift(true);
        UseOnContext context = new UseOnContext(fixture.player, InteractionHand.MAIN_HAND, Fixture.HIT);
        Assertions.assertEquals(InteractionResult.CONSUME, fixture.item.useOn(context));
        Assertions.assertEquals(0, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertEquals(0, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertEquals(100, fixture.item.getAECurrentPower(fixture.stack));
        Assertions.assertEquals(1, fixture.item.getUpgrades(fixture.stack).getInstalledUpgrades(AEItems.CRAFTING_CARD));
        Assertions.assertEquals(link, fixture.item.getLinkedPosition(fixture.stack));
        Assertions.assertEquals(selection, ComponentPlacerData.selection(fixture.stack));
        Assertions.assertEquals(pose, ComponentPlacerData.pose(fixture.stack));
        Assertions.assertTrue(ComponentPlacerData.frequencyMode(fixture.stack));
    }

    @Test
    void legacyNumbersDoNotMasqueradeAsACompleteMemoryCard() {
        Fixture fixture = new Fixture();
        Assertions.assertEquals(0, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertEquals(0, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertNull(ComponentPlacerMemoryCardTest.type(fixture.stack));
    }

    @Test
    void menuClearsOnlyFrequencyAndRefreshesTheSnapshot() {
        Fixture fixture = ComponentPlacerMemoryCardTest.savedSettings();
        ComponentPlacerMenu menu = fixture.menu();
        MenuTestSupport.action(menu, "clearFrequency", null);
        menu.broadcastChanges();
        Assertions.assertEquals(0, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertFalse(fixture.stack.getOrCreateTagElement("Data").contains(IMemoryCard.NBT_COLOR_CODE));
        Assertions.assertEquals((short) 5678, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertSame(AEParts.ITEM_P2P_TUNNEL.asItem(), ComponentPlacerMemoryCardTest.type(fixture.stack));
        Assertions.assertEquals(0, menu.getModel().frequency());
        Assertions.assertEquals((short) 5678, menu.getModel().unitId());
        Assertions.assertEquals(100, fixture.item.getAECurrentPower(fixture.stack));
        MenuTestSupport.action(menu, "clearFrequency", null);
        Assertions.assertEquals((short) 5678, ComponentPlacerData.unitId(fixture.stack));
    }

    @Test
    void menuClearsOnlyUnitIdAndRefreshesTheSnapshot() {
        Fixture fixture = ComponentPlacerMemoryCardTest.savedSettings();
        ComponentPlacerMenu menu = fixture.menu();
        MenuTestSupport.action(menu, "clearUnitId", null);
        menu.broadcastChanges();
        Assertions.assertEquals(0, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertEquals((short) 1234, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertTrue(fixture.stack.getOrCreateTagElement("Data").contains(IMemoryCard.NBT_COLOR_CODE));
        Assertions.assertSame(AEParts.ITEM_P2P_TUNNEL.asItem(), ComponentPlacerMemoryCardTest.type(fixture.stack));
        Assertions.assertEquals((short) 1234, menu.getModel().frequency());
        Assertions.assertEquals(0, menu.getModel().unitId());
        Assertions.assertEquals(100, fixture.item.getAECurrentPower(fixture.stack));
        MenuTestSupport.action(menu, "clearUnitId", null);
        Assertions.assertEquals((short) 1234, ComponentPlacerData.frequency(fixture.stack));
    }

    @Test
    void menuLoadsOnlySelectedValueAndPreservesTheCardAndOtherToolSettings() {
        for (String action : List.of("loadFrequency", "loadUnitId")) {
            Fixture fixture = ComponentPlacerMemoryCardTest.savedSettings();
            Mockito.when(fixture.level.getServer()).thenReturn(Mockito.mock(MinecraftServer.class));
            fixture.stack.getOrCreateTagElement("Data").putInt("priority", 42);
            WirelessTerminalItem.LINKABLE_HANDLER.link(fixture.stack, GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3)));
            fixture.item.getUpgrades(fixture.stack).setItemDirect(0, AEItems.CRAFTING_CARD.stack());
            ComponentPlacerData.selection(fixture.stack,
                    ComponentPlacerSelection.start(Level.OVERWORLD.location(), new BlockPos(4, 5, 6)));
            ComponentPlacerData.pose(fixture.stack, ComponentPlacerPose.DEFAULT.withOffsets(2, 3, 4));
            ItemStack card = AEItems.MEMORY_CARD.stack();
            card.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 0xABCD);
            card.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 0xEF01);
            card.getOrCreateTagElement("Data").putString("p2pType", BuiltInRegistries.ITEM.getKey(ItemRegistry.PP2MP_INPUT.get()).toString());
            card.getOrCreateTagElement("Data").putInt("priority", 99);
            AEColor[] colors = new AEColor[]{
                    AEColor.BLACK, AEColor.BLACK, AEColor.RED, AEColor.GREEN,
                    AEColor.BLUE, AEColor.WHITE, AEColor.YELLOW, AEColor.ORANGE};
            ComponentPlacerMemoryCardTest.colors(card, colors);
            ItemStack originalCard = card.copy();
            ItemStack expected = fixture.stack.copy();
            if (action.equals("loadFrequency")) {
                expected.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 0xABCD);
                expected.getOrCreateTagElement("Data").putString("p2pType", BuiltInRegistries.ITEM.getKey(ItemRegistry.PP2MP_INPUT.get()).toString());
                ComponentPlacerMemoryCardTest.colors(expected, colors);
            } else {
                expected.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 0xEF01);
            }
            ComponentPlacerMenu menu = fixture.menu();
            menu.setCarried(card);

            MenuTestSupport.action(menu, action, null);
            menu.broadcastChanges();

            Assertions.assertTrue(ItemStack.isSameItemSameTags(expected, fixture.stack), action);
            Assertions.assertSame(card, menu.getCarried());
            Assertions.assertEquals(originalCard.getCount(), card.getCount());
            Assertions.assertTrue(ItemStack.isSameItemSameTags(originalCard, card));
            Assertions.assertEquals(ComponentPlacerData.frequency(expected), menu.getModel().frequency());
            Assertions.assertEquals(ComponentPlacerData.unitId(expected), menu.getModel().unitId());
        }
    }

    @Test
    void menuIgnoresNonCardsMissingValuesAndZeroValuesWithoutClearingSettings() {
        Fixture fixture = ComponentPlacerMemoryCardTest.savedSettings();
        ComponentPlacerMenu menu = fixture.menu();
        ItemStack original = fixture.stack.copy();
        ItemStack nonCard = new ItemStack(Items.STONE);
        nonCard.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 4321);
        nonCard.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 8765);
        ItemStack zeroCard = AEItems.MEMORY_CARD.stack();
        zeroCard.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 0);
        zeroCard.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 0);
        for (String action : List.of("loadFrequency", "loadUnitId")) {
            ItemStack otherValueCard = AEItems.MEMORY_CARD.stack();
            otherValueCard.getOrCreateTagElement("Data").putShort(action.equals("loadFrequency")
                    ? Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID
                    : "p2pFreq", (short) 9999);
            for (ItemStack card : List.of(ItemStack.EMPTY, nonCard, AEItems.MEMORY_CARD.stack(),
                    otherValueCard, zeroCard)) {
                ItemStack originalCard = card.copy();
                menu.setCarried(card);
                MenuTestSupport.action(menu, action, null);
                menu.broadcastChanges();
                Assertions.assertTrue(ItemStack.isSameItemSameTags(original, fixture.stack), action + " before=" + original.getTag() + " after=" + fixture.stack.getTag());
                Assertions.assertEquals((short) 1234, menu.getModel().frequency());
                Assertions.assertEquals((short) 5678, menu.getModel().unitId());
                Assertions.assertEquals(originalCard.getCount(), menu.getCarried().getCount());
                Assertions.assertTrue(ItemStack.isSameItemSameTags(originalCard, menu.getCarried()));
            }
        }
    }

    @Test
    void loadingFrequencyWithoutSourceMetadataRemovesStaleTypeAndColors() {
        Fixture fixture = ComponentPlacerMemoryCardTest.savedSettings();
        ComponentPlacerMenu menu = fixture.menu();
        ItemStack card = AEItems.MEMORY_CARD.stack();
        card.getOrCreateTagElement("Data").putShort("p2pFreq", (short) 4321);
        menu.setCarried(card);

        MenuTestSupport.action(menu, "loadFrequency", null);

        Assertions.assertEquals((short) 4321, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertEquals((short) 5678, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertNull(ComponentPlacerMemoryCardTest.type(fixture.stack));
        Assertions.assertNull(fixture.stack.getOrCreateTagElement("Data").get(IMemoryCard.NBT_COLOR_CODE));
    }

    @Test
    void menuLoadsUnitIdFromUnboundManagerCardWithoutChangingFrequency() {
        Fixture fixture = ComponentPlacerMemoryCardTest.savedSettings();
        ComponentPlacerMenu menu = fixture.menu();
        ItemStack card = AEItems.MEMORY_CARD.stack();
        card.getOrCreateTagElement("Data").putString("p2pType", BuiltInRegistries.ITEM.getKey(ItemRegistry.PP2MP_UNIT_MANAGERS.get(AEColor.WHITE).get()).toString());
        card.getOrCreateTagElement("Data").putShort(Pp2mpUnitManagerRegistry.EXPORTED_PP2MP_UNIT_ID, (short) 6789);
        menu.setCarried(card);

        MenuTestSupport.action(menu, "loadUnitId", null);

        Assertions.assertEquals((short) 6789, ComponentPlacerData.unitId(fixture.stack));
        Assertions.assertEquals((short) 1234, ComponentPlacerData.frequency(fixture.stack));
        Assertions.assertSame(AEParts.ITEM_P2P_TUNNEL.asItem(), ComponentPlacerMemoryCardTest.type(fixture.stack));
    }

    @Test
    void menuResetClearsOffsetsAndPreservesDirection() {
        Fixture fixture = new Fixture();
        ComponentPlacerData.pose(fixture.stack, ComponentPlacerPose.DEFAULT
                .withDirection(Direction.NORTH).withOffsets(2, 3, 4));
        ComponentPlacerMenu menu = fixture.menu();
        MenuTestSupport.action(menu, "resetOffsets", null);
        menu.broadcastChanges();
        Assertions.assertEquals(ComponentPlacerPose.DEFAULT.pos(), ComponentPlacerData.pose(fixture.stack).pos());
        Assertions.assertEquals(ComponentPlacerPose.DEFAULT.pos(), menu.getModel().pos1());
        Assertions.assertEquals(Direction.NORTH, menu.getDirection());
    }

    private static final class Fixture {
        private static final BlockHitResult HIT = new BlockHitResult(
                Vec3.ZERO, Direction.NORTH, BlockPos.ZERO, false);
        private final ComponentPlacerItem item = ItemRegistry.COMPONENT_PLACER.get();
        private final ItemStack stack = new ItemStack(this.item);
        private final ServerLevel level = Mockito.mock(ServerLevel.class);
        private final Player player = Mockito.mock(Player.class);

        private Fixture() {
            Mockito.when(this.level.dimension()).thenReturn(Level.OVERWORLD);
            Mockito.when(this.level.getBlockState(Mockito.any(BlockPos.class))).thenReturn(Blocks.AIR.defaultBlockState());
            Mockito.when(this.player.level()).thenReturn(this.level);
            Mockito.when(this.player.getCommandSenderWorld()).thenReturn(this.level);
            Mockito.when(this.player.getAbilities()).thenReturn(new Abilities());
            Mockito.when(this.player.getInventory()).thenReturn(new Inventory(this.player));
            this.hold(InteractionHand.MAIN_HAND);
        }

        private void hold(InteractionHand hand) {
            ItemStack main = hand == InteractionHand.MAIN_HAND ? this.stack : ItemStack.EMPTY;
            ItemStack off = hand == InteractionHand.OFF_HAND ? this.stack : ItemStack.EMPTY;
            Mockito.when(this.player.getMainHandItem()).thenReturn(main);
            Mockito.when(this.player.getOffhandItem()).thenReturn(off);
            Mockito.when(this.player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(main);
            Mockito.when(this.player.getItemInHand(InteractionHand.OFF_HAND)).thenReturn(off);
        }

        private void shift(boolean shift) {
            Mockito.when(this.player.isShiftKeyDown()).thenReturn(shift);
            Mockito.when(this.player.isSecondaryUseActive()).thenReturn(shift);
        }

        private PlayerInteractEvent.RightClickBlock event(InteractionHand hand) {
            return new PlayerInteractEvent.RightClickBlock(this.player, hand, BlockPos.ZERO, Fixture.HIT);
        }

        private ComponentPlacerMenu menu() {
            this.player.getInventory().setItem(0, this.stack);
            ComponentPlacerMenuHost host = new ComponentPlacerMenuHost(
                    this.player, 0, this.stack, (player, subMenu) -> {
            });
            return new ComponentPlacerMenu(1, this.player.getInventory(), host);
        }

        private Pp2mpUnitManagerPart manager(AEColor color, short frequency, short unitId) {
            Pp2mpUnitManagerPart manager = new Pp2mpUnitManagerPart(
                    ItemRegistry.PP2MP_UNIT_MANAGERS.get(color).get());
            this.install(manager);
            manager.applyPlacerAttr(frequency, unitId);
            return manager;
        }

        private boolean activate(AEBasePart part, ItemStack card) {
            this.player.getInventory().setItem(this.player.getInventory().selected, card);
            Mockito.when(this.player.getItemInHand(InteractionHand.MAIN_HAND)).thenReturn(card);
            return this.player.isSecondaryUseActive()
                    ? part.onShiftActivate(this.player, InteractionHand.MAIN_HAND, Vec3.ZERO)
                    : part.onActivate(this.player, InteractionHand.MAIN_HAND, Vec3.ZERO);
        }

        private IPartHost install(AEBasePart part) {
            IPartHost host = Mockito.mock(IPartHost.class);
            ChestBlockEntity blockEntity = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            blockEntity.setLevel(this.level);
            part.setPartHostInfo(Direction.NORTH, host, blockEntity);
            return host;
        }
    }
}
