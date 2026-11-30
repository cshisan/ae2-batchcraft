package org.ae2bc.part;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.core.settings.TickRates;
import appeng.me.service.TickManagerService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.ae2bc.core.dispatch.TaskAllocationMode;
import org.ae2bc.core.part.InputConfig;
import org.ae2bc.core.pattern.MaterialOutputMode;
import org.ae2bc.part.general.Pp2mpGridService;
import org.ae2bc.part.input.Pp2mpInputData;
import org.ae2bc.part.input.Pp2mpInputLogic;
import org.ae2bc.part.input.Pp2mpInputPart;
import org.ae2bc.part.input.Pp2mpInputTicker;
import org.ae2bc.part.task.Pp2mpTaskEndpoint;
import org.ae2bc.pattern.PatternTestSupport;
import org.ae2bc.pattern.MaterialOutputAttr;
import org.ae2bc.pattern.Pp2mpPatternDetails;
import org.ae2bc.pattern.Pp2mpPatternItem;
import org.ae2bc.pattern.Pp2mpTaskPlan;
import org.ae2bc.registry.component.ComponentRegistry;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

class BatchDispatchTest {
    private static final AEItemKey MATERIAL = AEItemKey.of(Items.STONE);

    @Test
    void singleWrappedFakePatternStillRequiresAConverter() {
        Fixture fixture = new Fixture(1, TaskAllocationMode.PRIORITY);
        fixture.accepting[0] = true;
        ItemStack encoded = Pp2mpPatternItem.encodePattern(
                PatternDetailsHelper.encodeProcessingPattern(
                        List.of(new GenericStack(MATERIAL, 1)),
                        List.of(new GenericStack(AEItemKey.of(Items.PAPER), 1))),
                MaterialOutputAttr.EMPTY.withMode(0, MaterialOutputMode.FAKE_CRAFTING_CONVERTER));
        encoded.set(ComponentRegistry.REAL_OUTPUT_MARKER, new GenericStack(AEItemKey.of(Items.DIAMOND), 1));
        IPatternDetails pattern = new Pp2mpPatternDetails(Objects.requireNonNull(AEItemKey.of(encoded)), null);
        KeyCounter[] inputs = {new KeyCounter()};
        inputs[0].add(MATERIAL, 1);
        Assertions.assertFalse(fixture.logic.pushPattern(new PatternTestSupport.ScaledPattern(pattern, 1), inputs));
        Mockito.verify(fixture.service).findFakeCraftingConverter((short) 1);
        Assertions.assertTrue(fixture.offers.isEmpty());
        Assertions.assertFalse(fixture.data.hasBatchTask());
        Assertions.assertEquals(1, inputs[0].get(MATERIAL));
    }

    @Test
    void allPoliciesContinueOnTheNextTickWithoutRescanningEarlierEndpoints() {
        for (TaskAllocationMode mode : TaskAllocationMode.values()) {
            for (int count : new int[]{96, 129}) {
                Fixture fixture = new Fixture(count, mode);
                fixture.start(1000);
                fixture.tick();
                Assertions.assertEquals(64, fixture.visits.size());
                int next = (fixture.visits.getLast() + 1) % count;
                fixture.accepting[next] = true;
                fixture.tick();
                Assertions.assertEquals(999, fixture.data.getBatchRemainingUnits());
                if (count > 128) {
                    fixture.tick();
                }
                Assertions.assertEquals(count, fixture.visits.size());
                Assertions.assertEquals(count, new HashSet<>(fixture.visits).size());
                Assertions.assertFalse(fixture.logic.dispatchBatchTask());
                Assertions.assertEquals(count, fixture.visits.size());
            }
        }
    }

    @Test
    void fullyBlockedRoundsKeepIncreasingBackoffDespiteUrgentContinuation() {
        Fixture fixture = new Fixture(129, TaskAllocationMode.PRIORITY);
        fixture.start(1000);
        for (int tick = 0; tick < 2000; tick++) {
            fixture.tick();
        }
        int rounds = fixture.scanTicks.size() / 129;
        Assertions.assertTrue(rounds > 10);
        long firstGap = fixture.scanTicks.get(129) - fixture.scanTicks.get(128);
        Assertions.assertTrue(firstGap >= TickRates.Interface.getMin());
        long previousGap = firstGap;
        for (int round = 1; round < rounds; round++) {
            int start = round * 129;
            long gap = fixture.scanTicks.get(start) - fixture.scanTicks.get(start - 1);
            Assertions.assertTrue(gap >= previousGap);
            Assertions.assertEquals(1, fixture.scanTicks.get(start + 64) - fixture.scanTicks.get(start));
            Assertions.assertEquals(1, fixture.scanTicks.get(start + 128) - fixture.scanTicks.get(start + 64));
            previousGap = gap;
        }
        Assertions.assertTrue(previousGap > firstGap + 10);
        Assertions.assertEquals(1000, fixture.data.getBatchRemainingUnits());
        Assertions.assertEquals(Map.of(MATERIAL, 1000L), fixture.logic.storedInputs());
    }

