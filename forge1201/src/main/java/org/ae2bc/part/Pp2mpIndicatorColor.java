package org.ae2bc.part;

import appeng.api.util.AEColor;
import appeng.client.render.cablebus.CubeBuilder;

import java.util.Map;

public final class Pp2mpIndicatorColor {
    public static final int MODEL_TINT_OFFSET = 256;
    private static final AEColor[] FREQUENCY_COLORS = {
            AEColor.WHITE, AEColor.LIGHT_GRAY, AEColor.GRAY, AEColor.BLACK,
            AEColor.LIME, AEColor.YELLOW, AEColor.ORANGE, AEColor.BROWN,
            AEColor.RED, AEColor.PINK, AEColor.MAGENTA, AEColor.PURPLE,
            AEColor.BLUE, AEColor.LIGHT_BLUE, AEColor.CYAN, AEColor.GREEN
    };
    private static final Map<AEColor, int[]> PALETTE = Map.ofEntries(
            Map.entry(AEColor.WHITE, new int[]{0xb4b4b4, 0xe0e0e0, 0xf9f9f9}),
            Map.entry(AEColor.LIGHT_GRAY, new int[]{0x7e7e7e, 0xa09fa0, 0xc4c4c4}),
            Map.entry(AEColor.GRAY, new int[]{0x4f4f4f, 0x6c6b6c, 0x949294}),
            Map.entry(AEColor.BLACK, new int[]{0x131313, 0x272727, 0x3b3b3b}),
            Map.entry(AEColor.LIME, new int[]{0x4ec04e, 0x70e259, 0xb3f86d}),
            Map.entry(AEColor.YELLOW, new int[]{0xffcf40, 0xffe359, 0xf4ff80}),
            Map.entry(AEColor.ORANGE, new int[]{0xd9782f, 0xeca23c, 0xf2ba49}),
            Map.entry(AEColor.BROWN, new int[]{0x6e4a12, 0x7e5c16, 0x8e6e1a}),
            Map.entry(AEColor.RED, new int[]{0xaa212b, 0xd73e42, 0xf07665}),
            Map.entry(AEColor.PINK, new int[]{0xd86eaa, 0xff99bb, 0xfbcad5}),
            Map.entry(AEColor.MAGENTA, new int[]{0xc15189, 0xd5719c, 0xe69ebf}),
            Map.entry(AEColor.PURPLE, new int[]{0x6e5cb8, 0x915dcd, 0xb06fdd}),
            Map.entry(AEColor.BLUE, new int[]{0x337ff0, 0x3894ff, 0x40c1ff}),
            Map.entry(AEColor.LIGHT_BLUE, new int[]{0x69b9ff, 0x70d2ff, 0x80f7ff}),
            Map.entry(AEColor.CYAN, new int[]{0x22b0ae, 0x2fccb7, 0x65e8c9}),
            Map.entry(AEColor.GREEN, new int[]{0x079b6b, 0x17b86d, 0x32d850}),
            Map.entry(AEColor.TRANSPARENT, new int[]{0x5a479e, 0x915dcd, 0xe2a3e3}));

    private Pp2mpIndicatorColor() {
    }

    /* 只转换渲染色序，频率和单元 ID 的实际数值及存档格式保持不变。 */
    public static AEColor[] toColors(short value) {
        AEColor[] colors = new AEColor[4];
        for (int index = 0; index < colors.length; index++) {
            colors[index] = Pp2mpIndicatorColor.FREQUENCY_COLORS[value >> 4 * (3 - index) & 15];
        }
        return colors;
    }

    public static int getVariantByTintIndex(AEColor color, int tintIndex) {
        int[] variants = Pp2mpIndicatorColor.PALETTE.get(color);
        if (variants == null) {
            throw new IllegalArgumentException("Unknown indicator color: " + color);
        }
        return tintIndex >= 1 && tintIndex <= 3 ? variants[tintIndex - 1] : -1;
    }

    /* 频率与单元标识共用相同的通电色和断电色。 */
    public static void apply(CubeBuilder builder, AEColor color, boolean active) {
        builder.setColorRGB(Pp2mpIndicatorColor.getRgb(color, active));
    }

    /* 同时供立方体生成器和已有烘焙面的动态着色使用。 */
    public static int getRgb(AEColor color, boolean active) {
        int base = Pp2mpIndicatorColor.getVariantByTintIndex(color, active ? 2 : 1);
        if (active) {
            return base;
        }
        float scale = 0.3f / 255.0f;
        int red = (int) ((base >> 16 & 0xff) * scale * 255);
        int green = (int) ((base >> 8 & 0xff) * scale * 255);
        int blue = (int) ((base & 0xff) * scale * 255);
        return red << 16 | green << 8 | blue;
    }
}
