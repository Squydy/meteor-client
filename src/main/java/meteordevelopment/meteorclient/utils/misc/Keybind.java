/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.misc;

import com.mojang.blaze3d.platform.InputConstants;
import meteordevelopment.meteorclient.utils.misc.input.GlfwKeyConversion;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

import java.util.*;

public class Keybind implements ISerializable<Keybind>, ICopyable<Keybind> {
    /** Sentinel mouse-button values used for scroll-wheel binds (outside SDL button range). */
    public static final int SCROLL_UP = 100;
    public static final int SCROLL_DOWN = 101;

    /** Serialization version: 1 = GLFW-era name keys (may need SDL corruption repair), 2 = post-SDL. */
    private static final int CURRENT_VERSION = 2;

    public enum Modifier {
        SHIFT(InputConstants.MOD_SHIFT),
        CONTROL(InputConstants.MOD_CONTROL),
        ALT(InputConstants.MOD_ALT),
        SUPER(InputConstants.MOD_SUPER),
        ;

        private static final Modifier[] VALUES = values();

        /** Modifier bits that are chord keys — excludes caps/num lock toggle state. */
        public static final int CHORD_MASK = InputConstants.MOD_SHIFT
            | InputConstants.MOD_CONTROL
            | InputConstants.MOD_ALT
            | InputConstants.MOD_SUPER;

        public final int mask;

        Modifier(int mask) {
            this.mask = mask;
        }

        public boolean isKeyPressed() {
            return switch (this) {
                case CONTROL -> Input.isKeyPressed(InputConstants.KEY_LCONTROL) || Input.isKeyPressed(InputConstants.KEY_RCONTROL);
                case SUPER -> Input.isKeyPressed(InputConstants.KEY_LGUI) || Input.isKeyPressed(InputConstants.KEY_RGUI);
                case ALT -> Input.isKeyPressed(InputConstants.KEY_LALT) || Input.isKeyPressed(InputConstants.KEY_RALT);
                case SHIFT -> Input.isKeyPressed(InputConstants.KEY_LSHIFT) || Input.isKeyPressed(InputConstants.KEY_RSHIFT);
            };
        }

        private static EnumSet<Modifier> fromRawValue(int modifiers) {
            var result = EnumSet.noneOf(Modifier.class);
            int chords = modifiers & CHORD_MASK;
            for (var mod : VALUES) {
                if ((mod.mask & chords) != 0) result.add(mod);
            }
            return result;
        }
    }

    public InputConstants.Key key;
    private final EnumSet<Modifier> modifiers = EnumSet.noneOf(Modifier.class);

    /** How long a scroll counts as held for binds that are checked with {@link #isPressed()}. */
    private static final long SCROLL_HOLD_MS = 1500;
    private static int lastScrollButton;
    private static long lastScrollTime;

    private Keybind(InputConstants.Key key, Collection<Modifier> modifiers) {
        this.key = key;
        this.modifiers.addAll(modifiers);
    }

    public static Keybind none() {
        return new Keybind(InputConstants.UNKNOWN, Set.of());
    }

    public static Keybind fromKey(InputConstants.Key key) {
        return new Keybind(key, Set.of());
    }

    public static Keybind fromKey(int key) {
        return fromKey(keyboard(key));
    }

    public static Keybind fromKeys(InputConstants.Key key, Collection<Modifier> modifiers) {
        return new Keybind(key, modifiers);
    }

    public static Keybind fromKeys(InputConstants.Key key, Modifier... modifiers) {
        return fromKeys(key, Arrays.asList(modifiers));
    }

    public static Keybind fromKeys(int key, int modifiers) {
        return fromKeys(keyboard(key), Modifier.fromRawValue(modifiers));
    }

    public static Keybind fromButton(int button) {
        return fromKey(mouse(button));
    }

    public static Keybind fromScroll(boolean up) {
        return fromButton(up ? SCROLL_UP : SCROLL_DOWN);
    }

    /** Chord modifiers currently held. Scroll events do not carry this mask themselves. */
    public static int getHeldModifiers() {
        int mods = 0;
        if (Input.isKeyPressed(InputConstants.KEY_LSHIFT) || Input.isKeyPressed(InputConstants.KEY_RSHIFT)) mods |= InputConstants.MOD_SHIFT;
        if (Input.isKeyPressed(InputConstants.KEY_LCONTROL) || Input.isKeyPressed(InputConstants.KEY_RCONTROL)) mods |= InputConstants.MOD_CONTROL;
        if (Input.isKeyPressed(InputConstants.KEY_LALT) || Input.isKeyPressed(InputConstants.KEY_RALT)) mods |= InputConstants.MOD_ALT;
        if (Input.isKeyPressed(InputConstants.KEY_LGUI) || Input.isKeyPressed(InputConstants.KEY_RGUI)) mods |= InputConstants.MOD_SUPER;
        return mods;
    }

