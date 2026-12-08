package org.ae2bc.client.screen;

import appeng.client.gui.NumberEntryType;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.NumberEntryWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

class NumberEntryCompatibilityTest {
    @Test
    void modifierLabelsAndClicksMatchAe2NineteenAndRespectLimits() {
        NumberEntryWidget amount = new NumberEntryWidget(
                StyleManager.loadStyleDoc("/screens/ae2_batchcraft/pp2mp_provider_amount.json"), NumberEntryType.UNITLESS);
        amount.setMinValue(0);
        amount.setMaxValue(128);
        amount.setHideValidationIcon(true);
        List<AbstractWidget> widgets = new ArrayList<>();
        amount.populateScreen(widgets::add, new Rect2i(0, 0, 176, 94), Mockito.mock(ComponentPlacerScreen.class));
        List<Button> buttons = widgets.stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        try (MockedStatic<Screen> keys = Mockito.mockStatic(Screen.class, Mockito.CALLS_REAL_METHODS)) {
            keys.when(Screen::hasShiftDown).thenReturn(true);
            keys.when(Screen::hasControlDown).thenReturn(false);
            amount.updateBeforeRender();
            Assertions.assertEquals(List.of("+1", "+16", "+32", "+64", "-1", "-16", "-32", "-64"),
                    buttons.stream().map(button -> button.getMessage().getString()).toList());
            amount.setLongValue(1);
            buttons.get(3).onPress();
            Assertions.assertEquals(64, amount.getLongValue().orElseThrow());
            amount.setLongValue(120);
            buttons.get(3).onPress();
            Assertions.assertEquals(128, amount.getLongValue().orElseThrow());
            amount.setLongValue(0);
            buttons.get(7).onPress();
            Assertions.assertEquals(0, amount.getLongValue().orElseThrow());

            keys.when(Screen::hasShiftDown).thenReturn(false);
            keys.when(Screen::hasControlDown).thenReturn(true);
            amount.updateBeforeRender();
            Assertions.assertEquals("+16", buttons.get(1).getMessage().getString());
            keys.when(Screen::hasControlDown).thenReturn(false);
            amount.updateBeforeRender();
            Assertions.assertEquals("+10", buttons.get(1).getMessage().getString());
            amount.setLongValue(1);
            buttons.get(1).onPress();
            Assertions.assertEquals(10, amount.getLongValue().orElseThrow());
        }
    }
}
