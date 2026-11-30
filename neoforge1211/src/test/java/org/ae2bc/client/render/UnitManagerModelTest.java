package org.ae2bc.client.render;

import appeng.client.render.cablebus.P2PTunnelFrequencyModelData;
import appeng.core.definitions.AEBlocks;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerModel;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class UnitManagerModelTest {
    @Test
    void ordinaryRegistryWrapsEveryCableBusState() {
        UnitManagerModelTest.verifyModelRegistration(false);
    }

    @Test
    void nonEnumerableRegistrySupportsDirectLookupAndFreshReloads() {
        Assertions.assertNotSame(
                UnitManagerModelTest.verifyModelRegistration(true),
                UnitManagerModelTest.verifyModelRegistration(true));
    }

    @Test
    void missingManagerModelLeavesCableBusUntouched() {
        List<ResourceLocation> parts = List.of(Pp2mpUnitManagerModel.BASE_MODEL,
                Pp2mpUnitManagerModel.GLASS_MODEL, Pp2mpUnitManagerModel.FREQUENCY_MODEL);
        for (ResourceLocation missing : parts) {
            BakedModel original = Mockito.mock(BakedModel.class);
            Map<ModelResourceLocation, BakedModel> models = new HashMap<>();
            for (ResourceLocation part : parts) {
                if (!part.equals(missing)) {
                    models.put(ModelResourceLocation.standalone(part), original);
                }
            }
            ModelResourceLocation cable = BlockModelShaper.stateToModelLocation(
                    AEBlocks.CABLE_BUS.block().defaultBlockState());
            models.put(cable, original);
            Map<ModelResourceLocation, BakedModel> before = Map.copyOf(models);

            Pp2mpUnitManagerModel.ManagerBakedModel.wrapCableBusModels(models);

            Assertions.assertEquals(before, models);
            Mockito.verifyNoInteractions(original);
        }
    }

    private static BakedModel verifyModelRegistration(boolean dynamic) {
        Map<ModelResourceLocation, BakedModel> models =
                Mockito.spy(new HashMap<ModelResourceLocation, BakedModel>());
        if (dynamic) {
            // 动态模型表可按标识取值，但遍历结果不包含所有可加载模型。
            Mockito.doReturn(Collections.emptySet()).when(models).entrySet();
            Mockito.doReturn(Collections.emptySet()).when(models).keySet();
        }
        BakedQuad cableQuad = Mockito.mock(BakedQuad.class);
        BakedQuad baseQuad = Mockito.mock(BakedQuad.class);
        BakedQuad glassQuad = Mockito.mock(BakedQuad.class);
        BakedQuad lightQuad = Mockito.mock(BakedQuad.class);
        BakedModel original = UnitManagerModelTest.modelWithQuad(cableQuad);
        models.put(ModelResourceLocation.standalone(Pp2mpUnitManagerModel.BASE_MODEL),
                UnitManagerModelTest.modelWithQuad(baseQuad));
        models.put(ModelResourceLocation.standalone(Pp2mpUnitManagerModel.GLASS_MODEL),
                UnitManagerModelTest.modelWithQuad(glassQuad));
        models.put(ModelResourceLocation.standalone(Pp2mpUnitManagerModel.FREQUENCY_MODEL),
                UnitManagerModelTest.modelWithQuad(lightQuad));
        List<BlockState> states = AEBlocks.CABLE_BUS.block().getStateDefinition().getPossibleStates();
        for (BlockState state : states) {
            models.put(BlockModelShaper.stateToModelLocation(state), original);
        }
        ModelResourceLocation unrelated = ModelResourceLocation.standalone(
                ResourceLocation.withDefaultNamespace("block/stone"));
        models.put(unrelated, original);

        Pp2mpUnitManagerModel.ManagerBakedModel.wrapCableBusModels(models);

        BakedModel wrapped = Assertions.assertInstanceOf(Pp2mpUnitManagerModel.ManagerBakedModel.class,
                models.get(BlockModelShaper.stateToModelLocation(states.getFirst())));
        for (BlockState state : states) {
            Assertions.assertSame(wrapped, models.get(BlockModelShaper.stateToModelLocation(state)));
        }
        Assertions.assertSame(original, models.get(unrelated));
        Assertions.assertEquals(List.of(cableQuad), wrapped.getQuads(
                null, null, RandomSource.create(0), ModelData.EMPTY, RenderType.cutout()));
        ModelData manager = ModelData.builder()
                .with(Pp2mpUnitManagerModel.PP2MP_UNIT_ID, 1L).build();
        Assertions.assertEquals(List.of(cableQuad, baseQuad, glassQuad, lightQuad), wrapped.getQuads(
                null, null, RandomSource.create(0), manager, RenderType.cutout()));
        Mockito.verify(models, Mockito.never()).entrySet();
        Mockito.verify(models, Mockito.never()).keySet();
        return wrapped;
    }

    private static BakedModel modelWithQuad(BakedQuad quad) {
        BakedModel model = Mockito.mock(BakedModel.class);
        Mockito.when(model.getQuads(Mockito.isNull(), Mockito.isNull(), Mockito.any(RandomSource.class),
                Mockito.any(ModelData.class), Mockito.any())).thenReturn(List.of(quad));
        return model;
    }

    @Test
    void ordinaryCableAndVanillaP2pKeepOriginalQuadsWithoutManagerGeometry() {
        BakedModel original = Mockito.mock(BakedModel.class);
        BakedModel base = Mockito.mock(BakedModel.class);
        BakedModel glass = Mockito.mock(BakedModel.class);
        BakedModel lights = Mockito.mock(BakedModel.class);
        List<BakedQuad> originalQuads = List.of(Mockito.mock(BakedQuad.class));
        Mockito.when(original.getQuads(Mockito.isNull(), Mockito.any(), Mockito.any(RandomSource.class),
                Mockito.any(ModelData.class), Mockito.any())).thenReturn(originalQuads);
        Pp2mpUnitManagerModel.ManagerBakedModel model =
                new Pp2mpUnitManagerModel.ManagerBakedModel(original, base, glass, lights);
        ModelData vanillaP2p = ModelData.builder().with(P2PTunnelFrequencyModelData.FREQUENCY, 0x10001L).build();
        Assertions.assertSame(originalQuads, model.getQuads(
                null, null, RandomSource.create(0), ModelData.EMPTY, RenderType.cutout()));
        Assertions.assertSame(originalQuads, model.getQuads(
                null, null, RandomSource.create(0), vanillaP2p, RenderType.cutout()));
        Mockito.verifyNoInteractions(lights);
        ModelData manager = vanillaP2p.derive().with(Pp2mpUnitManagerModel.PP2MP_UNIT_ID, 0x10002L).build();
        Mockito.clearInvocations(base, glass);
        model.getQuads(null, null, RandomSource.create(0), manager, RenderType.cutout());
        model.getQuads(null, null, RandomSource.create(0), manager, RenderType.cutout());
        Mockito.verifyNoInteractions(base, glass);
        Assertions.assertSame(originalQuads, model.getQuads(
                null, Direction.NORTH, RandomSource.create(0), manager, RenderType.cutout()));
    }
}
