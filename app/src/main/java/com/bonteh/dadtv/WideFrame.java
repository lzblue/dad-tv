package com.bonteh.dadtv;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** 高度永远是宽度的 9/16，跟影片封面一样。 */
public class WideFrame extends FrameLayout {
    public WideFrame(Context c, AttributeSet a) {
        super(c, a);
    }

    @Override
    protected void onMeasure(int w, int h) {
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 9 / 16, MeasureSpec.EXACTLY));
    }
}
