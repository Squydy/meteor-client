/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.systems.modules.misc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.entity.player.InteractBlockEvent;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.events.meteor.MouseScrollEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.gui.screens.DialBotFilesScreen;
import meteordevelopment.meteorclient.gui.screens.DialNamePromptScreen;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.settings.*;
import meteordevelopment.meteorclient.systems.modules.Categories;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DialIndexer extends Module {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final File DIALS_DIR = new File(MeteorClient.FOLDER, "dials");
    private static final Pattern DIAL_NAME_PATTERN = Pattern.compile("^-(.+)-$");

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Keybind> quickAddBind = sgGeneral.add(new KeybindSetting.Builder()
        .name("quick-add-bind")
        .description("Hold this bind and click a sign to index it. Works even when the module is disabled.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Keybind> manualAddBind = sgGeneral.add(new KeybindSetting.Builder()
        .name("manual-add-bind")
        .description("Hold this bind and click a sign to record its position and type the dial name. Works even when disabled.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Keybind> nextFileBind = sgGeneral.add(new KeybindSetting.Builder()
        .name("next-file-bind")
        .description("Hotkey to load the next JSON file in the dials folder. Works while the module is disabled. Scroll can be combined with Shift, Ctrl, Alt, or Super.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Keybind> previousFileBind = sgGeneral.add(new KeybindSetting.Builder()
        .name("previous-file-bind")
        .description("Hotkey to load the previous JSON file in the dials folder. Works while the module is disabled. Scroll can be combined with Shift, Ctrl, Alt, or Super.")
        .defaultValue(Keybind.none())
        .build()
    );

    private final Setting<Boolean> cancelInteract = sgGeneral.add(new BoolSetting.Builder()
        .name("cancel-interact")
        .description("Cancel the sign click so the edit screen does not open.")
        .defaultValue(true)
        .build()
    );

    private final Setting<Boolean> quiet = sgGeneral.add(new BoolSetting.Builder()
        .name("quiet")
        .description("Only log errors, not each successful add.")
        .defaultValue(false)
        .build()
    );

    private File outputFile;

    private WarpFile data;
    private int nextIndex = 1;

    private PendingDuplicate pending;
    private boolean wasSneaking;

    public DialIndexer() {
        super(Categories.Misc, "dial-indexer", "Indexes dial signs into a warps JSON in the dials folder.");

        autoSubscribe = false;
        MeteorClient.EVENT_BUS.subscribe(this);

        DIALS_DIR.mkdirs();

        File defaultFile = new File(DIALS_DIR, "warps.json");
        if (defaultFile.exists()) outputFile = defaultFile;
    }

    public void setOutputFile(File file) {
        if (data != null) saveData();

        this.outputFile = file;
        clearPending();

        if (!loadData()) {
            error("Failed to load %s.", file != null ? file.getName() : "file");
        }
    }

    public File getOutputFile() {
        return outputFile;
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        WHorizontalList list = theme.horizontalList();

        WButton selectFile = list.add(theme.button("Select JSON")).widget();
        list.add(theme.label(outputFile != null && outputFile.exists() ? outputFile.getName() : "No file selected."));

        selectFile.action = () -> mc.gui.setScreen(theme.dialIndexerFiles());

        return list;
    }

    @Override
    public String getInfoString() {
        if (pending != null) return "dup @" + pending.indexKey;
        if (!isActive()) return null;
        if (outputFile != null) return outputFile.getName();
        if (data == null || data.markers == null) return null;
        return String.valueOf(data.markers.size());
    }

    @Override
    public void onActivate() {
        DIALS_DIR.mkdirs();
        clearPending();
        wasSneaking = false;

        if (outputFile == null) {
            error("No JSON selected. Put a file in meteor-client/dials/ and select it.");
            toggle();
            return;
        }

        if (!ensureLoaded()) {
            toggle();
        }
    }

    @Override
    public void onDeactivate() {
        if (data != null) saveData();
        clearPending();
        wasSneaking = false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onKey(KeyInputEvent event) {
        if (event.action != KeyAction.Press || mc.gui.screen() != null) return;

        if (nextFileBind.get().matches(event.input)) cycleFile(1);
        else if (previousFileBind.get().matches(event.input)) cycleFile(-1);
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onScroll(MouseScrollEvent event) {
        if (event.value == 0 || mc.gui.screen() != null) return;

        // A scroll chord (Shift+Scroll, Ctrl+Scroll, ...) wins over a plain scroll bind.
        if (consumeFileScroll(nextFileBind.get(), event, true) || consumeFileScroll(previousFileBind.get(), event, true)) return;
        consumeFileScroll(nextFileBind.get(), event, false);
        if (!event.isCancelled()) consumeFileScroll(previousFileBind.get(), event, false);
    }

    private boolean consumeFileScroll(Keybind bind, MouseScrollEvent event, boolean chordsOnly) {
        if (!bind.isScroll() || bind.hasMods() != chordsOnly || !bind.matchesScroll(event.value)) return false;
        cycleFile(bind == nextFileBind.get() ? 1 : -1);
        event.cancel();
        return true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null) {
            wasSneaking = false;
            return;
        }

        boolean sneaking = mc.player.isShiftKeyDown();

        if (pending != null && sneaking && !wasSneaking) {
            applyPendingUpdate();
        }

        wasSneaking = sneaking;
    }

    @EventHandler
    private void onInteractBlock(InteractBlockEvent event) {
        if (mc.level == null) return;

        BlockPos pos = event.result.getBlockPos();
        BlockEntity blockEntity = mc.level.getBlockEntity(pos);
        if (!(blockEntity instanceof SignBlockEntity sign)) return;

        boolean handled;
        if (manualAddBind.get().isPressed()) {
            handled = startManualAdd(sign);
        } else if (quickAddBind.get().isPressed()) {
            handled = tryAddSign(sign);
        } else if (isActive()) {
            handled = tryAddSign(sign);
        } else {
            return;
        }

        if (handled && cancelInteract.get()) {
            event.cancel();
        }
    }

    private void cycleFile(int delta) {
        List<Path> files = DialBotFilesScreen.listDialJsonFiles();
        if (files.isEmpty()) {
            warning("No JSON files found in meteor-client/dials.");
            return;
        }

        int index = -1;
        if (outputFile != null) {
            Path current = outputFile.toPath().toAbsolutePath().normalize();
            for (int i = 0; i < files.size(); i++) {
                if (files.get(i).toAbsolutePath().normalize().equals(current)) {
                    index = i;
                    break;
                }
            }
        }

        if (index == -1) index = delta > 0 ? -1 : 0;
        int next = Math.floorMod(index + delta, files.size());
        File file = files.get(next).toFile();
        setOutputFile(file);
        info("Selected %s (%d/%d).", file.getName(), next + 1, files.size());
    }

    private boolean startManualAdd(SignBlockEntity sign) {
        if (!ensureLoaded()) return false;

        BlockPos pos = sign.getBlockPos().immutable();

        if (pending != null) {
            if (pending.signPos.equals(pos)) {
                info("Cancelled update for dial \"%s\" at index %s.", pending.dialName, pending.indexKey);
                clearPending();
                return true;
            }

            info("Cancelled pending update for dial \"%s\".", pending.dialName);
            clearPending();
        }

        String owner = parseOwner(sign);
        mc.gui.setScreen(new DialNamePromptScreen(GuiThemes.get(), "", name -> finishManualAdd(name, owner, pos)));
        return true;
    }

    private void finishManualAdd(String name, String owner, BlockPos pos) {
        if (!ensureLoaded()) return;

        ParsedDial parsed = new ParsedDial();
        parsed.name = name;
        parsed.owner = owner != null ? owner : "";

        String existingKey = findDialKey(parsed.name);
        if (existingKey != null) {
            pending = new PendingDuplicate(existingKey, parsed.name, pos, parsed);
            wasSneaking = mc.player != null && mc.player.isShiftKeyDown();
            warning("Dial \"%s\" already exists at index %s. Crouch to update, or click the sign again to cancel.",
                parsed.name, existingKey);
            return;
        }

        addNewMarker(parsed, pos);
    }

    private boolean tryAddSign(SignBlockEntity sign) {
        if (!ensureLoaded()) return false;

        BlockPos pos = sign.getBlockPos();

        if (pending != null) {
            if (pending.signPos.equals(pos)) {
                info("Cancelled update for dial \"%s\" at index %s.", pending.dialName, pending.indexKey);
                clearPending();
                return true;
            }

            info("Cancelled pending update for dial \"%s\".", pending.dialName);
            clearPending();
        }

        ParsedDial parsed = parseSign(sign);
        if (parsed == null) {
            warning("Sign is not a dial (expected -name- on line 1 or 2, then optional N:privacy and O:owner).");
            return false;
        }

        String existingKey = findDialKey(parsed.name);
        if (existingKey != null) {
            pending = new PendingDuplicate(existingKey, parsed.name, pos.immutable(), parsed);
            wasSneaking = mc.player != null && mc.player.isShiftKeyDown();
            warning("Dial \"%s\" already exists at index %s. Crouch to update, or click the sign again to cancel.",
                parsed.name, existingKey);
            return true;
        }

        return addNewMarker(parsed, pos);
    }

    private void applyPendingUpdate() {
        if (pending == null || !ensureLoaded()) {
            clearPending();
            return;
        }

        Marker marker = data.markers.get(pending.indexKey);
        if (marker == null) {
            marker = new Marker();
            data.markers.put(pending.indexKey, marker);
        }

        fillMarker(marker, pending.parsed, pending.signPos);

        if (!saveData()) {
            clearPending();
            return;
        }

        info("Updated [%s] dial=\"%s\" owner=\"%s\" at %d %d %d.",
            pending.indexKey,
            pending.parsed.name,
            marker.desc,
            pending.signPos.getX(),
            pending.signPos.getY(),
            pending.signPos.getZ()
        );

        clearPending();
    }

    private boolean addNewMarker(ParsedDial parsed, BlockPos pos) {
        Marker marker = new Marker();
        fillMarker(marker, parsed, pos);

        String key = String.valueOf(nextIndex++);
        data.markers.put(key, marker);

        if (!saveData()) return false;

        if (!quiet.get()) {
            info("Added [%s] dial=\"%s\" owner=\"%s\" at %d %d %d.",
                key, parsed.name, marker.desc, pos.getX(), pos.getY(), pos.getZ());
        }

        return true;
    }

    private static void fillMarker(Marker marker, ParsedDial parsed, BlockPos pos) {
        marker.label = parsed.name;
        marker.desc = parsed.owner != null ? parsed.owner : "";
        marker.x = Double.toString(pos.getX() + 0.5);
        marker.y = Integer.toString(pos.getY());
        marker.z = Double.toString(pos.getZ() + 0.5);
        marker.dial = parsed.name;
    }

    private ParsedDial parseSign(SignBlockEntity sign) {
        ParsedDial front = parseSignText(sign.getText(SignTextSlot.FRONT));
        if (front != null) return front;
        return parseSignText(sign.getText(SignTextSlot.BACK));
    }

    private String parseOwner(SignBlockEntity sign) {
        ParsedDial front = parseSignText(sign.getText(SignTextSlot.FRONT));
        if (front != null) return front.owner;
        ParsedDial back = parseSignText(sign.getText(SignTextSlot.BACK));
        if (back != null) return back.owner;

        String owner = extractOwner(sign.getText(SignTextSlot.FRONT));
        if (owner != null) return owner;
        owner = extractOwner(sign.getText(SignTextSlot.BACK));
        return owner != null ? owner : "";
    }

    private static String extractOwner(SignText text) {
        if (text == null) return null;

        String fromLayout = extractOwnerAfter(text, 1);
        if (fromLayout != null) return fromLayout;
        fromLayout = extractOwnerAfter(text, 0);
        if (fromLayout != null) return fromLayout;

        List<Component> messages = text.getMessages(false);
        for (Component message : messages) {
            String line = message.getString().trim();
            if (startsWithIgnoreCase(line, "O:")) return line.substring(2).trim();
        }
        return null;
    }

    private static String extractOwnerAfter(SignText text, int dialLineIndex) {
        List<Component> messages = text.getMessages(false);
        if (dialLineIndex >= messages.size()) return null;

        String nameLine = messages.get(dialLineIndex).getString().trim();
        if (!DIAL_NAME_PATTERN.matcher(nameLine).matches()) return null;

        String next = dialLineIndex + 1 < messages.size() ? messages.get(dialLineIndex + 1).getString().trim() : "";
        if (startsWithIgnoreCase(next, "O:")) return next.substring(2).trim();
        if (startsWithIgnoreCase(next, "N:")) {
            String ownerLine = dialLineIndex + 2 < messages.size() ? messages.get(dialLineIndex + 2).getString().trim() : "";
            if (startsWithIgnoreCase(ownerLine, "O:")) return ownerLine.substring(2).trim();
            return "";
        }
        return "";
    }

    private ParsedDial parseSignText(SignText text) {
        if (text == null) return null;

        ParsedDial parsed = parseDialAt(text, 1);
        if (parsed != null) return parsed;

        return parseDialAt(text, 0);
    }

    private static ParsedDial parseDialAt(SignText text, int dialLineIndex) {
        List<Component> messages = text.getMessages(false);
        if (dialLineIndex >= messages.size()) return null;

        String nameLine = messages.get(dialLineIndex).getString().trim();
        Matcher matcher = DIAL_NAME_PATTERN.matcher(nameLine);
        if (!matcher.matches()) return null;

        String name = matcher.group(1).trim();
        if (name.isEmpty()) return null;

        ParsedDial parsed = new ParsedDial();
        parsed.name = name;

        String next = dialLineIndex + 1 < messages.size() ? messages.get(dialLineIndex + 1).getString().trim() : "";
        if (startsWithIgnoreCase(next, "O:")) {
            parsed.owner = next.substring(2).trim();
        } else if (startsWithIgnoreCase(next, "N:")) {
            String ownerLine = dialLineIndex + 2 < messages.size() ? messages.get(dialLineIndex + 2).getString().trim() : "";
            if (startsWithIgnoreCase(ownerLine, "O:")) {
                parsed.owner = ownerLine.substring(2).trim();
            } else {
                parsed.owner = "";
            }
        } else {
            parsed.owner = "";
        }

        return parsed;
    }

    private static boolean startsWithIgnoreCase(String text, String prefix) {
        return text.length() >= prefix.length() && text.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    private String findDialKey(String dial) {
        for (Map.Entry<String, Marker> entry : data.markers.entrySet()) {
            Marker marker = entry.getValue();
            if (marker != null && dial.equals(marker.dial)) return entry.getKey();
        }
        return null;
    }

    private void clearPending() {
        pending = null;
    }

    private boolean ensureLoaded() {
        if (outputFile == null) {
            error("No JSON selected. Put a file in meteor-client/dials/ and select it.");
            return false;
        }

        if (data != null && data.markers != null) return true;
        return loadData();
    }

    private boolean loadData() {
        if (outputFile == null) return false;

        if (!outputFile.exists()) {
            data = new WarpFile();
            data.group = stripExtension(outputFile.getName());
            data.markers = new LinkedHashMap<>();
            nextIndex = 1;
            return saveData();
        }

        try (Reader reader = new FileReader(outputFile, StandardCharsets.UTF_8)) {
            data = GSON.fromJson(reader, WarpFile.class);
        } catch (IOException e) {
            MeteorClient.LOG.error("Failed to read dials JSON", e);
            error("Failed to read %s.", outputFile.getName());
            data = null;
            return false;
        }

        if (data == null) data = new WarpFile();
        if (data.group == null || data.group.isBlank()) data.group = stripExtension(outputFile.getName());
        if (data.markers == null) data.markers = new LinkedHashMap<>();

        nextIndex = 1;
        for (String key : data.markers.keySet()) {
            try {
                nextIndex = Math.max(nextIndex, Integer.parseInt(key) + 1);
            } catch (NumberFormatException ignored) {
            }
        }

        info("Loaded %d markers from %s (next index %d).", data.markers.size(), outputFile.getName(), nextIndex);
        return true;
    }

    private boolean saveData() {
        if (outputFile == null || data == null) return false;

        try {
            File parent = outputFile.getParentFile();
            if (parent != null) parent.mkdirs();
            try (Writer writer = new FileWriter(outputFile, StandardCharsets.UTF_8)) {
                GSON.toJson(data, writer);
            }
            return true;
        } catch (IOException e) {
            MeteorClient.LOG.error("Failed to write dials JSON", e);
            error("Failed to save %s.", outputFile.getName());
            return false;
        }
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private record PendingDuplicate(String indexKey, String dialName, BlockPos signPos, ParsedDial parsed) {}

    private static class ParsedDial {
        String name;
        String owner;
    }

    private static class WarpFile {
        String group;
        Map<String, Marker> markers;
    }

    private static class Marker {
        String label;
        String desc;
        String x;
        String y;
        String z;
        String dial;
    }
}
