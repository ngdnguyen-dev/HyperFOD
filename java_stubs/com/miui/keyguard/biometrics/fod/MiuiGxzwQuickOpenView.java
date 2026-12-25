package com.miui.keyguard.biometrics.fod;

import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.miui.keyguard.biometrics.fod.item.IQuickOpenItem;
import java.util.List;

public class MiuiGxzwQuickOpenView extends FrameLayout {
    public float mCicleRadius;
    public IQuickOpenItem mCurrentSelectItem;
    public RectF mFastRect;
    public int mFingerID;
    public RectF mFingerRect;
    public float mItemRadius;
    public float mItemScaleRadius;
    public Paint mPaint;
    public List mQuickOpenItemList;
    public int mScreenHeight;
    public float mSelectBackgroundRadius;
    public TextView mSubTitleView;
    public LinearLayout mTitleContainer;
    public FrameLayout.LayoutParams mTitleLayoutParams;
    public int mTitleMargin;
    public TextView mTitleView;

    public MiuiGxzwQuickOpenView(Context context) {
        super(context);
    }

    public final void startActivitySafely(Intent intent) {}
    public final void showTitle(String str, String str2) {}
}
