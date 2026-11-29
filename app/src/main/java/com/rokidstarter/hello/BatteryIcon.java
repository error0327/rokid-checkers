package com.rokidstarter.hello;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class BatteryIcon extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int percentage = -1;

    BatteryIcon(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setPercentage(int percentage) {
        if (this.percentage != percentage) {
            this.percentage = percentage;
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.scale(getWidth() / 24f, getHeight() / 14f);
        paint.setColor(percentage < 0 ? BoardView.SOFT : BoardView.BRIGHT);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.4f);
        canvas.drawRoundRect(1, 2, 20, 12, 2, 2, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(21, 5, 24, 9, 0.8f, 0.8f, paint);
        if (percentage > 0) {
            canvas.drawRect(3, 4, 3 + 15 * (percentage / 100f), 10, paint);
        }
        canvas.restore();
    }
}
