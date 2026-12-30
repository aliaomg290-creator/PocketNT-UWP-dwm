package com.example.pocketnt.runtime

import android.view.KeyEvent

object WindowsKeyMapper {
    fun toVirtualKey(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_DEL -> 0x08          // VK_BACK
        KeyEvent.KEYCODE_TAB -> 0x09          // VK_TAB
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER -> 0x0D // VK_RETURN
        KeyEvent.KEYCODE_SHIFT_LEFT -> 0xA0   // VK_LSHIFT
        KeyEvent.KEYCODE_SHIFT_RIGHT -> 0xA1  // VK_RSHIFT
        KeyEvent.KEYCODE_CTRL_LEFT -> 0xA2    // VK_LCONTROL
        KeyEvent.KEYCODE_CTRL_RIGHT -> 0xA3   // VK_RCONTROL
        KeyEvent.KEYCODE_ALT_LEFT -> 0xA4     // VK_LMENU
        KeyEvent.KEYCODE_ALT_RIGHT -> 0xA5    // VK_RMENU
        KeyEvent.KEYCODE_BREAK -> 0x13        // VK_PAUSE
        KeyEvent.KEYCODE_CAPS_LOCK -> 0x14    // VK_CAPITAL
        KeyEvent.KEYCODE_ESCAPE -> 0x1B       // VK_ESCAPE
        KeyEvent.KEYCODE_SPACE -> 0x20        // VK_SPACE
        KeyEvent.KEYCODE_PAGE_UP -> 0x21      // VK_PRIOR
        KeyEvent.KEYCODE_PAGE_DOWN -> 0x22    // VK_NEXT
        KeyEvent.KEYCODE_MOVE_END -> 0x23     // VK_END
        KeyEvent.KEYCODE_MOVE_HOME -> 0x24    // VK_HOME
        KeyEvent.KEYCODE_DPAD_LEFT -> 0x25    // VK_LEFT
        KeyEvent.KEYCODE_DPAD_UP -> 0x26      // VK_UP
        KeyEvent.KEYCODE_DPAD_RIGHT -> 0x27   // VK_RIGHT
        KeyEvent.KEYCODE_DPAD_DOWN -> 0x28    // VK_DOWN
        KeyEvent.KEYCODE_SYSRQ -> 0x2C        // VK_SNAPSHOT
        KeyEvent.KEYCODE_INSERT -> 0x2D       // VK_INSERT
        KeyEvent.KEYCODE_FORWARD_DEL -> 0x2E  // VK_DELETE
        KeyEvent.KEYCODE_META_LEFT -> 0x5B    // VK_LWIN
        KeyEvent.KEYCODE_META_RIGHT -> 0x5C   // VK_RWIN
        KeyEvent.KEYCODE_MENU -> 0x5D         // VK_APPS
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> 0x30 + (keyCode - KeyEvent.KEYCODE_0)
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 0x41 + (keyCode - KeyEvent.KEYCODE_A)
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> 0x60 + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)
        KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> 0x6A
        KeyEvent.KEYCODE_NUMPAD_ADD -> 0x6B
        KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> 0x6D
        KeyEvent.KEYCODE_NUMPAD_DOT -> 0x6E
        KeyEvent.KEYCODE_NUMPAD_DIVIDE -> 0x6F
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> 0x70 + (keyCode - KeyEvent.KEYCODE_F1)
        KeyEvent.KEYCODE_NUM_LOCK -> 0x90
        KeyEvent.KEYCODE_SCROLL_LOCK -> 0x91
        KeyEvent.KEYCODE_SEMICOLON -> 0xBA
        KeyEvent.KEYCODE_EQUALS -> 0xBB
        KeyEvent.KEYCODE_COMMA -> 0xBC
        KeyEvent.KEYCODE_MINUS -> 0xBD
        KeyEvent.KEYCODE_PERIOD -> 0xBE
        KeyEvent.KEYCODE_SLASH -> 0xBF
        KeyEvent.KEYCODE_GRAVE -> 0xC0
        KeyEvent.KEYCODE_LEFT_BRACKET -> 0xDB
        KeyEvent.KEYCODE_BACKSLASH -> 0xDC
        KeyEvent.KEYCODE_RIGHT_BRACKET -> 0xDD
        KeyEvent.KEYCODE_APOSTROPHE -> 0xDE
        else -> 0
    }
}
