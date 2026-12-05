package com.abisheik.den.ui.search

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.widget.ScrollView

/**
 * The results' vertical scroller. It never scrolls by itself to follow focus: Search aligns the focused row's title
 * to the top instead, so each move is one calm scroll rather than two competing ones.
 */
class SearchScrollView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ScrollView(context, attrs) {
    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect?): Int = 0
}
