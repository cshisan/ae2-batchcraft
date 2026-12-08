package org.ae2bc.client.render;

import appeng.api.util.AEColor;
import appeng.block.networking.CableBusColor;
import appeng.blockentity.networking.CableBusBlockEntity;
import appeng.parts.CableBusContainer;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.model.data.ModelData;
import org.ae2bc.part.Pp2mpIndicatorColor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;

class PartModelAppearanceTest {
    /* 以 1211 所用 AE2 19.2.17 的独立摘要验证模型与贴图，避免只更换父模型却遗漏素材。 */
    @Test
    void modernResourcesMatchThe1211BaselineAndTexturesAreStitched() throws Exception {
        Properties baseline = new Properties();
        try (InputStream stream = PartModelAppearanceTest.class.getResourceAsStream("ae2-19.2.17-parts.properties")) {
            Assertions.assertNotNull(stream);
            baseline.load(stream);
        }
        Assertions.assertEquals(14, baseline.size());
        for (String name : baseline.stringPropertyNames()) {
            byte[] bytes;
            try (InputStream stream = PartModelAppearanceTest.class.getResourceAsStream("/assets/ae2_batchcraft/" + name)) {
                Assertions.assertNotNull(stream, name);
                bytes = stream.readAllBytes();
            }
            if (name.endsWith(".json")) {
                String json = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).toString()
                        .replace("ae2_batchcraft:modern/", "ae2:")
                        .replace("\"forge_data\":", "\"neoforge_data\":")
                        .replace("\"tintindex\":257", "\"tintindex\":1")
                        .replace("\"tintindex\":259", "\"tintindex\":3");
                bytes = json.getBytes(StandardCharsets.UTF_8);
            } else {
                ResourceLocation sprite = ResourceLocation.fromNamespaceAndPath("ae2_batchcraft",
                        name.substring("textures/".length(), name.length() - ".png".length()));
                Assertions.assertNotEquals(MissingTextureAtlasSprite.getLocation(), Minecraft.getInstance()
                        .getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(sprite).contents().name(), name);
            }
            Assertions.assertEquals(baseline.getProperty(name),
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), name);
        }
    }

    @Test
    void frequencyNibblesUseTheModernColorOrderIncludingUnsignedValues() {
        Assertions.assertArrayEquals(new AEColor[]{AEColor.LIGHT_GRAY, AEColor.GRAY, AEColor.BLACK, AEColor.LIME},
                Pp2mpIndicatorColor.toColors((short) 0x1234));
        Assertions.assertArrayEquals(new AEColor[]{AEColor.BLUE, AEColor.LIGHT_BLUE, AEColor.CYAN, AEColor.GREEN},
                Pp2mpIndicatorColor.toColors((short) 0xcdef));
        Assertions.assertArrayEquals(new AEColor[]{AEColor.WHITE, AEColor.WHITE, AEColor.WHITE, AEColor.WHITE},
                Pp2mpIndicatorColor.toColors((short) 0));
    }

    @Test
    void allTwelvePlacedAndInventoryModelsUseModernParentsAndBakedTextures() throws Exception {
        for (String name : List.of("input", "output", "resource_intake", "unit_port_transfer", "unit_port_drop",
                "unit_port_place", "unit_port_provider", "unit_port_return", "unit_port_extract",
                "unit_port_break", "unit_port_collect", "unit_port_redstone")) {
            String id = "pp2mp_" + name;
            for (String kind : List.of("part", "item")) {
                try (InputStream stream = PartModelAppearanceTest.class.getResourceAsStream(
                        "/assets/ae2_batchcraft/models/" + kind + "/" + id + ".json")) {
                    Assertions.assertNotNull(stream, id);
                    String parent = JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject().get("parent").getAsString();
                    Assertions.assertEquals(kind.equals("part") ? "ae2_batchcraft:part/p2p/modern/base"
                            : "ae2_batchcraft:item/p2p_tunnel_base", parent, id);
                }
            }
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(
                    ResourceLocation.fromNamespaceAndPath("ae2_batchcraft", id)).orElseThrow());
            BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(stack, null, null, 0);
            List<BakedQuad> quads = model.getQuads(null, null, RandomSource.create(0), ModelData.EMPTY, null);
            Assertions.assertFalse(quads.isEmpty(), id);
            Assertions.assertTrue(quads.stream().anyMatch(quad -> quad.getSprite().contents().name().equals(
                    ResourceLocation.parse("ae2_batchcraft:modern/part/p2p_tunnel_front"))), id);
            Assertions.assertTrue(quads.stream().noneMatch(quad -> quad.getSprite().contents().name()
                    .equals(MissingTextureAtlasSprite.getLocation())), id);
        }
    }

    /* 新版状态灯有独立 tint，原生 AE2 的普通 tint 继续由原版处理。 */
    @Test
    void modernStatusColorsAreIsolatedFromOrdinaryAe2CableColors() {
        CableBusColor provider = new CableBusColor();
        BlockAndTintGetter level = Mockito.mock(BlockAndTintGetter.class);
        CableBusBlockEntity cable = Mockito.mock(CableBusBlockEntity.class);
        CableBusContainer container = Mockito.mock(CableBusContainer.class);
        Mockito.when(level.getBlockEntity(BlockPos.ZERO)).thenReturn(cable);
        Mockito.when(cable.getCableBus()).thenReturn(container);
        for (AEColor color : AEColor.values()) {
            Mockito.when(cable.getColor()).thenReturn(color);
            Mockito.when(container.getColor()).thenReturn(color);
            for (int tint = 1; tint <= 3; tint++) {
                Assertions.assertEquals(color.getVariantByTintIndex(tint),
                        provider.getColor(Blocks.AIR.defaultBlockState(), level, BlockPos.ZERO, tint));
                Assertions.assertEquals(Pp2mpIndicatorColor.getVariantByTintIndex(color, tint),
                        provider.getColor(Blocks.AIR.defaultBlockState(), level, BlockPos.ZERO, 256 + tint));
            }
        }
        Assertions.assertEquals(0x915dcd, provider.getColor(Blocks.AIR.defaultBlockState(), null, null, 258));
        Assertions.assertEquals(0xe2a3e3, provider.getColor(Blocks.AIR.defaultBlockState(), null, null, 259));
    }
}
