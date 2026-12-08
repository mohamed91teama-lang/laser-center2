package com.teama.laserguide

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

data class ProcessConfig(
    val sMin: Int = 170,
    val minArea: Int = 20,
    val aspectMin: Double = 0.45,
    val filterShape: Boolean = true,
    val roiRadius: Int = 330,
    val centerTol: Int = 5,
    val lang: String = "en"
)

data class ProcessResult(
    val frameBitmap: Bitmap,
    val maskBitmap: Bitmap,
    val infoText: String
)

class LaserProcessor {
    companion object {
        const val W = 960
        const val H = 720
        const val RED_LO_1 = 0.0
        const val RED_HI_1 = 12.0
        const val RED_LO_2 = 168.0
        const val RED_HI_2 = 180.0
        const val V_MIN = 80.0
    }

    private val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
    private val cx = W / 2
    private val cy = H / 2

    fun process(inputRgba: Mat, cfg: ProcessConfig): ProcessResult {
        val resized = Mat()
        Imgproc.resize(inputRgba, resized, Size(W.toDouble(), H.toDouble()))

        val bgr = Mat()
        Imgproc.cvtColor(resized, bgr, Imgproc.COLOR_RGBA2BGR)

        val hsv = Mat()
        Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV)

        val mask = maskHsv(hsv, cfg.sMin)

        // Circular ROI mask
        val roi = Mat.zeros(mask.size(), CvType.CV_8UC1)
        Imgproc.circle(roi, Point(cx.toDouble(), cy.toDouble()), cfg.roiRadius, Scalar(255.0), -1)
        Core.bitwise_and(mask, roi, mask)

        // Draw ROI, deadband & center crosshair
        Imgproc.circle(bgr, Point(cx.toDouble(), cy.toDouble()), cfg.roiRadius, Scalar(180.0, 180.0, 60.0), 1, Imgproc.LINE_AA)
        Imgproc.circle(bgr, Point(cx.toDouble(), cy.toDouble()), cfg.centerTol, Scalar(255.0, 255.0, 0.0), 2, Imgproc.LINE_AA)
        Imgproc.drawMarker(bgr, Point(cx.toDouble(), cy.toDouble()), Scalar(255.0, 255.0, 0.0), Imgproc.MARKER_CROSS, 15, 1)

        val (det, stats) = findBeam(mask, cfg)
        val (nTotal, nArea, nShape) = stats

