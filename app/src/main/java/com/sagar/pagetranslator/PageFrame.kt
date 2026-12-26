package com.sagar.pagetranslator

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/** A box in pixels, free of Android types so the framing is tested on the JVM. */
data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

/** Where one book page goes in the picture. The viewfinder and the crop both use this. */
object PageFrame {
    private const val FILL = 0.94
    private const val PAGE_ASPECT = 0.72 // width / height, between a paperback and A4

    /**
     * The page-shaped box centred in an upright picture of this size. [zoom] is how much the viewfinder
     * magnifies the picture around its centre, so the framed part of the photo shrinks by as much.
     */
    fun inside(width: Int, height: Int, zoom: Float = 1f): Box {
        val h = minOf(height * FILL, width * FILL / PAGE_ASPECT) / zoom
        val w = h * PAGE_ASPECT
        return Box(((width - w) / 2).toInt(), ((height - h) / 2).toInt(), w.toInt(), h.toInt())
    }

    /**
     * The same box in the photo as the sensor stored it, given the clockwise [rotation] that makes the
     * photo upright. [width] and [height] are those of the stored photo.
     */
    fun beforeRotation(upright: Box, width: Int, height: Int, rotation: Int): Box = when (rotation) {
        90 -> Box(upright.top, height - upright.left - upright.width, upright.height, upright.width)
        180 -> Box(width - upright.left - upright.width, height - upright.top - upright.height, upright.width, upright.height)
        270 -> Box(width - upright.top - upright.height, upright.left, upright.height, upright.width)
        else -> upright
    }

    /** Where a picture of this shape lands when fitted, centred, into a view. */
    fun fitted(viewWidth: Int, viewHeight: Int, pictureWidth: Int, pictureHeight: Int): Box {
        val scale = minOf(viewWidth.toDouble() / pictureWidth, viewHeight.toDouble() / pictureHeight)
        val w = (pictureWidth * scale).toInt()
        val h = (pictureHeight * scale).toInt()
        return Box((viewWidth - w) / 2, (viewHeight - h) / 2, w, h)
    }
}

/** Draws the page frame over the camera preview. */
class FrameView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val paint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.rgb(0x40, 0xFF, 0x5E)
    }
    private var picture: Pair<Int, Int>? = null

    /** Size of the upright camera picture; only its shape matters. */
    fun setPicture(width: Int, height: Int) {
        picture = width to height
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val (pw, ph) = picture ?: return
        val shown = PageFrame.fitted(width, height, pw, ph)
        val page = PageFrame.inside(shown.width, shown.height)
        val left = (shown.left + page.left).toFloat()
        val top = (shown.top + page.top).toFloat()
        canvas.drawRect(left, top, left + page.width, top + page.height, paint)
    }
}
