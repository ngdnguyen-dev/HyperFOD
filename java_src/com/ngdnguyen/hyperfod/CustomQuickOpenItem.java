package com.ngdnguyen.hyperfod;

import android.content.Context;
import android.content.Intent;
import android.graphics.RectF;
import android.graphics.Region;
import android.view.View;
import android.widget.ImageView;

import com.miui.keyguard.biometrics.fod.item.IQuickOpenItem;

public final class CustomQuickOpenItem extends IQuickOpenItem {
    public final HyperFodConfig.ShortcutEntry entry;
    private final ImageView mView;
    private final Intent mIntent;
    private final String mTitle;
    private final String mSubTitle;
    private final String mTag;

    public CustomQuickOpenItem(
            RectF rectF,
            Region region,
            Context context,
            HyperFodConfig.ShortcutEntry entry,
            ImageView view,
            Intent intent,
            String title,
            String subTitle) {
        super(rectF, region, context);
        this.entry = entry;
        this.mView = view;
        this.mIntent = intent != null ? intent : new Intent();
        this.mTitle = title != null ? title : "";
        this.mSubTitle = subTitle != null ? subTitle : "";
        this.mTag = "HyperFOD/" + (entry != null ? entry.id : "custom");
    }

    @Override
    public Intent getIntent() {
        return mIntent;
    }

    @Override
    public String getSubTitle() {
        return mSubTitle;
    }

    @Override
    public String getTag() {
        return mTag;
    }

    @Override
    public String getTitle() {
        return mTitle;
    }

    @Override
    public View getView() {
        return mView;
    }
}
