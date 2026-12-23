//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.LongUnaryOperator;

/**
 * Host checks for the pure focus-search and motor-parser code.
 *
 * <p>This is a plain Java main so it can run with javac/java on a workstation
 * without the Android build system:
 *
 * <pre>
 *   javac -d /tmp/projection-tests \
 *     parts/src/org/lineageos/projection/focus/FocusMotor.java \
 *     parts/src/org/lineageos/projection/focus/SysfsFocusMotor.java \
 *     parts/src/org/lineageos/projection/focus/FocusMetric.java \
 *     parts/src/org/lineageos/projection/focus/FocusSearch.java \
 *     parts/tests/src/org/lineageos/projection/focus/FocusSearchHostTest.java
 *   java -cp /tmp/projection-tests org.lineageos.projection.focus.FocusSearchHostTest
 * </pre>
 */
public final class FocusSearchHostTest {
    private static int sPassed;
    private static int sFailed;

    public static void main(String[] args) {
        testFoundOnDownwardHill();
        testFoundAfterInitialDirectionReversal();
        testFlatPicture();
        testNoPictureTimeout();
        testDownEdgeReversal();
        testBothEdgesAtStart();
        testTimeout();
        testCancel();
        testTravelBudget();
        testReturnToBest();
        testReportedPositionIsAuthoritative();
        testFailureReturnsToBest();
        testTimeoutStillReturnsToBest();
        testBudgetStillReturnsToBest();
        testStateParser();
        testMotorCommands();
        testMotorWaitsForReportedPosition();
        testPictureGate();
        testFinalFlushFailureIsReported();

        System.out.println("FocusSearchHostTest: " + sPassed + " passed, " + sFailed + " failed");
        if (sFailed != 0) System.exit(1);
    }

    private static void testFoundOnDownwardHill() {
        FakeMotor motor = new FakeMotor();
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = run(search, motor, peakScore(-54));
        check("downward peak found", result == FocusSearch.Result.FOUND, result);
        check("downward peak state", search.getState() == FocusSearch.State.DONE, search.getState());
        check("downward peak final travel", motor.travel == search.getBestTravel(),
                motor.travel + " vs " + search.getBestTravel());
        check("downward peak no flushes", motor.flushCount >= 2, motor.flushCount);
    }

    private static void testFoundAfterInitialDirectionReversal() {
        FakeMotor motor = new FakeMotor();
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = run(search, motor, peakScore(54));
        check("opposite-side peak found", result == FocusSearch.Result.FOUND, result);
        check("opposite-side peak final travel", motor.travel == search.getBestTravel(),
                motor.travel + " vs " + search.getBestTravel());
        check("opposite-side peak steps", motor.maxStep <= 18, motor.maxStep);
    }

    private static void testFlatPicture() {
        FakeMotor motor = new FakeMotor();
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = run(search, motor, t -> 5_000L);
        check("flat picture result", result == FocusSearch.Result.FLAT, result);
        check("flat picture state", search.getState() == FocusSearch.State.FAILED,
                search.getState());
        check("flat picture returns to best", motor.travel == search.getBestTravel(),
                motor.travel + " vs " + search.getBestTravel());
    }

    private static void testNoPictureTimeout() {
        FakeMotor motor = new FakeMotor();
        FocusSearch.Config cfg = new FocusSearch.Config(
                18, 6, 2, 180, 1, 0, 4, 3, 16, 280, 4, 2, 22_000);
        FocusSearch search = new FocusSearch(motor, cfg);
        search.start();
        check("no picture 1", search.onScore(0) == FocusSearch.Result.RUNNING, search.getResult());
        check("no picture 2", search.onScore(0) == FocusSearch.Result.RUNNING, search.getResult());
        check("no picture 3", search.onScore(0) == FocusSearch.Result.FLAT, search.getResult());
        check("no picture flush", motor.flushCount >= 2, motor.flushCount);
    }

    private static void testDownEdgeReversal() {
        FakeMotor motor = new FakeMotor();
        // The peak lies beyond a working lower edge; the search must reverse
        // instead of writing into the latched stop.
        motor.downStop = -30;
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = run(search, motor, peakScore(-72));
        check("down edge found reachable side", result == FocusSearch.Result.FOUND, result);
        check("down edge no forbidden writes", motor.wrongEdgeWrites == 0,
                motor.wrongEdgeWrites);
        check("down edge supported travel", motor.travel >= motor.downStop,
                motor.travel);
        check("down edge best at or beyond stop",
                search.getBestTravel() <= motor.downStop, search.getBestTravel());
    }

