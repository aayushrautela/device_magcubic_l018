//
// SPDX-FileCopyrightText: The LineageOS Project
// SPDX-License-Identifier: Apache-2.0
//

package org.lineageos.projection.focus;

import java.util.Objects;

/**
 * Bounded contrast-autofocus search for the L018.
 *
 * <p>The search consumes the normalised sharpness values produced by
 * {@link FocusCameraAdapter} and drives a {@link FocusMotor}. It is a plain
 * state machine with an injected clock, so the peak, flat-image, edge,
 * timeout, cancel and return-to-best cases can be tested without a device.
 *
 * <p>The default move sizes follow the L018 {@code camprjspe.ini} values
 * ({@code step1 = 18}, {@code step2 = 180}) with conservative caps. The L018
 * range watcher is not trusted for end-of-travel protection until it has been
 * verified on the actual unit, so total commanded travel is capped as well.
 */
public final class FocusSearch {
    public enum State {
        IDLE, SETTLE, COARSE, CONFIRM, FINE, RETURN, DONE, FAILED
    }

    public enum Result {
        RUNNING, FOUND, FLAT, EDGE, TIMEOUT, CANCELLED, BUDGET, ERROR
    }

    public interface Clock {
        long nowMs();
    }

    public interface Listener {
        void onStateChanged(State state);
        void onFinished(Result result);
    }

    /** Tunables for a search run; the defaults are the conservative L018 set. */
    public static final class Config {
        public final int coarseStep;
        public final int confirmStep;
        public final int fineStep;
        public final int maxTravelSteps;
        public final int settleFrames;
        public final int postMoveFrames;
        public final int flatRun;
        public final int confirmPasses;
        public final int finePassCap;
        public final int maxPasses;
        public final int maxReversals;
        public final int noPictureLimit;
        public final long timeoutMs;

        public Config(int coarseStep, int confirmStep, int fineStep, int maxTravelSteps,
                int settleFrames, int postMoveFrames, int flatRun, int confirmPasses,
                int finePassCap, int maxPasses, int maxReversals, int noPictureLimit,
                long timeoutMs) {
            this.coarseStep = coarseStep;
            this.confirmStep = confirmStep;
            this.fineStep = fineStep;
            this.maxTravelSteps = maxTravelSteps;
            this.settleFrames = settleFrames;
            this.postMoveFrames = postMoveFrames;
            this.flatRun = flatRun;
            this.confirmPasses = confirmPasses;
            this.finePassCap = finePassCap;
            this.maxPasses = maxPasses;
            this.maxReversals = maxReversals;
            this.noPictureLimit = noPictureLimit;
            this.timeoutMs = timeoutMs;
        }

        /** L018 defaults: 18-step coarse, 6-step confirm, 2-step fine return. */
        public static Config l018() {
            return new Config(
                    18,     // coarseStep (camprjspe step1)
                    6,      // confirmStep
                    2,      // fineStep
                    180,    // maxTravelSteps (camprjspe step2; upper bound)
                    3,      // settleFrames
                    3,      // postMoveFrames
                    4,      // flatRun
                    3,      // confirmPasses
                    16,     // finePassCap
                    280,    // maxPasses
                    4,      // maxReversals
                    100,    // noPictureLimit
                    22_000  // timeoutMs
            );
        }
    }

    public static final int RISE_THRESHOLD = 11;
    public static final int DROP_FROM_MAX = 201;
    private static final int MAX_STEPS_PER_MOVE = SysfsFocusMotor.MAX_STEPS_PER_MOVE;
    private static final long MOVE_TIMEOUT_MS = 1_000;
    private static final int MAX_RETURN_MOVES = 256;
    private static final Clock SYSTEM_CLOCK = () -> System.nanoTime() / 1_000_000L;

    private final FocusMotor mMotor;
    private final Config mConfig;
    private final Clock mClock;
    private final Listener mListener;

    private State mState = State.IDLE;
    private Result mResult = Result.RUNNING;
    private boolean mStarted;
    private boolean mFinished;

