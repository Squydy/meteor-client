/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;

import java.util.function.Consumer;

public class DialNamePromptScreen extends WindowScreen {
    private final String initialName;
    private final Consumer<String> onConfirm;

    public DialNamePromptScreen(GuiTheme theme, String initialName, Consumer<String> onConfirm) {
        super(theme, "Manual Dial Name");
        this.initialName = initialName != null ? initialName : "";
        this.onConfirm = onConfirm;
    }

    @Override
    public void initWidgets() {
        WTable table = add(theme.table()).expandX().widget();

        table.add(theme.label("Dial name"));
        WTextBox nameBox = table.add(theme.textBox(initialName)).minWidth(220).expandX().widget();
        nameBox.setFocused(true);
        table.row();

        WButton done = table.add(theme.button("Done")).expandX().widget();
        done.action = () -> {
            String name = nameBox.get().trim();
            if (name.isEmpty()) return;
            onConfirm.accept(name);
            onClose();
        };

        WButton cancel = table.add(theme.button("Cancel")).expandX().widget();
        cancel.action = this::onClose;
    }
}