    private static void testBothEdgesAtStart() {
        FakeMotor motor = new FakeMotor();
        motor.upStop = 0;
        motor.downStop = 0;
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = search.start();
        check("both edges result", result == FocusSearch.Result.EDGE, result);
        check("both edges state", search.getState() == FocusSearch.State.FAILED,
                search.getState());
        check("both edges no moves", motor.moveCount == 0, motor.moveCount);
    }

    private static void testTimeout() {
        FakeMotor motor = new FakeMotor();
        MutableClock clock = new MutableClock();
        FocusSearch.Config cfg = new FocusSearch.Config(
                18, 6, 2, 180, 1, 0, 4, 3, 16, 280, 4, 100, 100);
        FocusSearch search = new FocusSearch(motor, cfg, clock, null);
        search.start();
        clock.now = 150;
        FocusSearch.Result result = search.onScore(5_000);
        check("timeout result", result == FocusSearch.Result.TIMEOUT, result);
        check("timeout state", search.getState() == FocusSearch.State.FAILED,
                search.getState());
        check("timeout flush", motor.flushCount >= 2, motor.flushCount);
    }

    private static void testCancel() {
        FakeMotor motor = new FakeMotor();
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        search.start();
        search.cancel();
        check("cancel result", search.getResult() == FocusSearch.Result.CANCELLED,
                search.getResult());
        check("cancel state", search.getState() == FocusSearch.State.FAILED,
                search.getState());
        check("cancel flush", motor.flushCount >= 2, motor.flushCount);
    }

    private static void testTravelBudget() {
        FakeMotor motor = new FakeMotor();
        FocusSearch search = new FocusSearch(motor, config(18, 22_000));
        FocusSearch.Result result = run(search, motor, peakScore(-90));
        check("budget result", result == FocusSearch.Result.BUDGET, result);
        check("budget travel", motor.moveCount == 1 && motor.travel == -18,
                motor.moveCount + "/" + motor.travel);
    }

    private static void testReturnToBest() {
        FakeMotor motor = new FakeMotor();
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = run(search, motor, peakScore(-36));
        check("return-to-best result", result == FocusSearch.Result.FOUND, result);
        check("return-to-best travel", motor.travel == -36, motor.travel);
        check("return-to-best position", search.getBestTravel() == -36,
                search.getBestTravel());
    }

    private static void testReportedPositionIsAuthoritative() {
        FakeMotor motor = new FakeMotor();
        motor.backstep = 3;
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = run(search, motor, peakScore(-36));
        check("reported position peak found", result == FocusSearch.Result.FOUND, result);
        check("reported position tracked", search.getTravel() == motor.travel,
                search.getTravel() + " vs " + motor.travel);
    }

    private static void testFailureReturnsToBest() {
        FakeMotor motor = new FakeMotor();
        MutableClock clock = new MutableClock();
        FocusSearch.Config cfg = new FocusSearch.Config(
                18, 6, 2, 180, 1, 0, 4, 3, 16, 280, 4, 100, 100);
        FocusSearch search = new FocusSearch(motor, cfg, clock, null);
        search.start();
        search.onScore(5_000);
        check("failure setup moved", motor.travel == -18, motor.travel);
        clock.now = 150;
        check("failure result", search.onScore(5_000) == FocusSearch.Result.TIMEOUT,
                search.getResult());
        check("failure returns to best", motor.travel == search.getBestTravel(),
                motor.travel + " vs " + search.getBestTravel());
    }

    private static void testTimeoutStillReturnsToBest() {
        FakeMotor motor = new FakeMotor();
        MutableClock clock = new MutableClock();
        FocusSearch.Config cfg = new FocusSearch.Config(
                18, 6, 2, 180, 1, 0, 4, 3, 16, 280, 4, 100, 100);
        FocusSearch search = new FocusSearch(motor, cfg, clock, null);
        search.start();
        search.onScore(5_000);
        clock.now = 150;
        check("timeout return result",
                search.onScore(5_000) == FocusSearch.Result.TIMEOUT, search.getResult());
        check("timeout return position", motor.travel == search.getBestTravel(),
                motor.travel + " vs " + search.getBestTravel());
    }

