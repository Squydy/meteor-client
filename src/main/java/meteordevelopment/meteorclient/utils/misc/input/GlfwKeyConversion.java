/*
 * This file is part of the Meteor Client distribution (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 */

package meteordevelopment.meteorclient.utils.misc.input;

import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;

/**
 * Converts legacy GLFW key/mouse/modifier values (pre-Minecraft 26.3) to SDL values.
 * Minecraft 26.3 replaced GLFW with SDL3; raw integer keybinds saved before that change
 * must be remapped or they resolve to the wrong keys (e.g. GLFW T=84 → SDL keypad /).
 */
public final class GlfwKeyConversion {
    private static final Int2IntOpenHashMap KEYS = new Int2IntOpenHashMap(128);
    private static final Int2IntOpenHashMap MOUSE = new Int2IntOpenHashMap(8);

    static {
        KEYS.defaultReturnValue(Integer.MIN_VALUE);
        MOUSE.defaultReturnValue(Integer.MIN_VALUE);

        // Letters / digits / punctuation (GLFW → SDL scancode)
        KEYS.put(32, 44);   // SPACE
        KEYS.put(39, 52);   // APOSTROPHE
        KEYS.put(44, 54);   // COMMA
        KEYS.put(45, 45);   // MINUS (same)
        KEYS.put(46, 55);   // PERIOD
        KEYS.put(47, 56);   // SLASH
        KEYS.put(48, 39);   // 0
        KEYS.put(49, 30);   // 1
        KEYS.put(50, 31);   // 2
        KEYS.put(51, 32);   // 3
        KEYS.put(52, 33);   // 4
        KEYS.put(53, 34);   // 5
        KEYS.put(54, 35);   // 6
        KEYS.put(55, 36);   // 7
        KEYS.put(56, 37);   // 8
        KEYS.put(57, 38);   // 9
        KEYS.put(59, 51);   // SEMICOLON
        KEYS.put(61, 46);   // EQUALS
        KEYS.put(65, 4);    // A
        KEYS.put(66, 5);    // B
        KEYS.put(67, 6);    // C
        KEYS.put(68, 7);    // D
        KEYS.put(69, 8);    // E
        KEYS.put(70, 9);    // F
        KEYS.put(71, 10);   // G
        KEYS.put(72, 11);   // H
        KEYS.put(73, 12);   // I
        KEYS.put(74, 13);   // J
        KEYS.put(75, 14);   // K
        KEYS.put(76, 15);   // L
        KEYS.put(77, 16);   // M
        KEYS.put(78, 17);   // N
        KEYS.put(79, 18);   // O
        KEYS.put(80, 19);   // P
        KEYS.put(81, 20);   // Q
        KEYS.put(82, 21);   // R
        KEYS.put(83, 22);   // S
        KEYS.put(84, 23);   // T
        KEYS.put(85, 24);   // U
        KEYS.put(86, 25);   // V
        KEYS.put(87, 26);   // W
        KEYS.put(88, 27);   // X
        KEYS.put(89, 28);   // Y
        KEYS.put(90, 29);   // Z
        KEYS.put(91, 47);   // LBRACKET
        KEYS.put(92, 49);   // BACKSLASH
        KEYS.put(93, 48);   // RBRACKET
        KEYS.put(96, 53);   // GRAVE

        // Function / navigation / locks
        KEYS.put(256, 41);  // ESCAPE
        KEYS.put(257, 40);  // ENTER
        KEYS.put(258, 43);  // TAB
        KEYS.put(259, 42);  // BACKSPACE
        KEYS.put(260, 73);  // INSERT
        KEYS.put(261, 76);  // DELETE
        KEYS.put(262, 79);  // RIGHT
        KEYS.put(263, 80);  // LEFT
        KEYS.put(264, 81);  // DOWN
        KEYS.put(265, 82);  // UP
        KEYS.put(266, 75);  // PAGE_UP
        KEYS.put(267, 78);  // PAGE_DOWN
        KEYS.put(268, 74);  // HOME
        KEYS.put(269, 77);  // END
        KEYS.put(280, 57);  // CAPS_LOCK
        KEYS.put(281, 71);  // SCROLL_LOCK
        KEYS.put(282, 83);  // NUM_LOCK
        KEYS.put(283, 70);  // PRINT_SCREEN
        KEYS.put(284, 72);  // PAUSE

        // F1-F24
        KEYS.put(290, 58);
        KEYS.put(291, 59);
        KEYS.put(292, 60);
        KEYS.put(293, 61);
        KEYS.put(294, 62);
        KEYS.put(295, 63);
        KEYS.put(296, 64);
        KEYS.put(297, 65);
        KEYS.put(298, 66);
        KEYS.put(299, 67);
        KEYS.put(300, 68);
        KEYS.put(301, 69);
        KEYS.put(302, 104);
        KEYS.put(303, 105);
        KEYS.put(304, 106);
        KEYS.put(305, 107);
        KEYS.put(306, 108);
        KEYS.put(307, 109);
        KEYS.put(308, 110);
        KEYS.put(309, 111);
        KEYS.put(310, 112);
        KEYS.put(311, 113);
        KEYS.put(312, 114);
        KEYS.put(313, 115);

        // Keypad
        KEYS.put(320, 98);  // KP_0
        KEYS.put(321, 89);  // KP_1
        KEYS.put(322, 90);  // KP_2
        KEYS.put(323, 91);  // KP_3
        KEYS.put(324, 92);  // KP_4
        KEYS.put(325, 93);  // KP_5
        KEYS.put(326, 94);  // KP_6
        KEYS.put(327, 95);  // KP_7
        KEYS.put(328, 96);  // KP_8
        KEYS.put(329, 97);  // KP_9
        KEYS.put(330, 99);  // KP_DECIMAL (SDL KP_PERIOD)
        KEYS.put(331, 84);  // KP_DIVIDE
        KEYS.put(332, 85);  // KP_MULTIPLY
        KEYS.put(333, 86);  // KP_SUBTRACT
        KEYS.put(334, 87);  // KP_ADD
        KEYS.put(335, 88);  // KP_ENTER
        KEYS.put(336, 103); // KP_EQUAL

        // Modifiers
        KEYS.put(340, 225); // LSHIFT
        KEYS.put(341, 224); // LCONTROL
        KEYS.put(342, 226); // LALT
        KEYS.put(343, 227); // LSUPER → LGUI
        KEYS.put(344, 229); // RSHIFT
        KEYS.put(345, 228); // RCONTROL
        KEYS.put(346, 230); // RALT
        KEYS.put(347, 231); // RSUPER → RGUI

        // Mouse: GLFW is 0-based, SDL is 1-based
        MOUSE.put(0, InputConstants.MOUSE_BUTTON_LEFT);
        MOUSE.put(1, InputConstants.MOUSE_BUTTON_RIGHT);
        MOUSE.put(2, InputConstants.MOUSE_BUTTON_MIDDLE);
        MOUSE.put(3, InputConstants.MOUSE_BUTTON_4);
        MOUSE.put(4, InputConstants.MOUSE_BUTTON_5);
        MOUSE.put(5, InputConstants.MOUSE_BUTTON_6);
        MOUSE.put(6, InputConstants.MOUSE_BUTTON_7);
        MOUSE.put(7, InputConstants.MOUSE_BUTTON_8);
    }

