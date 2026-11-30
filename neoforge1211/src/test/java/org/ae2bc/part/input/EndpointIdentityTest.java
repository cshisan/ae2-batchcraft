package org.ae2bc.part.input;

import appeng.api.parts.IPartHost;
import appeng.api.util.AEColor;
import appeng.parts.AEBasePart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.ae2bc.part.task.Pp2mpTaskEndpoint;
import org.ae2bc.part.output.Pp2mpOutputPart;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerPart;
import org.ae2bc.registry.ItemRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

class EndpointIdentityTest {
    @Test
    void endpointIdentityDistinguishesDimensionSideAndEndpointKind() {
        Pp2mpOutputPart overworld = EndpointIdentityTest.output(Level.OVERWORLD, Direction.NORTH);
        Pp2mpOutputPart nether = EndpointIdentityTest.output(Level.NETHER, Direction.NORTH);
        Pp2mpOutputPart south = EndpointIdentityTest.output(Level.OVERWORLD, Direction.SOUTH);
        Pp2mpOutputPart reloaded = EndpointIdentityTest.output(Level.OVERWORLD, Direction.NORTH);
        Pp2mpUnitManagerPart manager = new Pp2mpUnitManagerPart(
                ItemRegistry.PP2MP_UNIT_MANAGERS.get(AEColor.WHITE).get());
        EndpointIdentityTest.install(manager, Level.OVERWORLD, Direction.NORTH);
        String id = overworld.getLogic().getEndpointId();
        Assertions.assertNotNull(id);
        Assertions.assertNotEquals(id, nether.getLogic().getEndpointId());
        Assertions.assertNotEquals(id, south.getLogic().getEndpointId());
        Assertions.assertNotEquals(id, manager.getLogic().getEndpointId());
        Assertions.assertEquals(id, reloaded.getLogic().getEndpointId());
        Assertions.assertSame(nether.getLogic(), Pp2mpInputLogic.findEndpoint(
                List.of(overworld.getLogic(), nether.getLogic()), nether.getLogic().getEndpointId()));
    }

    @Test
    void cachedIdentityTracksReinstallationAndNeverLeaksIntoAnUnloadedHost() {
        Pp2mpOutputPart part = EndpointIdentityTest.output(Level.OVERWORLD, Direction.NORTH);
        String original = part.getLogic().getEndpointId();
        Assertions.assertEquals("v2|output|minecraft:overworld|0|north", original);
        Assertions.assertSame(original, part.getLogic().getEndpointId());

        BlockPos position = new BlockPos(19, -4, 37);
        EndpointIdentityTest.install(part, Level.OVERWORLD, Direction.NORTH, position);
        Assertions.assertEquals("v2|output|minecraft:overworld|" + position.asLong() + "|north",
                part.getLogic().getEndpointId());
        EndpointIdentityTest.install(part, Level.NETHER, Direction.SOUTH, position);
        Assertions.assertEquals("v2|output|minecraft:the_nether|" + position.asLong() + "|south",
                part.getLogic().getEndpointId());

        part.setPartHostInfo(Direction.SOUTH, Mockito.mock(IPartHost.class),
                new ChestBlockEntity(position, Blocks.CHEST.defaultBlockState()));
        Assertions.assertNull(part.getLogic().getEndpointId());
        EndpointIdentityTest.install(part, Level.OVERWORLD, Direction.NORTH);
        Assertions.assertEquals(original, part.getLogic().getEndpointId());

        Pp2mpUnitManagerPart manager = new Pp2mpUnitManagerPart(
                ItemRegistry.PP2MP_UNIT_MANAGERS.get(AEColor.WHITE).get());
        EndpointIdentityTest.install(manager, Level.OVERWORLD, Direction.NORTH);
        String center = manager.getLogic().getEndpointId();
        EndpointIdentityTest.install(manager, Level.OVERWORLD, Direction.SOUTH);
        Assertions.assertSame(center, manager.getLogic().getEndpointId());
    }

    @Test
    void absentDuplicateAndOldIdentitiesNeverGuessADeliveryTarget() {
        Pp2mpTaskEndpoint first = EndpointIdentityTest.output(Level.OVERWORLD, Direction.NORTH).getLogic();
        Pp2mpTaskEndpoint duplicate = EndpointIdentityTest.output(Level.OVERWORLD, Direction.NORTH).getLogic();
        Assertions.assertNull(Pp2mpInputLogic.findEndpoint(List.of(first, duplicate), first.getEndpointId()));
        Assertions.assertNull(Pp2mpInputLogic.findEndpoint(List.of(), first.getEndpointId()));
        Assertions.assertNull(Pp2mpInputLogic.findEndpoint(List.of(first), null));
        Pp2mpTaskEndpoint old = Mockito.mock(Pp2mpTaskEndpoint.class);
        Mockito.when(old.getEndpointId()).thenReturn("output:0:north");
        Assertions.assertNull(Pp2mpInputLogic.findEndpoint(List.of(old), "output:0:north"));
        Assertions.assertNull(new Pp2mpOutputPart(ItemRegistry.PP2MP_OUTPUT.get()).getLogic().getEndpointId());
    }

    private static Pp2mpOutputPart output(ResourceKey<Level> dimension, Direction side) {
        Pp2mpOutputPart part = new Pp2mpOutputPart(ItemRegistry.PP2MP_OUTPUT.get());
        EndpointIdentityTest.install(part, dimension, side);
        return part;
    }

    private static void install(AEBasePart part, ResourceKey<Level> dimension, Direction side) {
        EndpointIdentityTest.install(part, dimension, side, BlockPos.ZERO);
    }

    private static void install(AEBasePart part, ResourceKey<Level> dimension, Direction side, BlockPos position) {
        ServerLevel level = Mockito.mock(ServerLevel.class);
        Mockito.when(level.dimension()).thenReturn(dimension);
        ChestBlockEntity host = new ChestBlockEntity(position, Blocks.CHEST.defaultBlockState());
        host.setLevel(level);
        part.setPartHostInfo(side, Mockito.mock(IPartHost.class), host);
    }
}
