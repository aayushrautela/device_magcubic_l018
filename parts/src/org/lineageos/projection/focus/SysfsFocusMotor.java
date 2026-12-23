//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Stock sysfs focus motor for the L018.
 *
 * <p>The vendor motor driver exposes one write-only command register and one
 * packed status string:
 *
 * <pre>
 *   motor_ctrl  "&lt;edge_up&gt;&lt;edge_dn&gt;.&lt;step_cur&gt;.&lt;step_inc%10&gt;&lt;limiter&gt;\n"
 * </pre>
 *
 * for example {@code "00.18.01"}. The writes are the stock autofocus commands:
 * {@code 0x100 + steps} upward, {@code 0x200 + steps} downward and
 * {@code 0x300} to flush. The manual-key commands ({@code 0x801}, ...) are
 * deliberately not used here.
 *
 * <p>Do not use the mode-3 encodings ({@code 0x180}/{@code 0x280}) or any
 * {@code motor_ctrl_no_limit} attribute without checking them on the L018
 * hardware first. The normal mode keeps the stock edge protection in effect.
 */
public final class SysfsFocusMotor implements FocusMotor {
    public static final String NODE = "/sys/devices/platform/motor_ctr/motor_ctrl";
    public static final int MAX_STEPS_PER_MOVE = 18;

    private static final int CMD_UP = 0x100;
    private static final int CMD_DOWN = 0x200;
    private static final int CMD_FLUSH = 0x300;
    private static final long POLL_MS = 8;

    private final Path mNode;

    public SysfsFocusMotor() {
        this(Path.of(NODE));
    }

    SysfsFocusMotor(Path node) {
        if (node == null) throw new NullPointerException("node");
        mNode = node;
    }

    @Override
    public State readState() {
        try {
            return parseState(new String(Files.readAllBytes(mNode),
                    StandardCharsets.US_ASCII));
        } catch (IOException | RuntimeException e) {
            return State.invalid();
        }
    }

    @Override
    public boolean move(boolean up, int steps) {
        if (steps < 1 || steps > MAX_STEPS_PER_MOVE) return false;
        return write((up ? CMD_UP : CMD_DOWN) + steps);
    }

    @Override
    public boolean moveAndWait(boolean up, int steps, long timeoutMs) {
        if (steps < 1 || steps > MAX_STEPS_PER_MOVE) return false;
        if (timeoutMs <= 0) return false;
        State before = readState();
        if (!before.valid) return false;
        if (!move(up, steps)) return false;

        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        while (System.nanoTime() < deadline) {
            State state = readState();
            if (!state.valid) return false;
            if ((up && state.atUpEdge) || (!up && state.atDownEdge)) return true;

            int expected = before.position + (up ? steps : -steps);
            if (state.position == expected) return true;
            try {
                Thread.sleep(POLL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    @Override
    public boolean flush() {
        return write(CMD_FLUSH);
    }

    /**
     * Parses the stock {@code motor_ctrl} status layout. The vendor parser
     * requires at least seven bytes and two dots; the two leading bytes are
     * the latched edge flags and the decimal between the dots is the step
     * counter.
     */
    static State parseState(String raw) {
        if (raw == null) return State.invalid();
        String text = raw.trim();
        if (text.length() < 7) return State.invalid();

        int firstDot = text.indexOf('.');
        int secondDot = firstDot < 0 ? -1 : text.indexOf('.', firstDot + 1);
        if (firstDot < 2 || secondDot <= firstDot) return State.invalid();

        boolean atUpEdge = text.charAt(0) == '1';
        boolean atDownEdge = text.charAt(1) == '1';
        int position = 0;
        if (secondDot > firstDot + 1) {
            try {
                position = Integer.parseInt(text.substring(firstDot + 1, secondDot));
            } catch (NumberFormatException e) {
                return State.invalid();
            }
        }
        return new State(position, atUpEdge, atDownEdge, true);
    }

    private boolean write(int value) {
        try (FileOutputStream out = new FileOutputStream(mNode.toFile())) {
            out.write(Integer.toString(value).getBytes(StandardCharsets.US_ASCII));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
