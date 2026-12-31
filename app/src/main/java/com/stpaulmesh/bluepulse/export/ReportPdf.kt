/*
 * Blue Pulse - 2.4 GHz Spectrum & BLE Diagnostic Tool
 * Copyright (C) 2026 Christopher Ferguson
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package com.stpaulmesh.bluepulse.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import java.util.Locale

/** A report laid out on paper. Sizes are in points, 72 to an inch. */
class ReportPdf private constructor(val width: Int, val height: Int, val pages: List<Page>) {

    class Page internal constructor() {
        internal val marks = mutableListOf<(Canvas) -> Unit>()

        fun draw(canvas: Canvas) = marks.forEach { it(canvas) }
    }

    fun writeTo(out: OutputStream) {
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, page ->
                val p = doc.startPage(PdfDocument.PageInfo.Builder(width, height, i + 1).create())
                page.draw(p.canvas)
                doc.finishPage(p)
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    private class Writer(private val width: Int, private val height: Int) {
        val pages = mutableListOf(Page())
        private var y = MARGIN
        private val bottom = height - MARGIN - 16f // the page number goes below this
        private val inner = width - 2 * MARGIN

        fun add(block: ReportBlock) {
            when (block) {
                is ReportBlock.Title -> flow(lay(block.text, TITLE, inner), after = 8f)
                is ReportBlock.Heading -> {
                    if (y > MARGIN) y += 12f
                    val l = lay(block.text, HEADING, inner)
                    room(l.height + 60f) // never a heading alone at the foot of a page
                    flow(l, after = 4f)
                }
                is ReportBlock.Paragraph -> flow(lay(block.text, BODY, inner), after = 5f)
                is ReportBlock.Fact -> row(listOf(block.label to LABEL, block.value to BODY), listOf(0.26f, 0.74f), 2f)
                is ReportBlock.Table -> table(block)
            }
        }

        private fun table(t: ReportBlock.Table) {
            val shares = listOf(0.36f, 0.44f, 0.20f)
            fun header() {
                row(t.header.map { it to LABEL }, shares, 3f)
                rule()
            }
            y += 6f
            room(60f)
            header()
            t.rows.forEach { cells ->
                val page = pages.size
                row(cells.map { it to BODY }, shares, 3f, onNewPage = ::header)
                if (page != pages.size || cells !== t.rows.last()) rule()
            }
            y += 4f
        }

        private fun row(cells: List<Pair<String, TextPaint>>, shares: List<Float>, after: Float, onNewPage: () -> Unit = {}) {
            val laid = cells.mapIndexed { i, (text, paint) -> lay(text, paint, inner * shares[i] - 8f) }
            val tall = laid.maxOf { it.height }.toFloat()
            if (tall > bottom - MARGIN - 40f) { // taller than a page: one cell after another
                laid.forEach { flow(it, after) }
                return
            }
            if (room(tall)) onNewPage()
            var x = MARGIN
            laid.forEachIndexed { i, l ->
                put(l, x, y, 0, l.lineCount)
                x += inner * shares[i]
            }
            y += tall + after
        }

        private fun rule() {
            val at = y
            pages.last().marks += { it.drawLine(MARGIN, at, width - MARGIN, at, LINE) }
            y += 3f
        }

        /** Starts a new page unless [tall] still fits. */
        private fun room(tall: Float): Boolean {
            if (y + tall <= bottom || y == MARGIN) return false
            pages += Page()
            y = MARGIN
            return true
        }

        /** Text that may run on to the next page, broken between lines. */
        private fun flow(l: StaticLayout, after: Float) {
            var line = 0
            while (line < l.lineCount) {
                val top = l.getLineTop(line)
                var end = line
                while (end < l.lineCount && y + l.getLineBottom(end) - top <= bottom) end++
                if (end == line) {
                    if (y > MARGIN) { pages += Page(); y = MARGIN; continue }
                    end++
                }
                put(l, MARGIN, y, line, end)
                y += l.getLineBottom(end - 1) - top
                line = end
            }
            y += after
        }

        private fun put(l: StaticLayout, x: Float, y: Float, from: Int, to: Int) {
            val top = l.getLineTop(from).toFloat()
            val tall = l.getLineBottom(to - 1) - top
            pages.last().marks += { c ->
                c.save()
                c.translate(x, y)
                if (from > 0 || to < l.lineCount) c.clipRect(0f, 0f, l.width.toFloat(), tall)
                c.translate(0f, -top)
                l.draw(c)
                c.restore()
            }
        }

        fun footers(text: String) = pages.forEachIndexed { i, page ->
            val l = lay("$text · Page ${i + 1} of ${pages.size}", SMALL, inner)
            page.marks += { c ->
                c.save()
                c.translate(MARGIN, height - MARGIN - 4f)
                l.draw(c)
                c.restore()
            }
        }

        private fun lay(text: String, paint: TextPaint, wide: Float): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, wide.toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .setLineSpacing(1f, 1f)
                .build()
    }

    companion object {
        private const val MARGIN = 48f
        private val LETTER_COUNTRIES = setOf("US", "CA", "MX", "PH", "CL", "CO", "VE", "GT", "CR", "PA", "DO", "PR")

        private fun text(size: Float, bold: Boolean = false, color: Int = Color.BLACK) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            this.color = color
        }
        private val TITLE = text(20f, bold = true)
        private val HEADING = text(13f, bold = true)
        private val BODY = text(10f)
        private val LABEL = text(10f, bold = true)
        private val SMALL = text(8f, color = 0xFF555555.toInt())
        private val LINE = Paint().apply {
            color = 0xFFBBBBBB.toInt()
            strokeWidth = 0.5f
        }

        fun of(blocks: List<ReportBlock>, footer: String, locale: Locale = Locale.getDefault()): ReportPdf {
            val (width, height) = if (locale.country in LETTER_COUNTRIES) 612 to 792 else 595 to 842 // or A4
            val w = Writer(width, height)
            blocks.forEach(w::add)
            w.footers(footer)
            return ReportPdf(width, height, w.pages)
        }
    }
}
