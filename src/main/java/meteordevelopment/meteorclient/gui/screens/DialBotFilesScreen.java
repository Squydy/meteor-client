/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.gui.screens;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.gui.WindowScreen;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.widgets.input.WTextBox;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.utils.Utils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class DialBotFilesScreen extends WindowScreen {
    private final Consumer<File> onSelect;

    private WTextBox filter;
    private String filterText = "";

    private WTable table;

    public DialBotFilesScreen(GuiTheme theme, String title, Consumer<File> onSelect) {
        super(theme, title);
        this.onSelect = onSelect;
    }

    @Override
    public void initWidgets() {
        Path dialsDir = MeteorClient.FOLDER.toPath().resolve("dials");
        try {
            Files.createDirectories(dialsDir);
        } catch (IOException ignored) {
        }

        filter = add(theme.textBox("", "Search for JSON files...")).minWidth(400).expandX().widget();
        filter.setFocused(true);
        filter.action = () -> {
            filterText = filter.get().trim();
            table.clear();
            initFilesTable();
        };

        table = add(theme.table()).widget();
        initFilesTable();
    }

    private void initFilesTable() {
        List<Path> files = listDialJsonFiles();
        if (files.isEmpty()) {
            Path dialsDir = MeteorClient.FOLDER.toPath().resolve("dials");
            if (!Files.isDirectory(dialsDir)) {
                table.add(theme.label("Missing meteor-client/dials folder.")).expandCellX();
            } else {
                table.add(theme.label("No JSON files found in meteor-client/dials.")).expandCellX().center();
            }
            table.row();
            return;
        }

        boolean any = false;
        for (Path path : files) {
            String name = path.getFileName().toString();
            if (!Utils.searchTextDefault(name, filterText, false)) continue;
            addPath(path);
            any = true;
        }

        if (!any) {
            table.add(theme.label("No JSON files found in meteor-client/dials.")).expandCellX().center();
            table.row();
        }
    }

    private void addPath(Path path) {
        table.add(theme.horizontalSeparator()).expandX().minWidth(400);
        table.row();

        table.add(theme.label(path.getFileName().toString())).expandCellX();
        WButton select = table.add(theme.button("Select")).right().widget();
        select.action = () -> {
            onSelect.accept(path.toFile());
            if (parent instanceof WidgetScreen screen) screen.reload();
            onClose();
        };

        table.row();
    }

    public static List<Path> listDialJsonFiles() {
        Path dialsDir = MeteorClient.FOLDER.toPath().resolve("dials");
        try {
            Files.createDirectories(dialsDir);
        } catch (IOException ignored) {
        }

        try (Stream<Path> stream = Files.list(dialsDir)) {
            return stream
                .filter(Files::isRegularFile)
                .filter(path -> {
                    String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                    return name.endsWith(".json") && !name.startsWith("verified-");
                })
                .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
                .collect(Collectors.toList());
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }
}