    @Test
    void progressInAnEarlierSliceKeepsTheNextRoundFast() {
        Fixture fixture = new Fixture(96, TaskAllocationMode.PRIORITY);
        fixture.start(1000);
        fixture.accepting[0] = true;
        fixture.tick();
        fixture.tick();
        fixture.tick();
        Assertions.assertEquals(160, fixture.visits.size());
        Assertions.assertEquals(998, fixture.data.getBatchRemainingUnits());
    }

    @Test
    void allocationModeAndTopologyChangesRestartTheScan() {
        Fixture fixture = new Fixture(96, TaskAllocationMode.PRIORITY);
        fixture.start(1000);
        fixture.tick();
        fixture.data.setRoundRobinCursor(90);
        fixture.data.update(InputConfig.builder(fixture.data.getConfig())
                .taskAllocationMode(TaskAllocationMode.ROUND_ROBIN).build());
        fixture.tick();
        Assertions.assertEquals(90, fixture.visits.get(64));
        fixture.endpoints = List.copyOf(fixture.endpoints.subList(0, 8));
        fixture.tick();
        Assertions.assertEquals(136, fixture.visits.size());
        Assertions.assertEquals(List.of(2, 3, 4, 5, 6, 7, 0, 1), fixture.visits.subList(128, 136));
    }

    @Test
    void newTaskAndReconnectDiscardTheOldPartialScan() {
        Fixture fixture = new Fixture(96, TaskAllocationMode.PRIORITY);
        fixture.start(1000);
        fixture.tick();
        fixture.data.clearBatchTask();
        fixture.start(1000);
        fixture.tick();
        Assertions.assertEquals(0, fixture.visits.get(64));
        Mockito.when(fixture.main.isActive()).thenReturn(false);
        fixture.tick();
        Assertions.assertEquals(128, fixture.visits.size());
        Mockito.when(fixture.main.isActive()).thenReturn(true);
        fixture.logic.wakeBatchDispatcher();
        fixture.tick();
        Assertions.assertEquals(0, fixture.visits.get(128));
    }

    @Test
    void cancellationBypassesBackoffAndIdleTasksSleep() {
        Fixture blocked = new Fixture(96, TaskAllocationMode.PRIORITY);
        blocked.start(1000);
        blocked.tick();
        blocked.tick();
        blocked.data.setBatchCancelRequested(true);
        blocked.logic.wakeBatchDispatcher();
        blocked.tick();
        Assertions.assertFalse(blocked.data.hasBatchTask());
        Assertions.assertEquals(Map.of(MATERIAL, 1000L), blocked.data.getInputRecovery());
        Assertions.assertEquals(96, blocked.visits.size());

        Fixture completed = new Fixture(1, TaskAllocationMode.PRIORITY);
        completed.start(1);
        completed.accepting[0] = true;
        completed.tick();
        completed.tick();
        Assertions.assertFalse(completed.data.hasBatchTask());
        Assertions.assertTrue(completed.manager.getStatus(completed.node).sleeping());
        for (int tick = 0; tick < 200; tick++) {
            completed.tick();
        }
        Assertions.assertEquals(1, completed.visits.size());
    }

    @Test
    void restoredInFlightRetrySharesTheSixtyFourAttemptBudget() {
        Fixture fixture = new Fixture(96, TaskAllocationMode.PRIORITY);
        fixture.start(1000);
        fixture.data.setBatchInFlight("v2|test|0", 1, 0);
        fixture.tick();
        Assertions.assertEquals(64, fixture.offers.size());
        Assertions.assertEquals(63, fixture.visits.size());
        fixture.tick();
        Assertions.assertEquals(96, fixture.visits.size());
        Assertions.assertEquals(97, fixture.offers.size());
    }

    @Test
    void rejectionReusesTheSameUuidUntilCommitAndKeepsThePersistedAlgorithm() {
        Fixture fixture = new Fixture(64, TaskAllocationMode.PRIORITY);
        fixture.start(2);
        UUID root = fixture.data.getBatchRootId();
        fixture.accepting[20] = true;
        fixture.accepting[63] = true;
        fixture.tick();
        Assertions.assertEquals(64, fixture.offers.size());
        UUID first = fixture.offers.getFirst();
        UUID second = fixture.offers.get(21);
        Assertions.assertEquals(UUID.nameUUIDFromBytes((root + ":0").getBytes(StandardCharsets.UTF_8)), first);
        Assertions.assertEquals(UUID.nameUUIDFromBytes((root + ":1").getBytes(StandardCharsets.UTF_8)), second);
        Assertions.assertNotEquals(first, second);
        for (int index = 0; index < 64; index++) {
            Assertions.assertSame(index <= 20 ? first : second, fixture.offers.get(index));
            Assertions.assertEquals(1, fixture.offeredInputs.get(index)[0].get(MATERIAL));
            if (index > 0) {
                Assertions.assertNotSame(fixture.offeredInputs.get(index - 1), fixture.offeredInputs.get(index));
                Assertions.assertNotSame(fixture.offeredInputs.get(index - 1)[0], fixture.offeredInputs.get(index)[0]);
            }
        }
        Assertions.assertFalse(fixture.data.hasBatchTask());
        Assertions.assertTrue(fixture.logic.storedInputs().isEmpty());
    }

