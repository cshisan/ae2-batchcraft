package org.ae2bc.mixin;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.ICompositeWidget;
import appeng.client.gui.widgets.NumberEntryWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.ae2bc.client.screen.component.ModernGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

@Mixin(value = NumberEntryWidget.class, remap = false)
public abstract class GuiNumberEntryMixin implements ICompositeWidget {
    @Shadow private List<Button> buttons;
    @Shadow private long minValue;
    @Shadow private long maxValue;
    @Unique private boolean ae2bc$modern;
    @Unique private Component[] ae2bc$decimalLabels = new Component[0];
    @Unique private Component[] ae2bc$stackLabels = new Component[0];

    @Shadow
    protected abstract Optional<BigDecimal> getValueInternal();

    @Shadow
    protected abstract void setValueInternal(BigDecimal value);

    @Shadow
    protected abstract BigDecimal convertToInternalValue(long value);

    @Shadow
    protected abstract Component makeLabel(Component prefix, long amount);

    @Inject(method = "populateScreen", at = @At("TAIL"))
    private void ae2bc$rememberScreen(Consumer<AbstractWidget> widgets, Rect2i bounds, AEBaseScreen<?> screen, CallbackInfo callback) {
        this.ae2bc$modern = ModernGui.owns(screen);
        if (this.ae2bc$modern) {
            this.ae2bc$decimalLabels = new Component[8];
            this.ae2bc$stackLabels = new Component[8];
            long[] stackSteps = {1, 16, 32, 64};
            for (int index = 0; index < 8; index++) {
                this.ae2bc$decimalLabels[index] = this.buttons.get(index).getMessage();
                this.ae2bc$stackLabels[index] = this.makeLabel(Component.literal(index < 4 ? "+" : "-"), stackSteps[index % 4]);
            }
        }
    }

    @Override
    public void updateBeforeRender() {
        if (this.ae2bc$modern) {
            Component[] labels = Screen.hasShiftDown() || Screen.hasControlDown() ? this.ae2bc$stackLabels : this.ae2bc$decimalLabels;
            for (int index = 0; index < 8; index++) {
                this.buttons.get(index).setMessage(labels[index]);
            }
        }
    }

    /* 新版数值控件在 Shift/Ctrl 下显示并使用 1/16/32/64 步长，保留单位换算和上下限。 */
    @Inject(method = "addQty", at = @At("HEAD"), cancellable = true)
    private void ae2bc$modernSteps(long delta, CallbackInfo callback) {
        if (!this.ae2bc$modern) {
            return;
        }
        callback.cancel();
        if (Screen.hasShiftDown() || Screen.hasControlDown()) {
            long step = switch ((int) Math.abs(delta)) {
                case 10 -> 16;
                case 100 -> 32;
                case 1000 -> 64;
                default -> Math.abs(delta);
            };
            delta = delta < 0 ? -step : step;
        }
        BigDecimal current = this.getValueInternal().orElse(BigDecimal.ZERO);
        BigDecimal value = current.add(BigDecimal.valueOf(delta));
        BigDecimal minimum = this.convertToInternalValue(this.minValue).setScale(0, RoundingMode.CEILING);
        BigDecimal maximum = this.convertToInternalValue(this.maxValue).setScale(0, RoundingMode.FLOOR);
        if (value.compareTo(minimum) < 0) {
            value = minimum;
        } else if (value.compareTo(maximum) > 0) {
            value = maximum;
        } else if (current.compareTo(BigDecimal.ONE) == 0 && delta > 1) {
            value = value.subtract(BigDecimal.ONE);
        }
        this.setValueInternal(value);
    }
}
