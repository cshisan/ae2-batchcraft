package org.ae2bc;

import appeng.api.features.GridLinkables;
import appeng.api.networking.GridServices;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.upgrades.Upgrades;
import appeng.blockentity.AEBaseBlockEntity;
import appeng.capabilities.Capabilities;
import appeng.core.definitions.AEItems;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.locator.MenuLocators;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.ae2bc.client.Ae2bcClient;
import org.ae2bc.common.network.Ae2bcNetwork;
import org.ae2bc.core.ModConstants;
import org.ae2bc.fake_crafting_converter.FakeCraftingConverterBlockEntity;
import org.ae2bc.ioport.Ae2bcIoPortBlockEntity;
import org.ae2bc.part.general.Pp2mpGridService;
import org.ae2bc.part.input.Pp2mpInputModel;
import org.ae2bc.part.output.Pp2mpOutputModel;
import org.ae2bc.part.resource_intake.Pp2mpResourceIntakeModel;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerModel;
import org.ae2bc.part.unit.port.base.Pp2mpUnitPortPartModel;
import org.ae2bc.pattern.Pp2mpPatternMenuLocator;
import org.ae2bc.placer.ComponentPlacerItem;
import org.ae2bc.registry.BlockRegistry;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.registry.MenuRegistry;
import org.ae2bc.registry.RecipeRegistry;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

@Mod(Ae2bcMod.MOD_ID)
public final class Ae2bcMod {
    public static final String MOD_ID = ModConstants.MOD_ID;
    public static final Logger LOGGER = LogUtils.getLogger();

    public Ae2bcMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        DistExecutor.safeRunWhenOn(Dist.CLIENT, () -> Ae2bcClient::initialize);
        Ae2bcNetwork.register();
        GridServices.register(Pp2mpGridService.class, Pp2mpGridService.class);
        MenuLocators.register(Pp2mpPatternMenuLocator.class,
                Pp2mpPatternMenuLocator::write, Pp2mpPatternMenuLocator::read);

        ItemRegistry.register(bus);
        BlockRegistry.register(bus);
        MenuRegistry.register(bus);
        RecipeRegistry.register(bus);

        Pp2mpInputModel.register();
        Pp2mpOutputModel.register();
        Pp2mpResourceIntakeModel.register();
        Pp2mpUnitManagerModel.register();
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_TRANSFER);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_DROP);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_PLACE);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_PROVIDER);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_RETURN);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_EXTRACT);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_BREAK);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_COLLECT);
        Pp2mpUnitPortPartModel.register(Pp2mpUnitPortPartModel.MODEL_REDSTONE);


        bus.addListener(Ae2bcMod::registerUpgrades);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ComponentPlacerItem::onRightClickBlock);
        MinecraftForge.EVENT_BUS.addGenericListener(BlockEntity.class, Ae2bcMod::attachBlockCapabilities);

    }

    /* AE2 15 通过 Forge 能力发现网络方块，附加自定义方块的节点宿主。 */
    private static void attachBlockCapabilities(AttachCapabilitiesEvent<BlockEntity> event) {
        BlockEntity entity = event.getObject();
        if (!(entity instanceof Ae2bcIoPortBlockEntity || entity instanceof FakeCraftingConverterBlockEntity)
                || !(entity instanceof IInWorldGridNodeHost host)) {
            return;
        }
        LazyOptional<IInWorldGridNodeHost> gridHost = LazyOptional.of(() -> host);
        event.addCapability(new ResourceLocation(Ae2bcMod.MOD_ID, "grid_host"), new ICapabilityProvider() {
            @Override
            public <T> @NonNull LazyOptional<T> getCapability(@NonNull Capability<T> capability, @Nullable Direction side) {
                return Capabilities.IN_WORLD_GRID_NODE_HOST.orEmpty(capability, gridHost);
            }
        });
        event.addListener(gridHost::invalidate);
    }

    private static void registerUpgrades(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            AEBaseBlockEntity.registerBlockEntityItem(BlockRegistry.IO_PORT_ENTITY.get(), ItemRegistry.IO_PORT.get());
            Upgrades.add(AEItems.SPEED_CARD, ItemRegistry.IO_PORT.get(), 5);
            Upgrades.add(AEItems.REDSTONE_CARD, ItemRegistry.IO_PORT.get(), 1);
            Upgrades.add(AEItems.CRAFTING_CARD, ItemRegistry.COMPONENT_PLACER.get(), 1);
            Upgrades.add(AEItems.ENERGY_CARD, ItemRegistry.COMPONENT_PLACER.get(), 2);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_TRANSFER.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_DROP.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_PLACE.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_RETURN.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_EXTRACT.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_BREAK.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_COLLECT.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_UNIT_PORT_PROVIDER.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_OUTPUT.get(), 1);
            Upgrades.add(AEItems.INVERTER_CARD, ItemRegistry.PP2MP_RESOURCE_INTAKE.get(), 1);
            ItemRegistry.PP2MP_UNIT_MANAGERS.values().forEach(item -> Upgrades.add(
                    AEItems.INVERTER_CARD, item.get(), 1
            ));
            GridLinkables.register(ItemRegistry.COMPONENT_PLACER.get(), WirelessTerminalItem.LINKABLE_HANDLER);
        });
    }

}
