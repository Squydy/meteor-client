/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.misc;

import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import meteordevelopment.meteorclient.utils.misc.input.GlfwKeyConversion;
import meteordevelopment.meteorclient.utils.misc.input.Input;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.lwjgl.sdl.SDLScancode;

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

    private static class LegacyMappings {
        private static final Int2IntMap KEY = new Int2IntOpenHashMap();

        static {
            KEY.defaultReturnValue(InputConstants.UNKNOWN.getValue());

            KEY.put(32, InputConstants.KEY_SPACE);
            KEY.put(39, InputConstants.KEY_APOSTROPHE);
            KEY.put(44, InputConstants.KEY_COMMA);
            KEY.put(45, InputConstants.KEY_MINUS);
            KEY.put(46, InputConstants.KEY_PERIOD);
            KEY.put(47, InputConstants.KEY_SLASH);
            KEY.put(48, InputConstants.KEY_0);
            KEY.put(49, InputConstants.KEY_1);
            KEY.put(50, InputConstants.KEY_2);
            KEY.put(51, InputConstants.KEY_3);
            KEY.put(52, InputConstants.KEY_4);
            KEY.put(53, InputConstants.KEY_5);
            KEY.put(54, InputConstants.KEY_6);
            KEY.put(55, InputConstants.KEY_7);
            KEY.put(56, InputConstants.KEY_8);
            KEY.put(57, InputConstants.KEY_9);
            KEY.put(59, InputConstants.KEY_SEMICOLON);
            KEY.put(61, InputConstants.KEY_EQUALS);
            KEY.put(65, InputConstants.KEY_A);
            KEY.put(66, InputConstants.KEY_B);
            KEY.put(67, InputConstants.KEY_C);
            KEY.put(68, InputConstants.KEY_D);
            KEY.put(69, InputConstants.KEY_E);
            KEY.put(70, InputConstants.KEY_F);
            KEY.put(71, InputConstants.KEY_G);
            KEY.put(72, InputConstants.KEY_H);
            KEY.put(73, InputConstants.KEY_I);
            KEY.put(74, InputConstants.KEY_J);
            KEY.put(75, InputConstants.KEY_K);
            KEY.put(76, InputConstants.KEY_L);
            KEY.put(77, InputConstants.KEY_M);
            KEY.put(78, InputConstants.KEY_N);
            KEY.put(79, InputConstants.KEY_O);
            KEY.put(80, InputConstants.KEY_P);
            KEY.put(81, InputConstants.KEY_Q);
            KEY.put(82, InputConstants.KEY_R);
            KEY.put(83, InputConstants.KEY_S);
            KEY.put(84, InputConstants.KEY_T);
            KEY.put(85, InputConstants.KEY_U);
            KEY.put(86, InputConstants.KEY_V);
            KEY.put(87, InputConstants.KEY_W);
            KEY.put(88, InputConstants.KEY_X);
            KEY.put(89, InputConstants.KEY_Y);
            KEY.put(90, InputConstants.KEY_Z);
            KEY.put(91, InputConstants.KEY_LBRACKET);
            KEY.put(92, InputConstants.KEY_BACKSLASH);
            KEY.put(93, InputConstants.KEY_RBRACKET);
            KEY.put(96, InputConstants.KEY_GRAVE);
            KEY.put(161, SDLScancode.SDL_SCANCODE_NONUSBACKSLASH); // WORLD_1 -> key.keyboard.world.1
            KEY.put(162, SDLScancode.SDL_SCANCODE_NONUSHASH);      // WORLD_2 -> key.keyboard.world.2
            KEY.put(256, InputConstants.KEY_ESCAPE);
            KEY.put(257, InputConstants.KEY_RETURN);
            KEY.put(258, InputConstants.KEY_TAB);
            KEY.put(259, InputConstants.KEY_BACKSPACE);
            KEY.put(260, InputConstants.KEY_INSERT);
            KEY.put(261, InputConstants.KEY_DELETE);
            KEY.put(262, InputConstants.KEY_RIGHT);
            KEY.put(263, InputConstants.KEY_LEFT);
            KEY.put(264, InputConstants.KEY_DOWN);
            KEY.put(265, InputConstants.KEY_UP);
            KEY.put(266, InputConstants.KEY_PAGEUP);
            KEY.put(267, InputConstants.KEY_PAGEDOWN);
            KEY.put(268, InputConstants.KEY_HOME);
            KEY.put(269, InputConstants.KEY_END);
            KEY.put(280, InputConstants.KEY_CAPSLOCK);
            KEY.put(281, InputConstants.KEY_SCROLLLOCK);
            KEY.put(282, InputConstants.KEY_NUMLOCK);
            KEY.put(283, InputConstants.KEY_PRINTSCREEN);
            KEY.put(284, InputConstants.KEY_PAUSE);
            KEY.put(290, InputConstants.KEY_F1);
            KEY.put(291, InputConstants.KEY_F2);
            KEY.put(292, InputConstants.KEY_F3);
            KEY.put(293, InputConstants.KEY_F4);
            KEY.put(294, InputConstants.KEY_F5);
            KEY.put(295, InputConstants.KEY_F6);
            KEY.put(296, InputConstants.KEY_F7);
            KEY.put(297, InputConstants.KEY_F8);
            KEY.put(298, InputConstants.KEY_F9);
            KEY.put(299, InputConstants.KEY_F10);
            KEY.put(300, InputConstants.KEY_F11);
            KEY.put(301, InputConstants.KEY_F12);
            KEY.put(302, InputConstants.KEY_F13);
            KEY.put(303, InputConstants.KEY_F14);
            KEY.put(304, InputConstants.KEY_F15);
            KEY.put(305, InputConstants.KEY_F16);
            KEY.put(306, InputConstants.KEY_F17);
            KEY.put(307, InputConstants.KEY_F18);
            KEY.put(308, InputConstants.KEY_F19);
            KEY.put(309, InputConstants.KEY_F20);
            KEY.put(310, InputConstants.KEY_F21);
            KEY.put(311, InputConstants.KEY_F22);
            KEY.put(312, InputConstants.KEY_F23);
            KEY.put(313, InputConstants.KEY_F24);
            // 314 (F25): no SDL scancode
            KEY.put(320, InputConstants.KEY_NUMPAD0);
            KEY.put(321, InputConstants.KEY_NUMPAD1);
            KEY.put(322, InputConstants.KEY_NUMPAD2);
            KEY.put(323, InputConstants.KEY_NUMPAD3);
            KEY.put(324, InputConstants.KEY_NUMPAD4);
            KEY.put(325, InputConstants.KEY_NUMPAD5);
            KEY.put(326, InputConstants.KEY_NUMPAD6);
            KEY.put(327, InputConstants.KEY_NUMPAD7);
            KEY.put(328, InputConstants.KEY_NUMPAD8);
            KEY.put(329, InputConstants.KEY_NUMPAD9);
            KEY.put(330, SDLScancode.SDL_SCANCODE_KP_PERIOD); // KP_DECIMAL is the numpad "." key, not 26.3's keypad.decimal (220)
            KEY.put(331, SDLScancode.SDL_SCANCODE_KP_DIVIDE);
            KEY.put(332, InputConstants.KEY_MULTIPLY);
            KEY.put(333, SDLScancode.SDL_SCANCODE_KP_MINUS);
            KEY.put(334, InputConstants.KEY_ADD);
            KEY.put(335, InputConstants.KEY_NUMPADENTER);
            KEY.put(336, InputConstants.KEY_NUMPADEQUALS);
            KEY.put(340, InputConstants.KEY_LSHIFT);
            KEY.put(341, InputConstants.KEY_LCONTROL);
            KEY.put(342, InputConstants.KEY_LALT);
            KEY.put(343, InputConstants.KEY_LGUI);
            KEY.put(344, InputConstants.KEY_RSHIFT);
            KEY.put(345, InputConstants.KEY_RCONTROL);
            KEY.put(346, InputConstants.KEY_RALT);
            KEY.put(347, InputConstants.KEY_RGUI);
            KEY.put(348, SDLScancode.SDL_SCANCODE_APPLICATION); // MENU is the context-menu key, not 26.3's key.keyboard.menu (118)
        }

        private static int translateMouse(int glfwMouse) {
            // SDLMouse defines up to 5
            // InputConstants defines up to 8
            // Windows & macOS support only 5
            // some linux distros go up to 48
            // i don't care
            // GLFW numbers right before middle (0 left, 1 right, 2 middle), SDL the other way round
            return switch (glfwMouse) {
                case 1 -> InputConstants.MOUSE_BUTTON_RIGHT;
                case 2 -> InputConstants.MOUSE_BUTTON_MIDDLE;
                default -> glfwMouse + 1;
            };
        }

        private static int translateModifiers(int glfwMods) {
            int mods = 0;
            if ((glfwMods & 0x01) != 0) mods |= InputConstants.MOD_SHIFT;
            if ((glfwMods & 0x02) != 0) mods |= InputConstants.MOD_CONTROL;
            if ((glfwMods & 0x04) != 0) mods |= InputConstants.MOD_ALT;
            if ((glfwMods & 0x08) != 0) mods |= InputConstants.MOD_SUPER;
            if ((glfwMods & 0x10) != 0) mods |= InputConstants.MOD_CAPS_LOCK;
            if ((glfwMods & 0x20) != 0) mods |= InputConstants.MOD_NUM_LOCK;
            return mods;
        }
    }
}
