package kr.mycal.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.Button;

/** 알람 화면의 둥근 '확인' 버튼. 울리는 동안 둘레로 물결이 퍼진다. 물결이 퍼지는 자리까지 모두 누를 수 있다. */
final class RingButton extends View {
    private static final int WAVES = 3;
    /** 전체 크기에서 버튼이 차지하는 비율. 나머지는 물결의 자리다. */
    private static final float SOLID = 0.68f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wave = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path check = new Path();
    private final ValueAnimator motion = ValueAnimator.ofFloat(0, 1);
    private float at = 0.35f;    // 움직임을 끈 휴대폰에서는 물결을 이 자리에 멈춰 둔다

    RingButton(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
        setContentDescription("확인");
        wave.setColor(0xFF6EA0FF);
        mark.setColor(0xFFFFFFFF);
        mark.setStyle(Paint.Style.STROKE);
        mark.setStrokeCap(Paint.Cap.ROUND);
        mark.setStrokeJoin(Paint.Join.ROUND);
        label.setColor(0xFFFFFFFF);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextAlign(Paint.Align.CENTER);
        motion.setDuration(2700);
        motion.setRepeatCount(ValueAnimator.INFINITE);
        motion.setInterpolator(new LinearInterpolator());
        motion.addUpdateListener(a -> {
            at = (float) a.getAnimatedValue();
            invalidate();
        });
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (ValueAnimator.areAnimatorsEnabled()) motion.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        motion.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        float size = Math.min(w, h);
        float x = w / 2f;
        float y = h / 2f;
        float r = size / 2 * SOLID;
        fill.setShader(new LinearGradient(x, y - r, x, y + r, 0xFF5E97FF, 0xFF2B62D9, Shader.TileMode.CLAMP));
        mark.setStrokeWidth(r * 0.11f);
        label.setTextSize(r * 0.34f);
        check.reset();
        check.moveTo(x - r * 0.30f, y - r * 0.20f);
        check.lineTo(x - r * 0.07f, y + r * 0.03f);
        check.lineTo(x + r * 0.33f, y - r * 0.42f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float x = getWidth() / 2f;
        float y = getHeight() / 2f;
        float max = Math.min(getWidth(), getHeight()) / 2f;
        float r = max * SOLID;
        for (int i = 0; i < WAVES; i++) {
            float p = (at + (float) i / WAVES) % 1;
            wave.setAlpha(Math.round((1 - p) * 72));
            canvas.drawCircle(x, y, r + (max - r) * p, wave);
        }
        float press = isPressed() ? 0.95f : 1;
        canvas.save();
        canvas.scale(press, press, x, y);
        canvas.drawCircle(x, y, r, fill);
        canvas.drawPath(check, mark);
        canvas.drawText("확인", x, y + r * 0.50f, label);
        canvas.restore();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    public CharSequence getAccessibilityClassName() {
        return Button.class.getName();
    }
}