        val infoText: String
        if (det != null) {
            val (bx, by, contour, area) = det
            val bi = Point(bx.roundToInt().toDouble(), by.roundToInt().toDouble())
            val ex = bx - cx
            val ey = by - cy
            val dist = hypot(ex, ey)
            val centered = dist <= cfg.centerTol

            val (leftAct, rightAct) = getScrewActions(ex, ey, cfg.centerTol)
            val color = if (centered) Scalar(0.0, 220.0, 0.0) else Scalar(0.0, 60.0, 255.0)

            Imgproc.drawContours(bgr, listOf(contour), -1, color, 1)
            val c2f = MatOfPoint2f(*contour.toArray())
            val circleCenter = Point()
            val radiusArr = FloatArray(1)
            Imgproc.minEnclosingCircle(c2f, circleCenter, radiusArr)
            c2f.release()

            Imgproc.circle(bgr, circleCenter, radiusArr[0].toInt() + 4, color, 2, Imgproc.LINE_AA)
            Imgproc.circle(bgr, bi, 3, color, -1)

            if (!centered) {
                Imgproc.arrowedLine(
                    bgr, bi, Point(cx.toDouble(), cy.toDouble()),
                    Scalar(0.0, 200.0, 255.0), 2, Imgproc.LINE_AA, 0, 0.20
                )
            }

            // Bottom HUD
            val hudW = 480
            val hudH = 100
            val hudX = (W - hudW) / 2
            val hudY = H - hudH - 10

            val overlay = bgr.clone()
            Imgproc.rectangle(
                overlay,
                Point(hudX.toDouble(), hudY.toDouble()),
                Point((hudX + hudW).toDouble(), (hudY + hudH).toDouble()),
                Scalar(20.0, 20.0, 20.0),
                -1
            )
            Core.addWeighted(overlay, 0.88, bgr, 0.12, 0.0, bgr)
            overlay.release()

            Imgproc.rectangle(
                bgr,
                Point(hudX.toDouble(), hudY.toDouble()),
                Point((hudX + hudW).toDouble(), (hudY + hudH).toDouble()),
                Scalar(120.0, 120.0, 120.0),
                1
            )

            if (centered) {
                Imgproc.putText(
                    bgr, "CENTERED", Point((hudX + 130).toDouble(), (hudY + 65).toDouble()),
                    Imgproc.FONT_HERSHEY_SIMPLEX, 1.4, Scalar(0.0, 220.0, 0.0), 3, Imgproc.LINE_AA
                )
                Imgproc.putText(
                    bgr, "OK", Point((hudX + 380).toDouble(), (hudY + 65).toDouble()),
                    Imgproc.FONT_HERSHEY_SIMPLEX, 1.0, Scalar(0.0, 220.0, 0.0), 2, Imgproc.LINE_AA
                )
            } else {
                Imgproc.line(
                    bgr,
                    Point((hudX + hudW / 2).toDouble(), (hudY + 10).toDouble()),
                    Point((hudX + hudW / 2).toDouble(), (hudY + hudH - 10).toDouble()),
                    Scalar(80.0, 80.0, 80.0),
                    1
                )

                Imgproc.putText(
                    bgr, "LEFT SCREW", Point((hudX + 20).toDouble(), (hudY + 30).toDouble()),
                    Imgproc.FONT_HERSHEY_DUPLEX, 0.6, Scalar(180.0, 180.0, 180.0), 1, Imgproc.LINE_AA
                )
                val lColor = if (leftAct != null) Scalar(0.0, 255.0, 255.0) else Scalar(100.0, 100.0, 100.0)
                if (leftAct != null) {
                    Imgproc.putText(
                        bgr, leftAct, Point((hudX + 20).toDouble(), (hudY + 70).toDouble()),
                        Imgproc.FONT_HERSHEY_DUPLEX, 0.85, lColor, 2, Imgproc.LINE_AA
                    )
                    drawScrewArrow(bgr, Point((hudX + 130).toDouble(), (hudY + 58).toDouble()), leftAct, lColor)
                } else {
                    Imgproc.putText(
                        bgr, "OK", Point((hudX + 20).toDouble(), (hudY + 70).toDouble()),
                        Imgproc.FONT_HERSHEY_DUPLEX, 0.85, lColor, 2, Imgproc.LINE_AA
                    )
                }

                Imgproc.putText(
                    bgr, "RIGHT SCREW", Point((hudX + 260).toDouble(), (hudY + 30).toDouble()),
                    Imgproc.FONT_HERSHEY_DUPLEX, 0.6, Scalar(180.0, 180.0, 180.0), 1, Imgproc.LINE_AA
                )
                val rColor = if (rightAct != null) Scalar(0.0, 255.0, 255.0) else Scalar(100.0, 100.0, 100.0)
                if (rightAct != null) {
                    Imgproc.putText(
                        bgr, rightAct, Point((hudX + 260).toDouble(), (hudY + 70).toDouble()),
                        Imgproc.FONT_HERSHEY_DUPLEX, 0.85, rColor, 2, Imgproc.LINE_AA
                    )
                    drawScrewArrow(bgr, Point((hudX + 370).toDouble(), (hudY + 58).toDouble()), rightAct, rColor)
                } else {
                    Imgproc.putText(
                        bgr, "OK", Point((hudX + 260).toDouble(), (hudY + 70).toDouble()),
                        Imgproc.FONT_HERSHEY_DUPLEX, 0.85, rColor, 2, Imgproc.LINE_AA
                    )
                }
            }

            infoText = buildString {
                append(" dx  : %+.1f px
".format(ex))
                append(" dy  : %+.1f px
".format(ey))
                append(" Dist: %.1f px
".format(dist))
                append(" Area: %d px²
".format(area.toInt()))
                append(" ${Texts.get(cfg.lang, "blobs")}: $nTotal  (✓ $nArea | ✗ $nShape)")
            }
        } else {
            Imgproc.putText(
                bgr, "NO LASER IN ROI", Point(10.0, 28.0),
                Imgproc.FONT_HERSHEY_SIMPLEX, 0.7, Scalar(0.0, 60.0, 255.0), 2, Imgproc.LINE_AA
            )
            infoText = " ${Texts.get(cfg.lang, "no_laser")}
" +
                       " ${Texts.get(cfg.lang, "blobs")}: $nTotal  (✓ $nArea | ✗ $nShape)"
        }

        Imgproc.putText(
            bgr, "M. teama  |  01093087546", Point(10.0, (H - 10).toDouble()),
            Imgproc.FONT_HERSHEY_SIMPLEX, 0.45, Scalar(150.0, 150.0, 150.0), 1, Imgproc.LINE_AA
        )

        // Convert BGR -> RGBA Bitmap
        val outRgba = Mat()
        Imgproc.cvtColor(bgr, outRgba, Imgproc.COLOR_BGR2RGBA)
        val frameBmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(outRgba, frameBmp)

        // Convert small mask (160x120) -> RGBA Bitmap
        val maskSmall = Mat()
        Imgproc.resize(mask, maskSmall, Size(160.0, 120.0))
        val maskRgba = Mat()
        Imgproc.cvtColor(maskSmall, maskRgba, Imgproc.COLOR_GRAY2RGBA)
        val maskBmp = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(maskRgba, maskBmp)

        resized.release(); bgr.release(); hsv.release(); mask.release()
        roi.release(); outRgba.release(); maskSmall.release(); maskRgba.release()

        return ProcessResult(frameBmp, maskBmp, infoText)
    }

    private fun maskHsv(hsv: Mat, sMin: Int): Mat {
        val m1 = Mat()
        val m2 = Mat()
        val m = Mat()
        Core.inRange(hsv, Scalar(RED_LO_1, sMin.toDouble(), V_MIN), Scalar(RED_HI_1, 255.0, 255.0), m1)
        Core.inRange(hsv, Scalar(RED_LO_2, sMin.toDouble(), V_MIN), Scalar(RED_HI_2, 255.0, 255.0), m2)
        Core.bitwise_or(m1, m2, m)
        Imgproc.GaussianBlur(m, m, Size(5.0, 5.0), 0.0)
        Imgproc.morphologyEx(m, m, Imgproc.MORPH_OPEN, kernel)
        Imgproc.morphologyEx(m, m, Imgproc.MORPH_CLOSE, kernel)
        m1.release(); m2.release()
        return m
    }

    private data class Detection(val bx: Double, val by: Double, val contour: MatOfPoint, val area: Double)

    private fun findBeam(mask: Mat, cfg: ProcessConfig): Pair<Detection?, Triple<Int, Int, Int>> {
        val cnts = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(mask, cnts, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()

        if (cnts.isEmpty()) return Pair(null, Triple(0, 0, 0))

        var best: MatOfPoint? = null
        var bestArea = 0.0
        var nArea = 0
        var nShape = 0

        for (c in cnts) {
            val area = Imgproc.contourArea(c)
            if (area < cfg.minArea) continue
            nArea++
            if (cfg.filterShape) {
                val r = Imgproc.boundingRect(c)
                if (r.width == 0 || r.height == 0) continue
                val ratio = min(r.width, r.height).toDouble() / max(r.width, r.height).toDouble()
                if (ratio < cfg.aspectMin) {
                    nShape++
                    continue
                }
            }
            if (area > bestArea) {
                bestArea = area
                best = c
            }
        }

        if (best == null) return Pair(null, Triple(cnts.size, nArea, nShape))
        val m = Imgproc.moments(best)
        if (m.m00 == 0.0) return Pair(null, Triple(cnts.size, nArea, nShape))

        return Pair(
            Detection(m.m10 / m.m00, m.m01 / m.m00, best, bestArea),
            Triple(cnts.size, nArea, nShape)
        )
    }

    private fun getScrewActions(ex: Double, ey: Double, tol: Int): Pair<String?, String?> {
        if (abs(ex) <= tol && abs(ey) <= tol) return Pair(null, null)
        val isLeft = ex < -tol
        val isRight = ex > tol
        val isTop = ey < -tol
        val isBottom = ey > tol

        var l: String? = null
        var r: String? = null
        when {
            isLeft && isTop -> l = "CCW"
            isRight && isTop -> r = "CCW"
            isLeft && isBottom -> l = "CW"
            isRight && isBottom -> r = "CW"
            isTop -> { l = "CCW"; r = "CCW" }
            isBottom -> { l = "CW"; r = "CW" }
            isLeft -> { l = "CW"; r = "CCW" }
            isRight -> { l = "CCW"; r = "CW" }
        }
        return Pair(l, r)
    }

    private fun drawScrewArrow(frame: Mat, center: Point, action: String, color: Scalar) {
        val r = 16.0
        val thickness = 2
        val headLen = 7.0
        val headAngle = Math.toRadians(30.0)

        Imgproc.ellipse(frame, center, Size(r, r), 0.0, 200.0, 340.0, color, thickness, Imgproc.LINE_AA)

        val tipDeg: Double
        val dx: Double
        val dy: Double
        if (action == "CW") {
            tipDeg = 340.0
            val ar = Math.toRadians(tipDeg)
            dx = -sin(ar)
            dy = cos(ar)
        } else {
            tipDeg = 200.0
            val ar = Math.toRadians(tipDeg)
            dx = sin(ar)
            dy = -cos(ar)
        }

        val tipX = center.x + r * cos(Math.toRadians(tipDeg))
        val tipY = center.y + r * sin(Math.toRadians(tipDeg))
        val backAngle = atan2(-dy, -dx)

        val p1 = Point(tipX + headLen * cos(backAngle + headAngle), tipY + headLen * sin(backAngle + headAngle))
        val p2 = Point(tipX + headLen * cos(backAngle - headAngle), tipY + headLen * sin(backAngle - headAngle))
        val tip = Point(tipX, tipY)

        Imgproc.line(frame, tip, p1, color, thickness, Imgproc.LINE_AA)
        Imgproc.line(frame, tip, p2, color, thickness, Imgproc.LINE_AA)
    }
}