    private static void testBudgetStillReturnsToBest() {
        FakeMotor motor = new FakeMotor();
        FocusSearch.Config cfg = new FocusSearch.Config(
                18, 6, 2, 18, 1, 0, 4, 3, 16, 280, 4, 100, 22_000);
        FocusSearch search = new FocusSearch(motor, cfg);
        search.start();
        check("budget return baseline", search.onScore(5_000) == FocusSearch.Result.RUNNING,
                search.getResult());
        check("budget return result",
                search.onScore(5_000) == FocusSearch.Result.BUDGET, search.getResult());
        check("budget return position", motor.travel == search.getBestTravel(),
                motor.travel + " vs " + search.getBestTravel());
    }

    private static void testStateParser() {
        checkState("00.18.01", 18, false, false, true);
        checkState("10.05.23\n", 5, true, false, true);
        checkState("01.00.10", 0, false, true, true);
        checkState("11.99.99", 99, true, true, true);
        checkState("00.18", 0, false, false, false);
        checkState("0000000", 0, false, false, false);
        checkState("00.abc.01", 0, false, false, false);
        checkState("0.18.01", 0, false, false, false);
        checkState(null, 0, false, false, false);
    }

    private static void testMotorCommands() {
        Path node = null;
        try {
            node = Files.createTempFile("projection-motor-", ".txt");
            SysfsFocusMotor motor = new SysfsFocusMotor(node);
            check("motor up", motor.move(true, 18), "up write");
            check("motor up encoding", "274".equals(Files.readString(node, StandardCharsets.US_ASCII)),
                    Files.readString(node, StandardCharsets.US_ASCII));
            check("motor down", motor.move(false, 6), "down write");
            check("motor down encoding", "518".equals(Files.readString(node, StandardCharsets.US_ASCII)),
                    Files.readString(node, StandardCharsets.US_ASCII));
            check("motor flush", motor.flush(), "flush write");
            check("motor flush encoding", "768".equals(Files.readString(node, StandardCharsets.US_ASCII)),
                    Files.readString(node, StandardCharsets.US_ASCII));
            check("motor rejects zero", !motor.move(true, 0), "zero steps");
            check("motor rejects 19", !motor.move(true, 19), "nineteen steps");
        } catch (IOException e) {
            check("motor temporary file", false, e.toString());
        } finally {
            if (node != null) {
                try {
                    Files.deleteIfExists(node);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void testMotorWaitsForReportedPosition() {
        Path node = null;
        Thread updater = null;
        try {
            node = Files.createTempFile("projection-motor-wait-", ".txt");
            Files.writeString(node, "00.18.01", StandardCharsets.US_ASCII);
            final Path status = node;
            updater = new Thread(() -> {
                long deadline = System.nanoTime() + 500_000_000L;
                while (System.nanoTime() < deadline) {
                    try {
                        if ("274".equals(Files.readString(status, StandardCharsets.US_ASCII))) {
                            Files.writeString(status, "00.36.01", StandardCharsets.US_ASCII);
                            return;
                        }
                        Thread.sleep(2);
                    } catch (IOException | InterruptedException e) {
                        return;
                    }
                }
            });
            updater.start();
            SysfsFocusMotor motor = new SysfsFocusMotor(node);
            check("motor wait reports completion", motor.moveAndWait(true, 18, 400),
                    "moveAndWait");
            checkState(Files.readString(node, StandardCharsets.US_ASCII),
                    36, false, false, true);
        } catch (IOException e) {
            check("motor wait temporary file", false, e.toString());
        } finally {
            if (updater != null) {
                try {
                    updater.join(600);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (node != null) {
                try {
                    Files.deleteIfExists(node);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void testPictureGate() {
        byte[] black = new byte[FocusMetric.WIDTH * FocusMetric.HEIGHT];
        check("black frame rejected", !FocusMetric.hasUsablePicture(black), "black");

        byte[] pattern = new byte[FocusMetric.WIDTH * FocusMetric.HEIGHT];
        for (int y = 0; y < FocusMetric.HEIGHT; y++) {
            for (int x = 0; x < FocusMetric.WIDTH; x++) {
                pattern[y * FocusMetric.WIDTH + x] =
                        (byte) (((x / 16 + y / 16) & 1) == 0 ? 24 : 220);
            }
        }
        check("pattern frame accepted", FocusMetric.hasUsablePicture(pattern), "pattern");
        check("pattern mean", FocusMetric.sampledMean(pattern, 8) > 100,
                FocusMetric.sampledMean(pattern, 8));
        check("pattern range", FocusMetric.sampledRange(pattern, 8) >= 190,
                FocusMetric.sampledRange(pattern, 8));
    }

    private static void testFinalFlushFailureIsReported() {
        FakeMotor motor = new FakeMotor();
        motor.failFinalFlush = true;
        FocusSearch search = new FocusSearch(motor, config(180, 22_000));
        FocusSearch.Result result = run(search, motor, peakScore(-36));
        check("final flush failure result", result == FocusSearch.Result.ERROR, result);
        check("final flush failure state", search.getState() == FocusSearch.State.FAILED,
                search.getState());
    }

    private static void checkState(String raw, int position, boolean up, boolean down,
            boolean valid) {
        FocusMotor.State state = SysfsFocusMotor.parseState(raw);
        check("parse valid " + raw, state.valid == valid, state.valid);
        if (!valid) return;
        check("parse position " + raw, state.position == position, state.position);
        check("parse up " + raw, state.atUpEdge == up, state.atUpEdge);
        check("parse down " + raw, state.atDownEdge == down, state.atDownEdge);
    }

    private static FocusSearch.Config config(int maxTravel, long timeoutMs) {
        return new FocusSearch.Config(
                18, 6, 2, maxTravel, 1, 0, 4, 3, 16, 280, 4, 100, timeoutMs);
    }

    private static FocusSearch.Result run(FocusSearch search, FakeMotor motor,
            LongUnaryOperator scoreAtTravel) {
        FocusSearch.Result result = search.start();
        int guard = 0;
        while (result == FocusSearch.Result.RUNNING && guard++ < 5_000) {
            result = search.onScore(scoreAtTravel.applyAsLong(motor.travel));
        }
        return result;
    }

    private static LongUnaryOperator peakScore(int peakTravel) {
        return travel -> 5_000L + Math.max(0, 500 - 10 * Math.abs(travel - peakTravel));
    }

    private static void check(String name, boolean ok, Object detail) {
        if (ok) {
            sPassed++;
        } else {
            sFailed++;
            System.out.println("FAIL: " + name + " (" + detail + ")");
        }
    }

    private static final class MutableClock implements FocusSearch.Clock {
        long now;

        @Override
        public long nowMs() {
            return now;
        }
    }

    private static final class FakeMotor implements FocusMotor {
        int travel;
        int upStop = Integer.MAX_VALUE;
        int downStop = Integer.MIN_VALUE;
        boolean upLatched;
        boolean downLatched;
        int flushCount;
        int moveCount;
        int wrongEdgeWrites;
        int maxStep;
        int backstep;
        boolean failFinalFlush;

        @Override
        public State readState() {
            boolean up = upLatched
                    || (upStop != Integer.MAX_VALUE && travel >= upStop);
            boolean down = downLatched
                    || (downStop != Integer.MIN_VALUE && travel <= downStop);
            return new State(travel, up, down, true);
        }

        @Override
        public boolean move(boolean up, int steps) {
            if (steps < 1 || steps > SysfsFocusMotor.MAX_STEPS_PER_MOVE) {
                throw new AssertionError("bad step count " + steps);
            }
            maxStep = Math.max(maxStep, steps);
            State before = readState();
            if ((up && before.atUpEdge) || (!up && before.atDownEdge)) {
                wrongEdgeWrites++;
                return false;
            }
            moveCount++;
            if (up) {
                int next = travel + steps;
                if (upStop != Integer.MAX_VALUE && next >= upStop) {
                    travel = upStop - backstep;
                    upLatched = true;
                } else {
                    travel = next;
                }
            } else {
                int next = travel - steps;
                if (downStop != Integer.MIN_VALUE && next <= downStop) {
                    travel = downStop + backstep;
                    downLatched = true;
                } else {
                    travel = next;
                }
            }
            return true;
        }

        @Override
        public boolean moveAndWait(boolean up, int steps, long timeoutMs) {
            return move(up, steps);
        }

        @Override
        public boolean flush() {
            flushCount++;
            upLatched = false;
            downLatched = false;
            return !(failFinalFlush && flushCount > 1);
        }
    }
}
