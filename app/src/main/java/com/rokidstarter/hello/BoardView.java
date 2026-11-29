package com.rokidstarter.hello;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import java.util.List;
import java.util.function.IntConsumer;

@SuppressLint("ViewConstructor") // Created by the activity with a square selection callback.
final class BoardView extends View {
    static final int BRIGHT = Color.rgb(146, 255, 169);
    static final int SOFT = Color.rgb(100, 208, 130);
    static final int DARK = Color.rgb(13, 47, 24);
    private static final long SLIDE_MILLIS = 1000;
    private static final long JUMP_MILLIS = 1300;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final IntConsumer clickSquare;
    private Checkers.Position position;
    private Checkers.Move recent;
    private int source = -1;
    private int target = -1;
    private float left;
    private float top;
    private float cell;
    private int downSquare = -1;
    private Checkers.Move slidingMove;
    private float slideProgress;
    private ValueAnimator slideAnimator;

    BoardView(Context context, IntConsumer clickSquare) {
        super(context);
        this.clickSquare = clickSquare;
        setContentDescription("Checkers board, columns A through H and rows 1 through 8");
    }

    void show(Checkers.Position position, Checkers.Move recent, int source, int target) {
        this.position = position;
        this.recent = recent;
        this.source = source;
        this.target = target;
        invalidate();
    }

    void animateTurn(Checkers.Position start, List<Checkers.Move> steps, Runnable finished) {
        show(start, null, -1, -1);
        animateStep(steps, 0, finished);
    }

    private void animateStep(List<Checkers.Move> steps, int index, Runnable finished) {
        Checkers.Move move = steps.get(index);
        slidingMove = move;
        slideProgress = 0;
        ValueAnimator animator = ValueAnimator.ofFloat(0, 1);
        slideAnimator = animator;
        animator.setDuration(move.captured() >= 0 ? JUMP_MILLIS : SLIDE_MILLIS);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        animator.addUpdateListener(value -> {
            slideProgress = (float) value.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator ended) {
                if (slideAnimator != ended) {
                    return;
                }
                slideAnimator = null;
                slidingMove = null;
                show(position.apply(move), move, -1, -1);
                if (index + 1 < steps.size()) {
                    animateStep(steps, index + 1, finished);
                } else {
                    finished.run();
                }
            }
        });
        animator.start();
    }

    void stopTurnAnimation() {
        ValueAnimator animator = slideAnimator;
        slideAnimator = null;
        slidingMove = null;
        if (animator != null) {
            animator.cancel();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (position == null) {
            return;
        }
        int boardWidth = getWidth() - getPaddingRight();
        cell = Math.min(boardWidth, getHeight()) / 9f;
        if (cell <= 0) {
            return;
        }
        left = Math.min((getWidth() - 7.45f * cell) / 2, boardWidth - 8 * cell);
        top = (getHeight() - 7.45f * cell) / 2;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(cell * 0.46f);
        paint.setFakeBoldText(true);
        float baseline = (paint.ascent() + paint.descent()) / 2;
        for (int i = 0; i < 8; i++) {
            paint.setColor(BRIGHT);
            float labelX = left + (i + 0.5f) * cell;
            float labelY = top + (i + 0.5f) * cell;
            canvas.drawText(String.valueOf((char) ('A' + i)), labelX, top - 0.30f * cell - baseline, paint);
            canvas.drawText(String.valueOf(8 - i), left - 0.34f * cell, labelY - baseline, paint);
        }
        for (int square = 0; square < 64; square++) {
            float x = left + square % 8 * cell;
            float y = top + square / 8 * cell;
            drawSquare(canvas, square, x, y);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1);
        paint.setColor(SOFT);
        canvas.drawRect(left, top, left + 8 * cell, top + 8 * cell, paint);
        paint.setStyle(Paint.Style.FILL);
        if (slidingMove != null) {
            int from = slidingMove.from();
            int to = slidingMove.to();
            float col = from % 8 + (to % 8 - from % 8) * slideProgress;
            float row = from / 8 + (to / 8 - from / 8) * slideProgress;
            drawPiece(canvas, position.board[from], left + (col + 0.5f) * cell,
                    top + (row + 0.5f) * cell);
        }
    }

    private void drawSquare(Canvas canvas, int square, float x, float y) {
        paint.setColor(Checkers.playable(square) ? DARK : Color.BLACK);
        canvas.drawRect(x, y, x + cell, y + cell, paint);
        if (square == target || square == source || (recent != null && square == recent.to())) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(cell * 0.06f);
            paint.setColor(square == target || square == source ? BRIGHT : SOFT);
            float inset = 0.07f * cell;
            canvas.drawRect(x + inset, y + inset, x + cell - inset, y + cell - inset, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        int piece = position.board[square];
        if (piece != 0 && (slidingMove == null || slidingMove.from() != square)) {
            drawPiece(canvas, piece, x + cell / 2, y + cell / 2);
        }
    }

    private void drawPiece(Canvas canvas, int piece, float cx, float cy) {
        paint.setColor(piece > 0 ? BRIGHT : SOFT);
        if (piece < 0) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.065f * cell);
        }
        canvas.drawCircle(cx, cy, 0.30f * cell, paint);
        paint.setStyle(Paint.Style.FILL);
        if (Math.abs(piece) == 2) {
            paint.setColor(piece > 0 ? Color.BLACK : BRIGHT);
            float mark = 0.11f * cell;
            canvas.drawRect(cx - mark, cy - mark, cx + mark, cy + mark, paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downSquare = squareAt(event);
            return downSquare >= 0;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP && downSquare >= 0) {
            if (downSquare == squareAt(event)) {
                performClick();
            }
            downSquare = -1;
            return true;
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (downSquare >= 0) {
            clickSquare.accept(downSquare);
        }
        return true;
    }

    private int squareAt(MotionEvent event) {
        if (cell <= 0 || event.getX() < left || event.getY() < top) {
            return -1;
        }
        int col = (int) ((event.getX() - left) / cell);
        int row = (int) ((event.getY() - top) / cell);
        return col < 8 && row < 8 ? row * 8 + col : -1;
    }
}
