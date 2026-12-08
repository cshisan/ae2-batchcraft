package org.ae2bc.client.screen;

import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.util.AEColor;
import appeng.api.util.DimensionalBlockPos;
import appeng.client.gui.implementations.PriorityScreen;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.StyleManager;
import appeng.core.definitions.AEParts;
import appeng.menu.implementations.PriorityMenu;
import appeng.parts.AEBasePart;
import appeng.parts.storagebus.StorageBusPart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.ae2bc.client.screen.component.TaskResetConfirmation;
import org.ae2bc.client.screen.page.*;
import org.ae2bc.client.screen.page.adapter.InputPageAttrAdapter;
import org.ae2bc.client.screen.page.adapter.OutputPageAttrAdapter;
import org.ae2bc.client.screen.page.adapter.UnitPageAttrAdapter;
import org.ae2bc.core.screen.Route;
import org.ae2bc.part.general.provider_filter.Pp2mpProviderFilterMenu;
import org.ae2bc.part.input.Pp2mpInputMenu;
import org.ae2bc.part.input.Pp2mpInputPart;
import org.ae2bc.part.output.Pp2mpOutputMenu;
import org.ae2bc.part.output.Pp2mpOutputPart;
import org.ae2bc.part.resource_intake.Pp2mpResourceIntakeMenu;
import org.ae2bc.part.resource_intake.Pp2mpResourceIntakePart;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerMenu;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerPart;
import org.ae2bc.part.unit.port.base.Pp2mpUnitInputTypePortMenu;
import org.ae2bc.part.unit.port.base.Pp2mpUnitOutputTypePortMenu;
import org.ae2bc.part.unit.port.part.Pp2mpUnitExtractPortPart;
import org.ae2bc.part.unit.port.part.Pp2mpUnitTransferPortPart;
import org.ae2bc.registry.ItemRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class PartScreenCompatibilityTest {
    private static void renderRoutes(Pp2mpPagedScreen<?> screen, String name, Minecraft client, Route... routes) {
        LocalPlayer previousPlayer = client.player;
        try {
            client.player = ScreenCompatibilityTest.createClientPlayer();
            ScreenCompatibilityTest.render(screen, client, name + "-initial");
            for (Route route : routes) {
                screen.switchRoute(route);
                ScreenCompatibilityTest.render(screen, client, name + "-" + route.name());
            }
        } finally {
            client.player = previousPlayer;
        }
    }

    @Test
    void ordinaryAe2ScreenKeepsItsOriginalStyleAndTextures() {
        Fixture fixture = new Fixture();
        StorageBusPart host = fixture.attach(AEParts.STORAGE_BUS.asItem().createPart());
        PriorityScreen screen = new PriorityScreen(new PriorityMenu(9, fixture.inventory, host), fixture.inventory,
                Component.literal("AE2 Priority"), StyleManager.loadStyleDoc("/screens/priority.json"));
        Assertions.assertEquals(0xFF404040, screen.getStyle().getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        ScreenCompatibilityTest.render(screen, fixture.client, "native-ae2-priority", false);
    }

    @Test
    void partAndPriorityScreensRenderWithModernStyles() {
        Fixture fixture = new Fixture();
        Pp2mpResourceIntakePart intake = fixture.attach(new Pp2mpResourceIntakePart(ItemRegistry.PP2MP_RESOURCE_INTAKE.get()));
        ScreenCompatibilityTest.render(new Pp2mpResourceIntakeScreen(new Pp2mpResourceIntakeMenu(1, fixture.inventory, intake),
                fixture.inventory, intake.getName(), StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_resource_intake.json")), fixture.client);

        Pp2mpUnitTransferPortPart output = fixture.attach(new Pp2mpUnitTransferPortPart(ItemRegistry.PP2MP_UNIT_PORT_TRANSFER.get()));
        ScreenCompatibilityTest.render(new Pp2mpUnitOutputTypeScreen(new Pp2mpUnitOutputTypePortMenu(
                Pp2mpUnitOutputTypePortMenu.TYPE, 2, fixture.inventory, output), fixture.inventory,
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_unit_port_output_type.json")), fixture.client);
        Pp2mpUnitExtractPortPart input = fixture.attach(new Pp2mpUnitExtractPortPart(ItemRegistry.PP2MP_UNIT_PORT_EXTRACT.get()));
        ScreenCompatibilityTest.render(new Pp2mpUnitInputTypeScreen(new Pp2mpUnitInputTypePortMenu(
                Pp2mpUnitInputTypePortMenu.TYPE, 3, fixture.inventory, input), fixture.inventory,
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_unit_port_input_type.json")), fixture.client);

        Pp2mpProviderFilterMenu filterMenu = new Pp2mpProviderFilterMenu(4, fixture.inventory, intake);
        Pp2mpProviderFilterScreen filter = new Pp2mpProviderFilterScreen(filterMenu, fixture.inventory, intake.getName(),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_provider_filter.json"));
        ScreenCompatibilityTest.render(filter, fixture.client);
        ScreenCompatibilityTest.render(new Pp2mpProviderAmountScreen(filter,
                new GenericStack(AEItemKey.of(Items.IRON_INGOT), 64), 0), fixture.client);

        PriorityScreen priority = new PriorityScreen(new PriorityMenu(5, fixture.inventory, output), fixture.inventory,
                Component.literal("Priority"), StyleManager.loadStyleDoc("/screens/priority.json"));
        Assertions.assertEquals(0xFF413F54, priority.getStyle().getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        ScreenCompatibilityTest.render(priority, fixture.client);
    }

    @Test
    void everyPagedMenuRouteRenders() {
        Fixture fixture = new Fixture();
        Pp2mpInputPart input = fixture.attach(new Pp2mpInputPart(ItemRegistry.PP2MP_INPUT.get()));
        Pp2mpInputMenu inputMenu = new Pp2mpInputMenu(6, fixture.inventory, input);
        InputPageAttrAdapter inputAdapter = new InputPageAttrAdapter(inputMenu);
        Pp2mpPagedScreen<Pp2mpInputMenu> inputScreen = new Pp2mpPagedScreen<>(inputMenu, fixture.inventory, input.getName(),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_input.json"),
                new Pp2mpGeneralPage(null, inputAdapter), new Pp2mpOutputPage(null, inputAdapter),
                new Pp2mpUnitPage(inputAdapter, null), new Pp2mpUnitBreakPage(inputAdapter, null),
                new Pp2mpUnitRedstonePage(inputAdapter, null));
        PartScreenCompatibilityTest.renderRoutes(inputScreen, "input", fixture.client,
                Route.GENERAL, Route.OUTPUT, Route.UNIT, Route.UNIT_BREAK, Route.UNIT_REDSTONE);
        Screen previous = fixture.client.screen;
        LocalPlayer previousPlayer = fixture.client.player;
        try {
            fixture.client.player = ScreenCompatibilityTest.createClientPlayer();
            TaskResetConfirmation.open(inputScreen, Component.literal("Reset task state?"), () -> {
            });
            ScreenCompatibilityTest.render(fixture.client.screen, fixture.client);
        } finally {
            fixture.client.screen = previous;
            fixture.client.player = previousPlayer;
        }

        Pp2mpOutputPart output = fixture.attach(new Pp2mpOutputPart(ItemRegistry.PP2MP_OUTPUT.get()));
        Pp2mpOutputMenu outputMenu = new Pp2mpOutputMenu(7, fixture.inventory, output);
        OutputPageAttrAdapter outputAdapter = new OutputPageAttrAdapter(outputMenu);
        Pp2mpPagedScreen<Pp2mpOutputMenu> outputScreen = new Pp2mpPagedScreen<>(outputMenu, fixture.inventory, output.getName(),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_output.json"),
                new Pp2mpGeneralPage(outputAdapter, outputAdapter), new Pp2mpOutputPage(outputAdapter, outputAdapter),
                new Pp2mpResourceIntakePage(outputMenu::openProviderFilter));
        PartScreenCompatibilityTest.renderRoutes(outputScreen, "output", fixture.client,
                Route.GENERAL, Route.OUTPUT, Route.RESOURCE_INTAKE);

        Pp2mpUnitManagerPart manager = fixture.attach(new Pp2mpUnitManagerPart(ItemRegistry.PP2MP_UNIT_MANAGERS.get(AEColor.TRANSPARENT).get()));
        Pp2mpUnitManagerMenu managerMenu = new Pp2mpUnitManagerMenu(8, fixture.inventory, manager);
        UnitPageAttrAdapter managerAdapter = new UnitPageAttrAdapter(managerMenu);
        Pp2mpPagedScreen<Pp2mpUnitManagerMenu> managerScreen = new Pp2mpPagedScreen<>(managerMenu, fixture.inventory, manager.getName(),
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_unit.json"),
                new Pp2mpGeneralPage(managerAdapter, managerAdapter), new Pp2mpUnitPage(managerAdapter, managerAdapter),
                new Pp2mpUnitBreakPage(managerAdapter, managerAdapter), new Pp2mpUnitRedstonePage(managerAdapter, managerAdapter),
                new Pp2mpResourceIntakePage(managerMenu::openProviderFilter));
        PartScreenCompatibilityTest.renderRoutes(managerScreen, "manager", fixture.client,
                Route.GENERAL, Route.UNIT, Route.UNIT_BREAK, Route.UNIT_REDSTONE, Route.RESOURCE_INTAKE);
    }

    private static final class Fixture {
        private final Minecraft client = Minecraft.getInstance();
        private final ClientLevel level = Mockito.mock(ClientLevel.class);
        private final Player player = Mockito.mock(Player.class);
        private final Inventory inventory = new Inventory(this.player);

        private Fixture() {
            Mockito.when(this.level.isClientSide()).thenReturn(true);
            Mockito.when(this.level.dimension()).thenReturn(Level.OVERWORLD);
            Mockito.when(this.level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
            Mockito.when(this.player.level()).thenReturn(this.level);
            Mockito.when(this.player.getCommandSenderWorld()).thenReturn(this.level);
            Mockito.when(this.player.getDirection()).thenReturn(Direction.NORTH);
            Mockito.when(this.player.getInventory()).thenReturn(this.inventory);
            Mockito.when(this.player.getAbilities()).thenReturn(new Abilities());
        }

        private <T extends AEBasePart> T attach(T part) {
            IPartHost host = Mockito.mock(IPartHost.class);
            ChestBlockEntity entity = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            entity.setLevel(this.level);
            part.setPartHostInfo(Direction.NORTH, host, entity);
            Mockito.when(host.getLocation()).thenReturn(new DimensionalBlockPos(this.level, BlockPos.ZERO));
            Mockito.when(host.isInWorld()).thenReturn(true);
            Mockito.when(host.getPart(Direction.NORTH)).thenReturn(part);
            return part;
        }
    }
}