    private long mStartMs;
    private boolean mUp;                 // true = up, false = down
    private int mTravel;                 // signed travel from the start position
    private int mTotalTravel;            // absolute commanded steps
    private int mStartPosition;
    private boolean mHavePosition;
    private boolean mHaveBest;
    private boolean mReturningToBest;
    private boolean mReturningForFailure;
    private Result mPendingResult;
    private int mReturnTravel;
    private long mBaselineScore;
    private long mBestScore;
    private long mLastScore;
    private int mBaselineTravel;
    private int mBestTravel;
    private boolean mTriedReverse;
    private int mEdgeReversals;
    private int mSettleCount;
    private int mFlatCount;
    private int mConfirmCount;
    private int mFineCount;
    private int mPasses;
    private int mNoPicture;
    private int mSkipFrames;

    public FocusSearch(FocusMotor motor, Config config) {
        this(motor, config, SYSTEM_CLOCK, null);
    }

    public FocusSearch(FocusMotor motor, Config config, Clock clock, Listener listener) {
        mMotor = Objects.requireNonNull(motor, "motor");
        mConfig = Objects.requireNonNull(config, "config");
        mClock = Objects.requireNonNull(clock, "clock");
        mListener = listener;
    }

    /** Starts a run. Safe to call once; repeated calls return the current result. */
    public Result start() {
        if (mStarted) return mResult;
        mStarted = true;
        mStartMs = mClock.nowMs();

        // Stop anything left by a previous manual or automatic run and clear
        // pending commands before reading the edge latches.
        if (!mMotor.flush()) {
            finish(Result.ERROR);
            return mResult;
        }
        FocusMotor.State state = mMotor.readState();
        if (!state.valid) {
            finish(Result.ERROR);
            return mResult;
        }
        if (state.atUpEdge && state.atDownEdge) {
            finish(Result.EDGE);
            return mResult;
        }
        // The stock L018 search starts downwards unless that edge is latched.
        if (state.atDownEdge) {
            mUp = true;
        } else if (state.atUpEdge) {
            mUp = false;
        } else {
            mUp = false;
        }
        mStartPosition = state.position;
        mTravel = 0;
        mHavePosition = true;
        setState(State.SETTLE);
        return mResult;
    }

    /**
     * Supplies one normalised score. The caller should invoke this for each
     * frame from {@link FocusCameraAdapter}.
     */
    public Result onScore(long score) {
        if (mFinished) return mResult;
        checkTimeout();
        if (mFinished) return mResult;
        if (mSkipFrames > 0) {
            mSkipFrames--;
            return mResult;
        }

        mPasses++;
        if (mPasses > mConfig.maxPasses) {
            finish(Result.BUDGET);
            return mResult;
        }

        if (score <= 0) {
            mNoPicture++;
            if (mNoPicture > mConfig.noPictureLimit) {
                finish(Result.FLAT);
            }
            return mResult;
        }
        mNoPicture = 0;
        mLastScore = score;

        switch (mState) {
            case SETTLE:
                handleSettle(score);
                break;
            case COARSE:
                handleCoarse(score);
                break;
            case CONFIRM:
                handleConfirm(score);
                break;
            case FINE:
                handleFine(score);
                break;
            case RETURN:
                handleReturn();
                break;
            default:
                break;
        }
        return mResult;
    }

    /** Checks the watchdog even if no more frames arrive. */
    public Result checkTimeout() {
        if (!mFinished && mStarted && mConfig.timeoutMs > 0
                && mClock.nowMs() - mStartMs >= mConfig.timeoutMs) {
            finish(Result.TIMEOUT);
        }
        return mResult;
    }

    /** Cancels a running search; the motor is flushed in {@link #finish}. */
    public void cancel() {
        if (mFinished) return;
        mStarted = true;
        finish(Result.CANCELLED);
    }

    /** Aborts a run for a controller-owned hardware or camera failure. */
    public void abort(Result result) {
        if (result == null || result == Result.RUNNING || result == Result.FOUND) {
            throw new IllegalArgumentException("invalid abort result");
        }
        if (mFinished) return;
        mStarted = true;
        finish(result);
    }

    public State getState() {
        return mState;
    }

    public Result getResult() {
        return mResult;
    }

    public boolean isFinished() {
        return mFinished;
    }

    public long getBestScore() {
        return mBestScore;
    }

    public int getBestTravel() {
        return mBestTravel;
    }

