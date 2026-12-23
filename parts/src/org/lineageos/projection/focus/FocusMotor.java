//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

/**
 * The small part of the focus motor that the search needs.
 *
 * <p>This is deliberately free of Android and sysfs dependencies so the search
 * can be exercised against a scripted motor on the host.
 */
public interface FocusMotor {
    /** State reported by the motor after a move or at startup. */
    final class State {
        public final int position;
        public final boolean atUpEdge;
        public final boolean atDownEdge;
        public final boolean valid;

        public State(int position, boolean atUpEdge, boolean atDownEdge, boolean valid) {
            this.position = position;
            this.atUpEdge = atUpEdge;
            this.atDownEdge = atDownEdge;
            this.valid = valid;
        }

        public static State invalid() {
            return new State(0, false, false, false);
        }

        public boolean atAnyEdge() {
            return atUpEdge || atDownEdge;
        }
    }

    /** Reads the current position and edge latches. */
    State readState();

    /** Writes one stock autofocus command without waiting for completion. */
    boolean move(boolean up, int steps);

    /**
     * Queues one stock autofocus move and waits until it completes.
     *
     * @param up true to move the lens up, false to move it down
     * @param steps 1..18 motor steps; the caller and implementation both enforce the limit
     * @param timeoutMs maximum time to wait for the move to settle
     * @return true when the command completed or an edge stopped it
     */
    boolean moveAndWait(boolean up, int steps, long timeoutMs);

    /** Stops movement and clears pending commands (stock command 0x300). */
    boolean flush();
}