    @Test
    void endpointWakeBypassesBlockedRoundBackoff() {
        Fixture fixture = new Fixture(96, TaskAllocationMode.PRIORITY);
        fixture.start(1000);
        fixture.tick();
        fixture.tick();
        fixture.accepting[0] = true;
        fixture.logic.wakeBatchDispatcher();
        fixture.tick();
        Assertions.assertEquals(160, fixture.visits.size());
        Assertions.assertEquals(999, fixture.data.getBatchRemainingUnits());
    }

    private static final class Fixture {
        private final Pp2mpInputPart part = Mockito.mock(Pp2mpInputPart.class);
        private final IGrid grid = Mockito.mock(IGrid.class);
        private final IGridNode node = Mockito.mock(IGridNode.class);
        private final IManagedGridNode main = Mockito.mock(IManagedGridNode.class);
        private final Pp2mpGridService service = Mockito.mock(Pp2mpGridService.class);
        private final TickManagerService manager = new TickManagerService();
        private final Pp2mpInputData data = new Pp2mpInputData(() -> { }, () -> { });
        private final Pp2mpInputLogic logic;
        private final boolean[] accepting;
        private List<Pp2mpTaskEndpoint> endpoints;
        private final List<Integer> visits = new ArrayList<>();
        private final List<Long> scanTicks = new ArrayList<>();
        private final List<UUID> offers = new ArrayList<>();
        private final List<KeyCounter[]> offeredInputs = new ArrayList<>();
        private long time;

        private Fixture(int count, TaskAllocationMode mode) {
            ServerLevel level = Mockito.mock(ServerLevel.class);
            Mockito.when(level.getGameTime()).thenAnswer(call -> this.time);
            Mockito.when(this.part.getLevel()).thenReturn(level);
            Mockito.when(this.part.getData()).thenReturn(this.data);
            Mockito.when(this.part.getHost()).thenReturn(Mockito.mock(IPartHost.class));
            Mockito.when(this.part.getFrequency()).thenReturn((short) 1);
            Mockito.when(this.main.isActive()).thenReturn(true);
            Mockito.when(this.main.getGrid()).thenReturn(this.grid);
            Mockito.when(this.main.getNode()).thenReturn(this.node);
            Mockito.when(this.grid.getService(Pp2mpGridService.class)).thenReturn(this.service);
            Mockito.when(this.grid.getTickManager()).thenReturn(this.manager);
            Mockito.when(this.service.getEndpoints((short) 1)).thenAnswer(call -> this.endpoints);
            this.logic = new Pp2mpInputLogic(this.part, this.main);
            Mockito.when(this.part.getLogic()).thenReturn(this.logic);
            Mockito.when(this.node.getService(IGridTickable.class)).thenReturn(new Pp2mpInputTicker(this.part));
            this.data.update(InputConfig.builder(InputConfig.DEFAULT).taskAllocationMode(mode).build());
            this.accepting = new boolean[count];
            List<Pp2mpTaskEndpoint> endpoints = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                int id = index;
                Pp2mpTaskEndpoint endpoint = Mockito.mock(Pp2mpTaskEndpoint.class);
                Mockito.when(endpoint.getEndpointId()).thenReturn("v2|test|" + index);
                Mockito.when(endpoint.isOperational()).thenAnswer(call -> {
                    this.visits.add(id);
                    this.scanTicks.add(this.time);
                    return true;
                });
                Mockito.when(endpoint.canAcceptTask()).thenReturn(true);
                Mockito.when(endpoint.tryAcceptBatch(Mockito.any(Pp2mpTaskPlan.InputTemplate.class),
                        Mockito.any(IActionSource.class), Mockito.any(UUID.class))).thenCallRealMethod();
                Mockito.when(endpoint.tryAcceptTask(Mockito.any(IPatternDetails.class),
                        Mockito.any(KeyCounter[].class), Mockito.any(IActionSource.class), Mockito.any(UUID.class)))
                        .thenAnswer(call -> {
                            this.offers.add(call.getArgument(3, UUID.class));
                            this.offeredInputs.add(call.getArgument(1, KeyCounter[].class));
                            return this.accepting[id];
                        });
                endpoints.add(endpoint);
            }
            this.endpoints = List.copyOf(endpoints);
            this.manager.addNode(this.node, null);
        }

        private void start(long amount) {
            IPatternDetails pattern = PatternTestSupport.processing(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(MATERIAL, 1)),
                    List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1))));
            KeyCounter[] inputs = {new KeyCounter()};
            inputs[0].add(MATERIAL, amount);
            this.data.setBatchTask(pattern.getDefinition(), inputs, amount, UUID.randomUUID());
        }

        private void tick() {
            int previousVisits = this.visits.size();
            int previousOffers = this.offers.size();
            this.time++;
            this.manager.onServerStartTick();
            this.manager.onServerEndTick();
            Assertions.assertTrue(this.visits.size() - previousVisits <= 64);
            Assertions.assertTrue(this.offers.size() - previousOffers <= 64);
        }
    }
}