    public static void noteScroll(double amount) {
        if (amount == 0) return;
        lastScrollButton = amount > 0 ? SCROLL_UP : SCROLL_DOWN;
        lastScrollTime = System.currentTimeMillis();
    }

    public boolean isSet() {
        return !key.equals(InputConstants.UNKNOWN);
    }

    public boolean isKey() {
        return key.getType() != InputConstants.Type.MOUSE;
    }

    public boolean isScroll() {
        return key.getType() == InputConstants.Type.MOUSE
            && (key.getValue() == SCROLL_UP || key.getValue() == SCROLL_DOWN);
    }

    public boolean hasMods() {
        return !modifiers.isEmpty();
    }

    public int getValue() {
        return key.getValue();
    }

    public void set(InputConstants.Key key, Collection<Modifier> modifiers) {
        this.key = key;
        this.modifiers.clear();
        this.modifiers.addAll(modifiers);
    }

    public void set(InputConstants.Key key, Modifier... modifiers) {
        set(key, Arrays.asList(modifiers));
    }

    public void set(boolean isKey, int value, int modifiers) {
        set(isKey ? keyboard(value) : mouse(value), isKey ? Modifier.fromRawValue(modifiers) : Set.of());
    }

    @Override
    public Keybind set(Keybind value) {
        set(value.key, value.modifiers);

        return this;
    }

    public void reset() {
        set(InputConstants.UNKNOWN, Set.of());
    }

    public boolean canBindTo(InputConstants.Key key, Collection<Modifier> modifiers) {
        if (key.getType() != InputConstants.Type.MOUSE) {
            if (!modifiers.isEmpty() && isKeyMod(key)) return false;
            return !key.equals(InputConstants.UNKNOWN) && !key.equals(keyboard(InputConstants.KEY_ESCAPE));
        }

        int button = key.getValue();
        if (button == SCROLL_UP || button == SCROLL_DOWN) return true;

        return !key.equals(mouse(InputConstants.MOUSE_BUTTON_LEFT)) && !key.equals(mouse(InputConstants.MOUSE_BUTTON_RIGHT));
    }

    public boolean canBindTo(boolean isKey, int value, int modifiers) {
        return canBindTo(isKey ? keyboard(value) : mouse(value), isKey ? Modifier.fromRawValue(modifiers) : Set.of());
    }

    public boolean matches(InputConstants.Key key, Set<Modifier> modifiers) {
        if (!isSet() || !this.key.equals(key)) return false;
        // Scroll isn't a held key, so a plain scroll and Shift+Scroll must stay distinct.
        // Keyboard binds without modifiers still match while a modifier is held; binds that do
        // have modifiers take precedence, see Modules#onAction.
        if (isScroll()) return this.modifiers.equals(modifiers);
        return !hasMods() || this.modifiers.equals(modifiers);
    }

    public boolean matches(boolean isKey, int value, int modifiers) {
        return matches(isKey ? keyboard(value) : mouse(value), isKey ? Modifier.fromRawValue(modifiers) : Set.of());
    }

    public boolean matches(KeyEvent input) {
        return matches(InputConstants.getKey(input), Modifier.fromRawValue(input.modifiers()));
    }

    public boolean matches(MouseButtonInfo input) {
        return matches(mouse(input.button()), Set.of());
    }

    public boolean matchesScroll(double amount) {
        if (!isScroll() || amount == 0) return false;
        return matches(false, amount > 0 ? SCROLL_UP : SCROLL_DOWN, getHeldModifiers());
    }

    public boolean isPressed() {
        if (isScroll()) {
            if (key.getValue() != lastScrollButton) return false;
            if (System.currentTimeMillis() - lastScrollTime > SCROLL_HOLD_MS) return false;
            return modifiers.equals(Modifier.fromRawValue(getHeldModifiers()));
        }
        if (key.getType() == InputConstants.Type.MOUSE) return Input.isButtonPressed(key.getValue());

        return modifiersPressed() && Input.isKeyPressed(key.getValue());
    }

