package org.ae2bc.client.render;

import appeng.api.parts.IPartModel;
import appeng.client.render.cablebus.P2PTunnelFrequencyModel;
import appeng.client.render.cablebus.P2PTunnelFrequencyModelData;
import appeng.client.render.cablebus.QuadRotator;
import appeng.core.AppEng;
import appeng.parts.p2p.P2PModels;
import appeng.thirdparty.fabric.MeshBuilderImpl;
import appeng.thirdparty.fabric.QuadEmitter;
import com.google.common.cache.Cache;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.model.QuadTransformers;
import net.minecraftforge.client.model.data.ModelData;
import org.ae2bc.part.Pp2mpPartModels;
import org.ae2bc.part.input.Pp2mpInputModel;
import org.ae2bc.part.output.Pp2mpOutputModel;
import org.ae2bc.part.resource_intake.Pp2mpResourceIntakeModel;
import org.ae2bc.part.unit.manager.Pp2mpUnitManagerModel;
import org.ae2bc.part.unit.port.base.Pp2mpUnitPortPart;
import org.ae2bc.part.unit.port.base.Pp2mpUnitPortPartModel;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Function;
import java.util.stream.IntStream;

class PartModelShadingTest {
    /* 新版状态灯只关闭方向明暗，保持 Forge 面光照、UV 和六面旋转效果。 */
    private static void assertModernStatusLighting(TestBaker baker, ModelData data) {
        Map<ResourceLocation, ResourceLocation> aliases = Map.of(
                Pp2mpPartModels.STATUS_OFF, ResourceLocation.parse("ae2_batchcraft:part/p2p/modern/status_off"),
                Pp2mpPartModels.STATUS_ON, ResourceLocation.parse("ae2_batchcraft:part/p2p/modern/status_on"),
                Pp2mpPartModels.STATUS_HAS_CHANNEL, ResourceLocation.parse("ae2_batchcraft:part/p2p/modern/status_has_channel"));
        for (Map.Entry<ResourceLocation, ResourceLocation> alias : aliases.entrySet()) {
            BakedModel original = baker.bake(alias.getValue(), BlockModelRotation.X0_Y0, baker.getModelTextureGetter());
            BakedModel changed = baker.bake(alias.getKey(), BlockModelRotation.X0_Y0, baker.getModelTextureGetter());
            Assertions.assertNotNull(original, alias.getValue().toString());
            Assertions.assertNotNull(changed, alias.getKey().toString());
            List<BakedQuad> before = PartModelShadingTest.quads(original, data);
            List<BakedQuad> after = PartModelShadingTest.quads(changed, data);
            Assertions.assertEquals(original.useAmbientOcclusion(), changed.useAmbientOcclusion());
            Assertions.assertEquals(before.size(), after.size());
            for (int index = 0; index < before.size(); index++) {
                BakedQuad source = before.get(index);
                BakedQuad result = after.get(index);
                Assertions.assertTrue(source.isShade(), alias.getValue().toString());
                Assertions.assertFalse(result.isShade());
                Assertions.assertArrayEquals(source.getVertices(), result.getVertices());
                Assertions.assertEquals(source.hasAmbientOcclusion(), result.hasAmbientOcclusion());
                Assertions.assertEquals(source.getTintIndex(), result.getTintIndex());
                Assertions.assertEquals(source.getDirection(), result.getDirection());
                Assertions.assertSame(source.getSprite(), result.getSprite());
                // 走 AE2 实际使用的旋转/重新烘焙链路，确保标志在六面安装后仍有效。
                for (Direction direction : Direction.values()) {
                    QuadEmitter emitter = new MeshBuilderImpl().getEmitter();
                    emitter.fromVanilla(result, null);
                    QuadRotator.get(direction, 0).transform(emitter);
                    BakedQuad rotated = emitter.toBakedQuad(result.getSprite());
                    Assertions.assertFalse(rotated.isShade());
                    Assertions.assertEquals(result.hasAmbientOcclusion(), rotated.hasAmbientOcclusion());
                }
            }
        }
    }

    private static List<BakedQuad> quads(BakedModel model, ModelData data) {
        return model.getQuads(Blocks.GLASS.defaultBlockState(), null, RandomSource.create(0), data, RenderType.cutout());
    }

