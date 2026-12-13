package com.enrp.game.gui.util;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Кастомный RecyclerView с процентным распределением ширины/высоты элементов
 */
public class PercentRecyclerView extends RecyclerView {

    public PercentRecyclerView(@NonNull Context context) {
        super(context);
    }

    public PercentRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public PercentRecyclerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(widthSpec, heightSpec);

        int widthMode = MeasureSpec.getMode(widthSpec);
        int heightMode = MeasureSpec.getMode(heightSpec);

        if (widthMode == MeasureSpec.AT_MOST || heightMode == MeasureSpec.AT_MOST) {
            measureChildrenWithPercentages(widthSpec, heightSpec);
        }
    }

    private void measureChildrenWithPercentages(int widthSpec, int heightSpec) {
        int widthSize = MeasureSpec.getSize(widthSpec);
        int heightSize = MeasureSpec.getSize(heightSpec);

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child != null) {
                LayoutParams params = (LayoutParams) child.getLayoutParams();

                if (params instanceof PercentLayoutParams) {
                    PercentLayoutParams percentParams = (PercentLayoutParams) params;

                    int childWidthSpec;
                    int childHeightSpec;

                    // Расчет ширины в процентах
                    if (percentParams.widthPercent > 0) {
                        int childWidth = (int) (widthSize * percentParams.widthPercent);
                        childWidthSpec = MeasureSpec.makeMeasureSpec(
                                childWidth,
                                MeasureSpec.EXACTLY
                        );
                    } else {
                        childWidthSpec = getChildMeasureSpec(
                                widthSpec,
                                getPaddingLeft() + getPaddingRight(),
                                params.width
                        );
                    }

                    // Расчет высоты в процентах
                    if (percentParams.heightPercent > 0) {
                        int childHeight = (int) (heightSize * percentParams.heightPercent);
                        childHeightSpec = MeasureSpec.makeMeasureSpec(
                                childHeight,
                                MeasureSpec.EXACTLY
                        );
                    } else {
                        childHeightSpec = getChildMeasureSpec(
                                heightSpec,
                                getPaddingTop() + getPaddingBottom(),
                                params.height
                        );
                    }

                    child.measure(childWidthSpec, childHeightSpec);
                }
            }
        }
    }

    /**
     * LayoutParams с поддержкой процентных значений
     */
    public static class PercentLayoutParams extends RecyclerView.LayoutParams {

        private float widthPercent = -1;
        private float heightPercent = -1;

        public PercentLayoutParams(Context c, AttributeSet attrs) {
            super(c, attrs);
        }

        public PercentLayoutParams(int width, int height) {
            super(width, height);
        }

        public PercentLayoutParams(ViewGroup.LayoutParams source) {
            super(source);
        }

        public PercentLayoutParams(ViewGroup.MarginLayoutParams source) {
            super(source);
        }

        /**
         * Установить процент ширины (0.0 - 1.0)
         */
        public void setWidthPercent(float percent) {
            if (percent < 0 || percent > 1) {
                throw new IllegalArgumentException("Percent must be between 0 and 1");
            }
            this.widthPercent = percent;
        }

        /**
         * Установить процент высоты (0.0 - 1.0)
         */
        public void setHeightPercent(float percent) {
            if (percent < 0 || percent > 1) {
                throw new IllegalArgumentException("Percent must be between 0 and 1");
            }
            this.heightPercent = percent;
        }

        /**
         * Получить процент ширины
         */
        public float getWidthPercent() {
            return widthPercent;
        }

        /**
         * Получить процент высоты
         */
        public float getHeightPercent() {
            return heightPercent;
        }
    }
}