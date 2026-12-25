package com.miui.keyguard.biometrics.fod.item;

import android.content.Context;
import android.content.Intent;
import android.graphics.RectF;
import android.graphics.Region;
import android.view.View;

public abstract class IQuickOpenItem {
    public final Context mContext;
    public final RectF mRectF;
    public final Region mRegion;

    public IQuickOpenItem(RectF rectF, Region region, Context context) {
        this.mContext = context;
        this.mRegion = region;
        this.mRectF = rectF;
    }

    public abstract Intent getIntent();
    public abstract String getSubTitle();
    public abstract String getTag();
    public abstract String getTitle();
    public abstract View getView();
}