    @Test
    void managerIndicatorCacheIncludesPowerFrequencyAndUnitIdAndRemainsBounded() throws Exception {
        ResourceLocation spriteId = new ResourceLocation("ae2_batchcraft", "test/manager");
        try (SpriteContents contents = new SpriteContents(spriteId, new FrameSize(16, 16),
                new NativeImage(16, 16, false), AnimationMetadataSection.EMPTY)) {
            Class<?> type = Class.forName(Pp2mpUnitManagerModel.class.getName() + "$IndicatorLightModel");
            Constructor<?> constructor = type.getDeclaredConstructor(TextureAtlasSprite.class);
            constructor.setAccessible(true);
            Object instance = constructor.newInstance(new TestSprite(contents));
            if (!(instance instanceof BakedModel model)) {
                throw new AssertionError("Indicator must be a baked model");
            }
            ModelData unpowered = ModelData.builder()
                    .with(P2PTunnelFrequencyModelData.FREQUENCY, 1L)
                    .with(Pp2mpUnitManagerModel.PP2MP_UNIT_ID, 2L).build();
            List<BakedQuad> first = PartModelShadingTest.quads(model, unpowered);
            Assertions.assertSame(first, PartModelShadingTest.quads(model, unpowered));
            Assertions.assertNotSame(first, PartModelShadingTest.quads(model, unpowered.derive()
                    .with(P2PTunnelFrequencyModelData.FREQUENCY, 0x10001L).build()));
            Assertions.assertNotSame(first, PartModelShadingTest.quads(model, unpowered.derive()
                    .with(Pp2mpUnitManagerModel.PP2MP_UNIT_ID, 3L).build()));
            for (long frequency = 0; frequency < 120; frequency++) {
                PartModelShadingTest.quads(model, unpowered.derive()
                        .with(P2PTunnelFrequencyModelData.FREQUENCY, frequency).build());
            }
            Field field = type.getDeclaredField("quadCache");
            field.setAccessible(true);
            if (!(field.get(instance) instanceof Cache<?, ?> cache)) {
                throw new AssertionError("Indicator must use a bounded cache");
            }
            cache.cleanUp();
            Assertions.assertTrue(cache.size() <= 100);
        }
    }