    private boolean modifiersPressed() {
        if (!hasMods()) return true;

        for (Modifier modifier : modifiers) {
            if (!modifier.isKeyPressed()) return false;
        }

        return true;
    }

    private boolean isKeyMod(InputConstants.Key key) {
        int value = key.getValue();
        return value >= InputConstants.KEY_LCONTROL && value <= InputConstants.KEY_RGUI;
    }

    @Override
    public Keybind copy() {
        return new Keybind(key, modifiers);
    }

    @Override
    public String toString() {
        if (!isSet()) return "None";
        if (isScroll()) return key.getValue() == SCROLL_UP ? "Scroll Up" : "Scroll Down";
        if (key.getType() == InputConstants.Type.MOUSE) return key.getDisplayName().getString();
        if (modifiers.isEmpty()) return key.getDisplayName().getString();

        StringBuilder label = new StringBuilder();
        if (modifiers.contains(Modifier.CONTROL)) label.append("Ctrl + ");
        if (modifiers.contains(Modifier.SUPER)) label.append("Cmd + ");
        if (modifiers.contains(Modifier.ALT)) label.append("Alt + ");
        if (modifiers.contains(Modifier.SHIFT)) label.append("Shift + ");
        label.append(key.getDisplayName().getString());

        return label.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Keybind keybind = (Keybind) o;
        return key.equals(keybind.key) && modifiers.equals(keybind.modifiers);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, modifiers);
    }

    // Serialization

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();

        tag.putInt("version", CURRENT_VERSION);
        tag.putString("key", key.getName());

        ListTag modifiersTag = new ListTag();
        for (Modifier modifier : modifiers) {
            modifiersTag.add(StringTag.valueOf(modifier.name()));
        }
        tag.put("modifiers", modifiersTag);

        return tag;
    }

    @Override
    public Keybind fromTag(CompoundTag tag) {
        if (tag.contains("key")) {
            // Name format: key name + modifier enum names
            int version = tag.getIntOr("version", 1);
            try {
                key = InputConstants.getKey(tag.getStringOr("key", ""));
            } catch (IllegalArgumentException e) {
                key = InputConstants.UNKNOWN;
            }

            // Pre-v2 configs may have loaded GLFW ints as SDL scancodes (e.g. T → keypad /).
            // Repair once; v2+ saves are trusted so intentional keypad binds are kept.
            if (version < 2 && key.getType() == InputConstants.Type.KEYBOARD) {
                String name = key.getName();
                if (name.contains("keypad") || name.matches("key\\.keyboard\\.\\d+")) {
                    int fixed = GlfwKeyConversion.convertKey(key.getValue());
                    if (fixed != key.getValue()) key = keyboard(fixed);
                }
            } else if (key.getType() == InputConstants.Type.MOUSE && key.getValue() == 0) {
                // GLFW left click (0) is invalid as an SDL button index
                key = mouse(GlfwKeyConversion.convertMouse(0));
            }

            modifiers.clear();
            ListTag modifiersTag = tag.getListOrEmpty("modifiers");
            for (int i = 0; i < modifiersTag.size(); i++) {
                try {
                    String name = modifiersTag.getStringOr(i, "");
                    // Drop legacy caps/num lock entries — they are toggle states, not chords
                    if (name.equals("CAPS_LOCK") || name.equals("NUM_LOCK")) continue;
                    modifiers.add(Modifier.valueOf(name));
                } catch (IllegalArgumentException _) {
                }
            }
        } else {
            // Legacy format: raw GLFW ints — convert to SDL
            boolean isKey = tag.getBooleanOr("isKey", true);
            int value = tag.getIntOr("value", InputConstants.UNKNOWN.getValue());
            int mods = tag.getIntOr("modifiers", 0);

            if (isKey) {
                value = GlfwKeyConversion.convertKey(value);
                mods = GlfwKeyConversion.convertModifiers(mods);
                set(keyboard(value), Modifier.fromRawValue(mods));
            } else {
                value = GlfwKeyConversion.convertMouse(value);
                set(mouse(value), Set.of());
            }
        }

        return this;
    }

    private static InputConstants.Key keyboard(int key) {
        return InputConstants.Type.KEYBOARD.getOrCreate(key);
    }

    private static InputConstants.Key mouse(int button) {
        return InputConstants.Type.MOUSE.getOrCreate(button);
    }

}