    public int getTravel() {
        return mTravel;
    }

    public long getLastScore() {
        return mLastScore;
    }

    private void handleSettle(long score) {
        mSettleCount++;
        if (mSettleCount < mConfig.settleFrames) return;

        mBaselineScore = score;
        mBaselineTravel = mTravel;
        mBestScore = score;
        mBestTravel = mTravel;
        mHaveBest = true;
        setState(State.COARSE);
        moveInDirection(mConfig.coarseStep);
    }

    private void handleCoarse(long score) {
        long delta = score - mBestScore;
        if (mBestTravel == mBaselineTravel && mTravel != mBaselineTravel
                && mEdgeReversals == 0 && delta <= RISE_THRESHOLD && !mTriedReverse) {
            // The initial downward probe went the wrong way from the start.
            // Try the other side once before treating the frame as flat.
            mTriedReverse = true;
            mUp = !mUp;
            mFlatCount = 0;
            moveInDirection(mConfig.coarseStep);
            return;
        }
        if (delta > RISE_THRESHOLD) {
            mBestScore = score;
            mBestTravel = mTravel;
            mFlatCount = 0;
            if (mTotalTravel + mConfig.coarseStep <= mConfig.maxTravelSteps) {
                moveInDirection(mConfig.coarseStep);
            } else {
                enterConfirm();
            }
            return;
        }
        if (delta < -DROP_FROM_MAX) {
            enterConfirm();
            return;
        }
        mFlatCount++;
        if (mFlatCount >= mConfig.flatRun) {
            enterConfirm();
            return;
        }
        moveInDirection(mConfig.coarseStep);
    }

    private void enterConfirm() {
        if (mTravel == mBestTravel) {
            enterFine();
            return;
        }
        mConfirmCount = 0;
        setState(State.CONFIRM);
        moveToward(mBestTravel, mConfig.confirmStep);
    }

    private void handleConfirm(long score) {
        if (score > mBestScore + RISE_THRESHOLD) {
            mBestScore = score;
            mBestTravel = mTravel;
            mConfirmCount = 0;
        } else {
            mConfirmCount++;
        }
        if (mTravel == mBestTravel || mConfirmCount >= mConfig.confirmPasses) {
            enterFine();
            return;
        }
        moveToward(mBestTravel, mConfig.confirmStep);
    }

    private void enterFine() {
        mFineCount = 0;
        if (mTravel == mBestTravel) {
            enterReturn();
            return;
        }
        setState(State.FINE);
        moveToward(mBestTravel, mConfig.fineStep);
    }

    private void handleFine(long score) {
        if (score > mBestScore + RISE_THRESHOLD) {
            mBestScore = score;
            mBestTravel = mTravel;
        }
        mFineCount++;
        if (mTravel == mBestTravel || mFineCount >= mConfig.finePassCap) {
            enterReturn();
            return;
        }
        moveToward(mBestTravel, mConfig.fineStep);
    }

    private void enterReturn() {
        mReturningToBest = true;
        setState(State.RETURN);
        if (!moveBackToBest()) {
            if (!mFinished) finish(Result.ERROR);
            return;
        }
        finish(resultForBest());
    }

    private void handleReturn() {
        if (mReturningForFailure) {
            if (!moveBackToBest()) {
                if (!mFinished) complete(mPendingResult);
            } else {
                complete(mPendingResult);
            }
            return;
        }
        enterReturn();
    }

    private Result resultForBest() {
        return mBestScore > mBaselineScore + RISE_THRESHOLD
                ? Result.FOUND : Result.FLAT;
    }

    private void moveInDirection(int steps) {
        commandMove(mUp, Math.min(steps, MAX_STEPS_PER_MOVE));
    }

    private boolean moveToward(int targetTravel, int step) {
        int delta = targetTravel - mTravel;
        if (delta == 0) return true;
        int distance = Math.abs(delta);
        int amount = Math.min(Math.min(step, distance), MAX_STEPS_PER_MOVE);
        return commandMove(delta > 0, amount);
    }