    private GlfwKeyConversion() {
    }

    public static int convertKey(int glfwKey) {
        if (glfwKey == -1) return InputConstants.UNKNOWN.getValue();
        int mapped = KEYS.get(glfwKey);
        return mapped == Integer.MIN_VALUE ? glfwKey : mapped;
    }

    public static int convertMouse(int glfwButton) {
        int mapped = MOUSE.get(glfwButton);
        return mapped == Integer.MIN_VALUE ? glfwButton + 1 : mapped;
    }

    /** Converts a GLFW modifier bitfield to an SDL modifier bitfield. */
    public static int convertModifiers(int glfwMods) {
        int sdl = 0;
        if ((glfwMods & 0x0001) != 0) sdl |= InputConstants.MOD_SHIFT;      // GLFW_MOD_SHIFT
        if ((glfwMods & 0x0002) != 0) sdl |= InputConstants.MOD_CONTROL;    // GLFW_MOD_CONTROL
        if ((glfwMods & 0x0004) != 0) sdl |= InputConstants.MOD_ALT;        // GLFW_MOD_ALT
        if ((glfwMods & 0x0008) != 0) sdl |= InputConstants.MOD_SUPER;      // GLFW_MOD_SUPER
        // Caps/Num lock are intentionally dropped — they are toggle states, not chord modifiers
        return sdl;
    }
}
