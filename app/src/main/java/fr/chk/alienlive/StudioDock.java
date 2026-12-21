package fr.chk.alienlive;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ScrollView;

/** Laisse une scène visible même avec une grande police ou une fenêtre réduite. */
public final class StudioDock extends ScrollView {
    public StudioDock(Context context,AttributeSet attrs){super(context,attrs);}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        if(MeasureSpec.getMode(heightSpec)==MeasureSpec.AT_MOST){
            int limit=Math.round(MeasureSpec.getSize(heightSpec)*.54f);
            heightSpec=MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST);
        }
        super.onMeasure(widthSpec,heightSpec);
    }
}
