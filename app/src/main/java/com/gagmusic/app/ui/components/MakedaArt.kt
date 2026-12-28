package com.gagmusic.app.ui.components

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.gagmusic.app.R

/** The paintings of the road, with the cover already laid on everything that wears it. */
internal class MakedaArt(private val res: Resources, source: Bitmap?) {
    private fun load(id: Int): Bitmap = BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false })

    val cover: Bitmap = square(source)
    val dunes = load(R.drawable.makeda_dunes)
    val night = load(R.drawable.makeda_night)
    val chestBase = load(R.drawable.makeda_chest_base)
    val chestFront = load(R.drawable.makeda_chest_front)
    val lidIn = load(R.drawable.makeda_lid_in)
    val lidOut = load(R.drawable.makeda_lid_out)
    val angelClosed = load(R.drawable.makeda_angel_closed)
    val angelOpen = load(R.drawable.makeda_angel_open)
    val cloth = load(R.drawable.makeda_cloth)
    val gold = load(R.drawable.makeda_gold)
    val needle = load(R.drawable.makeda_needle)
    val parchment = load(R.drawable.makeda_parchment)
    val leather: Bitmap = load(R.drawable.makeda_leather).copy(Bitmap.Config.ARGB_8888, true).also {
        Canvas(it).drawBitmap(cover, null, RectF(55f, 125f, 305f, 375f), smooth())
    }
    val camel = dress(load(R.drawable.makeda_camel), load(R.drawable.makeda_camel_mask), load(R.drawable.makeda_camel_tone),
        listOf(Spot(RectF(101f, 33f, 356f, 288f))))
    val porters = dress(load(R.drawable.makeda_porters), load(R.drawable.makeda_porters_mask), load(R.drawable.makeda_porters_tone),
        // Umbrellas are small: only the face of the cover goes on each dome.
        listOf(RectF(194f, 32f, 352f, 108f), RectF(364f, 28f, 522f, 108f), RectF(547f, 32f, 706f, 108f), RectF(732f, 35f, 891f, 108f))
            .map { Spot(it, clip = rect(it), crop = RectF(.12f, .15f, .98f, .72f)) },
        load(R.drawable.makeda_porters_trim))
    val ship = dress(load(R.drawable.makeda_ship), load(R.drawable.makeda_ship_mask), load(R.drawable.makeda_ship_tone),
        listOf(Spot(RectF(153f, 487f, 531f, 865f))), load(R.drawable.makeda_ship_trim))
    val rigging = load(R.drawable.makeda_rigging)
    val throne = load(R.drawable.makeda_throne)
    val throneWorn = dress(throne, load(R.drawable.makeda_throne_mask), load(R.drawable.makeda_throne_tone), listOf(
        Spot(RectF(191f, -41f, 527f, 295f), clip = rect(RectF(0f, 0f, 720f, 239f))),
        Spot(RectF(156f, 76f, 562f, 483f), clip = rect(RectF(0f, 239f, 720f, 317f))),
        Spot(RectF(95f, 244f, 623f, 773f), clip = rect(RectF(0f, 317f, 720f, 803f))),
        Spot(RectF(223f, 440f, 497f, 715f), clip = Path().apply {
            val p = floatArrayOf(266f, 710f, 266f, 509f, 285f, 476f, 321f, 460f, 359f, 437f, 397f, 460f, 435f, 476f, 454f, 509f, 454f, 710f)
            moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1]); close()
        })), load(R.drawable.makeda_throne_trim))
    val stele = load(R.drawable.makeda_stele_scene)
    val steleWorn = dress(stele, load(R.drawable.makeda_stele_mask), load(R.drawable.makeda_stele_tone),
        listOf(Spot(RectF(74f, 382f, 646f, 955f), feather = true)), load(R.drawable.makeda_stele_trim))
    val steleCut = load(R.drawable.makeda_stele_cut)
    val parasol = parasolOf(load(R.drawable.makeda_fringe), load(R.drawable.makeda_parasol_tone), load(R.drawable.makeda_ribs))
    val doors: Bitmap = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it)
        c.drawRect(0f, 0f, 720f, 1280f, shaded(RectF(-280f, 0f, 1000f, 1280f)))
        c.drawBitmap(load(R.drawable.makeda_doors_tone), 0f, 0f, overlay())
        c.drawBitmap(load(R.drawable.makeda_doors_trim), 0f, 0f, smooth())
    }

    private class Spot(val dest: RectF, val clip: Path? = null, val crop: RectF = RectF(0f, 0f, 1f, 1f), val feather: Boolean = false)

    private fun rect(r: RectF) = Path().apply { addRect(r, Path.Direction.CW) }
    private fun smooth() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private fun overlay() = smooth().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY) }
    private fun keep() = smooth().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

    /** The cover, mirrored past its edges, with its part [crop] filling [dest]. */
    private fun shaded(dest: RectF, image: Bitmap = cover, crop: RectF = RectF(0f, 0f, 1f, 1f)) = smooth().apply {
        shader = BitmapShader(image, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).also { s ->
            s.setLocalMatrix(Matrix().apply {
                setRectToRect(RectF(crop.left * image.width, crop.top * image.height, crop.right * image.width, crop.bottom * image.height),
                    dest, Matrix.ScaleToFit.FILL)
            })
        }
    }

    private fun dress(base: Bitmap, mask: Bitmap, tone: Bitmap, spots: List<Spot>, trim: Bitmap? = null): Bitmap {
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        spots.forEach { spot ->
            c.save()
            spot.clip?.let { c.clipPath(it) }
            c.saveLayer(0f, 0f, w, h, null)
            if (spot.feather) {
                // A tall shape: a soft wash of the cover all over, the face kept sharp in the middle.
                val soft = Bitmap.createScaledBitmap(cover, 6, 6, true)
                c.drawRect(0f, 0f, w, h, shaded(spot.dest, soft))
                c.saveLayer(0f, 0f, w, h, null)
                c.drawRect(0f, 0f, w, h, shaded(spot.dest))
                c.drawRect(0f, 0f, w, h, keep().apply {
                    shader = RadialGradient(spot.dest.centerX(), spot.dest.centerY(), spot.dest.width() * .55f,
                        intArrayOf(-1, -1, 0x00FFFFFF), floatArrayOf(0f, .7f, 1f), Shader.TileMode.CLAMP)
                })
                c.restore()
            } else c.drawRect(0f, 0f, w, h, shaded(spot.dest, crop = spot.crop))
            c.drawBitmap(tone, 0f, 0f, overlay())
            c.drawBitmap(mask, 0f, 0f, keep())
            c.restore()
            c.restore()
        }
        trim?.let { c.drawBitmap(it, 0f, 0f, smooth()) }
        return out
    }

    /** Fringe, cover stretched as the canopy, ribs: one disc, so the cover turns with the parasol. */
    private fun parasolOf(fringe: Bitmap, tone: Bitmap, ribs: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(fringe, 0f, 0f, smooth())
        val disc = RectF(44f, 44f, 556f, 556f)
        c.saveLayer(disc, null)
        c.drawCircle(300f, 300f, 256f, shaded(disc))
        c.drawBitmap(tone, null, disc, overlay())
        c.drawCircle(300f, 300f, 256f, keep())
        c.restore()
        c.drawBitmap(ribs, 0f, 0f, smooth())
        return out
    }

    private fun square(source: Bitmap?): Bitmap {
        val out = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (source == null) {
            c.drawRect(0f, 0f, 600f, 600f, Paint().apply {
                shader = LinearGradient(0f, 0f, 600f, 600f, 0xFFB02818.toInt(), 0xFFD49617.toInt(), Shader.TileMode.CLAMP)
            })
        } else {
            val side = minOf(source.width, source.height)
            val left = (source.width - side) / 2
            val top = (source.height - side) / 2
            c.drawBitmap(source, android.graphics.Rect(left, top, left + side, top + side), RectF(0f, 0f, 600f, 600f), smooth())
        }
        return out
    }
}