    private boolean commandMove(boolean up, int steps) {
        if (mFinished) return false;
        if (steps < 1) return false;
        steps = Math.min(steps, MAX_STEPS_PER_MOVE);
        if (!mReturningToBest && mTotalTravel + steps > mConfig.maxTravelSteps) {
            finish(Result.BUDGET);
            return false;
        }
        if (mReturningToBest && mReturnTravel + steps > mConfig.maxTravelSteps) {
            finish(Result.ERROR);
            return false;
        }

        FocusMotor.State before = mMotor.readState();
        if (!before.valid) {
            finish(Result.ERROR);
            return false;
        }
        if (before.atUpEdge && before.atDownEdge) {
            finish(Result.EDGE);
            return false;
        }
        if (up && before.atUpEdge) {
            up = false;
            mUp = false;
            mEdgeReversals++;
        } else if (!up && before.atDownEdge) {
            up = true;
            mUp = true;
            mEdgeReversals++;
        }
        if (mEdgeReversals > mConfig.maxReversals) {
            finish(Result.EDGE);
            return false;
        }
        if ((up && before.atUpEdge) || (!up && before.atDownEdge)) {
            finish(Result.EDGE);
            return false;
        }

        long moveTimeoutMs = MOVE_TIMEOUT_MS;
        if (!mReturningToBest && mConfig.timeoutMs > 0) {
            long elapsed = mClock.nowMs() - mStartMs;
            long remaining = mConfig.timeoutMs - elapsed;
            if (remaining <= 0) {
                finish(Result.TIMEOUT);
                return false;
            }
            moveTimeoutMs = Math.min(moveTimeoutMs, remaining);
        }
        if (!mMotor.moveAndWait(up, steps, moveTimeoutMs)) {
            finish(Result.ERROR);
            return false;
        }
        mUp = up;
        if (mReturningToBest) {
            mReturnTravel += steps;
        } else {
            mTotalTravel += steps;
        }

        FocusMotor.State after = mMotor.readState();
        if (!after.valid) {
            finish(Result.ERROR);
            return false;
        }
        if (after.atUpEdge && after.atDownEdge) {
            finish(Result.EDGE);
            return false;
        }
        if (mHavePosition) {
            mTravel = after.position - mStartPosition;
        }
        if (up && after.atUpEdge) {
            mUp = false;
            mEdgeReversals++;
        } else if (!up && after.atDownEdge) {
            mUp = true;
            mEdgeReversals++;
        }
        if (mEdgeReversals > mConfig.maxReversals) {
            finish(Result.EDGE);
            return false;
        }

        // Let the camera produce fresh frames after the move before the next
        // score is trusted.
        mSkipFrames = mConfig.postMoveFrames;
        return true;
    }

    /**
     * Return synchronously because there may be no more camera frames after a
     * timeout, cancellation, or a flat-image result. Each motor command still
     * waits for the driver-reported position to settle.
     */
    private boolean moveBackToBest() {
        if (!mHaveBest) return true;
        for (int i = 0; i < MAX_RETURN_MOVES && mTravel != mBestTravel; i++) {
            int before = mTravel;
            if (!moveToward(mBestTravel, mConfig.coarseStep)) return false;
            if (mFinished || mTravel == mBestTravel) break;
            if (mTravel == before) return false;
        }
        return mTravel == mBestTravel;
    }

    private void finish(Result result) {
        if (mFinished) return;
        if (mReturningForFailure) {
            complete(result);
            return;
        }
        if (result != Result.FOUND && mHaveBest && mTravel != mBestTravel) {
            mPendingResult = result;
            mReturningToBest = true;
            mReturningForFailure = true;
            setState(State.RETURN);
            if (moveBackToBest()) {
                complete(mPendingResult);
            } else if (!mFinished) {
                complete(mPendingResult);
            }
            return;
        }
        complete(result);
    }

    private void complete(Result result) {
        if (mFinished) return;
        boolean flushed;
        try {
            flushed = mMotor.flush();
        } catch (RuntimeException e) {
            flushed = false;
        }
        if (!flushed) result = Result.ERROR;
        mFinished = true;
        mResult = result;
        setState(result == Result.FOUND ? State.DONE : State.FAILED);
        if (mListener != null) mListener.onFinished(result);
    }

    private void setState(State state) {
        if (mState == state) return;
        mState = state;
        if (mListener != null) mListener.onStateChanged(state);
    }
}