    @Test
    void commonModelsInitializeWithoutClientRenderingClasses() throws Exception {
        String modelClassName = Pp2mpPartModels.class.getName();
        byte[] modelBytes;
        try (InputStream stream = Pp2mpPartModels.class.getResourceAsStream("Pp2mpPartModels.class")) {
            Assertions.assertNotNull(stream);
            modelBytes = stream.readAllBytes();
        }
        // 隔离加载公共记录类型，禁止其初始化或方法签名解析触及客户端实现。
        ClassLoader commonOnlyLoader = new ClassLoader(Pp2mpPartModels.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("net.minecraft.client.")
                        || name.startsWith("net.minecraftforge.client.")
                        || name.startsWith(modelClassName + "$Client")) {
                    throw new ClassNotFoundException("Client rendering is unavailable: " + name);
                }
                if (!name.equals(modelClassName)) {
                    return super.loadClass(name, resolve);
                }
                synchronized (this.getClassLoadingLock(name)) {
                    Class<?> loaded = this.findLoadedClass(name);
                    if (loaded == null) {
                        loaded = this.defineClass(name, modelBytes, 0, modelBytes.length);
                    }
                    if (resolve) {
                        this.resolveClass(loaded);
                    }
                    return loaded;
                }
            }
        };
        Class<?> modelType = Class.forName(modelClassName, true, commonOnlyLoader);
        Assertions.assertNotSame(Pp2mpPartModels.class, modelType);
        modelType.getDeclaredFields();
        modelType.getDeclaredConstructors();
        modelType.getDeclaredMethods();
        RecordComponent[] components = modelType.getRecordComponents();
        Assertions.assertNotNull(components);
        Assertions.assertEquals(3, components.length);
        ResourceLocation front = new ResourceLocation("ae2_batchcraft", "part/pp2mp_input");
        Object modelSet = modelType.getConstructor(ResourceLocation.class).newInstance(front);
        if (modelType.getMethod("getModels").invoke(modelSet) instanceof List<?> models) {
            Assertions.assertEquals(3, models.size());
            Assertions.assertSame(models.get(0),
                    modelType.getMethod("getModel", boolean.class, boolean.class).invoke(modelSet, false, false));
            Assertions.assertSame(models.get(1),
                    modelType.getMethod("getModel", boolean.class, boolean.class).invoke(modelSet, true, false));
            Assertions.assertSame(models.get(2),
                    modelType.getMethod("getModel", boolean.class, boolean.class).invoke(modelSet, true, true));
        } else {
            Assertions.fail("Part models must expose their three states");
        }
    }

    @Test
    void allPlacedPartModelsDisableOnlyDirectionalShade() throws Exception {
        ResourceLocation spriteId = new ResourceLocation("ae2_batchcraft", "test/part");
        try (SpriteContents contents = new SpriteContents(spriteId, new FrameSize(16, 16),
                new NativeImage(16, 16, false), AnimationMetadataSection.EMPTY)) {
            TestBaker baker = new TestBaker(new TestSprite(contents));
            Set<ResourceLocation> locations = new LinkedHashSet<>();
            for (Pp2mpPartModels models : List.of(Pp2mpInputModel.MODELS, Pp2mpOutputModel.MODELS,
                    Pp2mpResourceIntakeModel.MODELS)) {
                for (IPartModel model : models.getModels()) {
                    locations.addAll(model.getModels());
                }
            }
            for (Pp2mpUnitPortPartModel models : List.of(Pp2mpUnitPortPartModel.MODEL_TRANSFER,
                    Pp2mpUnitPortPartModel.MODEL_DROP, Pp2mpUnitPortPartModel.MODEL_PLACE,
                    Pp2mpUnitPortPartModel.MODEL_PROVIDER, Pp2mpUnitPortPartModel.MODEL_RETURN,
                    Pp2mpUnitPortPartModel.MODEL_EXTRACT, Pp2mpUnitPortPartModel.MODEL_BREAK,
                    Pp2mpUnitPortPartModel.MODEL_COLLECT, Pp2mpUnitPortPartModel.MODEL_REDSTONE)) {
                for (IPartModel model : models.models()) {
                    locations.addAll(model.getModels());
                }
            }
            locations.addAll(List.of(Pp2mpUnitManagerModel.BASE_MODEL, Pp2mpUnitManagerModel.GLASS_MODEL,
                    Pp2mpUnitManagerModel.FREQUENCY_MODEL));
            Assertions.assertEquals(19, locations.size());
            for (long flags : new long[]{0L, 0x1234L, 0x11234L}) {
                ModelData data = ModelData.builder()
                        .with(P2PTunnelFrequencyModelData.FREQUENCY, flags)
                        .with(Pp2mpUnitPortPart.PP2MP_UNIT_ID, flags)
                        .with(Pp2mpUnitManagerModel.PP2MP_UNIT_ID, flags).build();
                for (ResourceLocation location : locations) {
                    BakedModel model = baker.bake(location, BlockModelRotation.X0_Y0, baker.getModelTextureGetter());
                    Assertions.assertNotNull(model, location.toString());
                    List<BakedQuad> quads = PartModelShadingTest.quads(model, data);
                    Assertions.assertFalse(quads.isEmpty(), location.toString());
                    for (BakedQuad quad : quads) {
                        Assertions.assertFalse(quad.isShade(), location.toString());
                    }
                }
                PartModelShadingTest.assertModernStatusLighting(baker, data);
            }
        }
    }

    /* 使用 1211 的色值和角标边界核对动态模型，并检查原生 P2P 保持旧版外观。 */
    @Test
    void modernFrequencyUsesNewCornersColorsAndFullBrightOnlyWhenPowered() throws Exception {
        ResourceLocation spriteId = ResourceLocation.parse("ae2_batchcraft:test/frequency");
        try (SpriteContents contents = new SpriteContents(spriteId, new FrameSize(16, 16),
                new NativeImage(16, 16, false), AnimationMetadataSection.EMPTY)) {
            TestBaker baker = new TestBaker(new TestSprite(contents));
            BakedModel modern = baker.bake(Pp2mpPartModels.FREQUENCY, BlockModelRotation.X0_Y0, baker.getModelTextureGetter());
            BakedModel original = baker.bake(P2PModels.MODEL_FREQUENCY, BlockModelRotation.X0_Y0, baker.getModelTextureGetter());
            Assertions.assertNotNull(modern);
            Assertions.assertNotNull(original);
            for (boolean powered : new boolean[]{false, true}) {
                ModelData data = ModelData.builder().with(P2PTunnelFrequencyModelData.FREQUENCY,
                        (powered ? 0x10000L : 0L) | 0x1234L).build();
                List<BakedQuad> quads = PartModelShadingTest.quads(modern, data);
                Assertions.assertEquals(96, quads.size());
                int[] expectedRgb = powered ? new int[]{0xa09fa0, 0x6c6b6c, 0x272727, 0x70e259}
                        : new int[]{0x252525, 0x171717, 0x050505, 0x173917};
                float minimumX = Float.POSITIVE_INFINITY;
                float maximumX = Float.NEGATIVE_INFINITY;
                for (int index = 0; index < quads.size(); index++) {
                    BakedQuad quad = quads.get(index);
                    Assertions.assertFalse(quad.isShade());
                    int[] vertices = quad.getVertices();
                    for (int vertex = 0; vertex < 4; vertex++) {
                        int offset = vertex * (vertices.length / 4);
                        minimumX = Math.min(minimumX, Float.intBitsToFloat(vertices[offset]));
                        maximumX = Math.max(maximumX, Float.intBitsToFloat(vertices[offset]));
                        Assertions.assertEquals(QuadTransformers.toABGR(0xff000000 | expectedRgb[index / 6 % 4]), vertices[offset + 3]);
                        Assertions.assertEquals(powered ? LightTexture.FULL_BRIGHT : 0, vertices[offset + 6]);
                    }
                }
                Assertions.assertEquals(3.0f / 16, minimumX, 0.00001f);
                Assertions.assertEquals(13.0f / 16, maximumX, 0.00001f);
                List<BakedQuad> vanilla = PartModelShadingTest.quads(original, data);
                Assertions.assertTrue(vanilla.stream().allMatch(BakedQuad::isShade));
                Assertions.assertTrue(vanilla.stream().flatMapToInt(quad -> IntStream.range(0, 4)
                                .map(vertex -> quad.getVertices()[vertex * (quad.getVertices().length / 4)]))
                        .allMatch(x -> Float.intBitsToFloat(x) >= 4.0f / 16 && Float.intBitsToFloat(x) <= 12.0f / 16));
            }
            Assertions.assertTrue(PartModelShadingTest.quads(modern, ModelData.EMPTY).isEmpty());
            Assertions.assertTrue(modern.getQuads(null, Direction.NORTH, RandomSource.create(0),
                    ModelData.EMPTY, RenderType.cutout()).isEmpty());
        }
    }

    private static final class TestSprite extends TextureAtlasSprite {
        private TestSprite(SpriteContents contents) {
            super(InventoryMenu.BLOCK_ATLAS, contents, 16, 16, 0, 0);
        }
    }

    private static final class TestBaker implements ModelBaker {
        private final Map<ResourceLocation, UnbakedModel> models = new HashMap<>();
        private final TextureAtlasSprite sprite;

        private TestBaker(TextureAtlasSprite sprite) {
            this.sprite = sprite;
            this.models.put(ResourceLocation.withDefaultNamespace("block/block"), BlockModel.fromString("{}"));
            this.models.put(P2PModels.MODEL_FREQUENCY, new P2PTunnelFrequencyModel());
        }

        @Override
        public UnbakedModel getModel(ResourceLocation location) {
            UnbakedModel existing = this.models.get(location);
            if (existing != null) {
                return existing;
            }
            String path = "/assets/" + location.getNamespace() + "/models/" + location.getPath() + ".json";
            Class<?> resourceOwner = "ae2".equals(location.getNamespace()) ? AppEng.class : PartModelShadingTest.class;
            try (InputStream stream = resourceOwner.getResourceAsStream(path)) {
                Assertions.assertNotNull(stream, path);
                BlockModel model = BlockModel.fromString(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                this.models.put(location, model);
                model.resolveParents(this::getModel);
                return model;
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
        }


        @Override
        @Deprecated
        public BakedModel bake(ResourceLocation location, ModelState state) {
            return this.bake(location, state, this.getModelTextureGetter());
        }

        @Override
        public BakedModel bake(ResourceLocation location, ModelState state, Function<Material, TextureAtlasSprite> sprites) {
            return this.bakeUncached(this.getModel(location), state, sprites);
        }

        public BakedModel bakeUncached(UnbakedModel model, ModelState state, Function<Material, TextureAtlasSprite> sprites) {
            return model.bake(this, sprites, state, new ResourceLocation("ae2_batchcraft", "test"));
        }

        @Override
        public Function<Material, TextureAtlasSprite> getModelTextureGetter() {
            return material -> this.sprite;
        }
    }
}
