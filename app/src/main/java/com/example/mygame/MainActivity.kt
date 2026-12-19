package com.example.mygame

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.random.Random

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        setContentView(SevenSegGameView(this))
    }
}

enum class HalfSymbol(val dirIndex: Int) {
    TOP(0),    // 上半部 ⊓
    RIGHT(1),  // 右半部 ⊐
    BOTTOM(2), // 下半部 ⊔
    LEFT(3);   // 左半部 ⊏

    fun rotateCW(): HalfSymbol = entries[(dirIndex + 1) % 4]
    fun rotateCCW(): HalfSymbol = entries[(dirIndex + 3) % 4]
    fun matches(other: HalfSymbol): Boolean = (dirIndex + 2) % 4 == other.dirIndex

    companion object {
        fun random(): HalfSymbol = entries[Random.nextInt(4)]
    }
}

class SevenSegGameView(context: Context) : View(context) {

    // 復古 LCD 配色
    private val bgOuter = Color.parseColor("#2B2F33")
    private val lcdBg = Color.parseColor("#9EAD86")
    private val lcdBgHurt = Color.parseColor("#C98A7C") // 扣命瞬間閃紅
    private val lcdBezel = Color.parseColor("#1E2124")
    private val segOn = Color.parseColor("#181C12")
    private val segOff = Color.parseColor("#8C9B76")
    private val playerHighlight = Color.parseColor("#7E8E68")
    private val targetHighlight = Color.parseColor("#90A079")
    private val heartOn = Color.parseColor("#B22222")
    private val heartOff = Color.parseColor("#556244")
    private val btnBg = Color.parseColor("#44494E")
    private val btnOkBg = Color.parseColor("#C85A17")
    private val btnTextColor = Color.parseColor("#F0F2E8")

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())

    // 遊戲狀態
    private var playerSymbol = HalfSymbol.TOP
    private val lane = Array<HalfSymbol?>(8) { null }
    private var score = 0
    private var lives = 3
    private var gameOver = false
    private var flashTargetIndex: Int? = null
    private var hurtFlash = false // 是否正在顯示扣命閃紅

    // 時間與速度控制
    private var gameStartTimeMs = 0L
    private val baseIntervalMs = 1500L
    private val minIntervalMs = 450L
    private var currentIntervalMs = baseIntervalMs
    private val spawnChance = 0.58f

    // 按鈕觸控區域
    private val btnCCW = RectF()
    private val btnOK = RectF()
    private val btnCW = RectF()
    private val btnRestart = RectF()

    private val gameLoop = object : Runnable {
        override fun run() {
            if (!gameOver) {
                val tookDamage = stepForward()
                invalidate()
                if (!gameOver) {
                    // 扣命時多給一點喘息時間，避免瞬間連扣
                    val nextDelay = if (tookDamage) currentIntervalMs + 800L else currentIntervalMs
                    handler.postDelayed(this, nextDelay)
                }
            }
        }
    }

    init {
        startGame()
    }

    private fun startGame() {
        score = 0
        lives = 3
        gameOver = false
        hurtFlash = false
        playerSymbol = HalfSymbol.TOP
        gameStartTimeMs = SystemClock.elapsedRealtime()
        currentIntervalMs = baseIntervalMs
        flashTargetIndex = null

        for (i in lane.indices) lane[i] = null
        lane[7] = HalfSymbol.random()

        handler.removeCallbacks(gameLoop)
        handler.postDelayed(gameLoop, currentIntervalMs)
        invalidate()
    }

    private fun findLeftmostTargetIndex(): Int? {
        for (i in 1..7) {
            if (lane[i] != null) return i
        }
        return null
    }

    /** 回傳是否發生了扣命事件 */
    private fun stepForward(): Boolean {
        var tookDamage = false

        // 1. 若第 1 格到時間還沒被消除，只扣一顆愛心
        if (lane[1] != null) {
            lives--
            lane[1] = null
            tookDamage = true

            // 觸發閃紅回饋
            hurtFlash = true
            handler.postDelayed({
                hurtFlash = false
                invalidate()
            }, 300)

            // 只有在愛心歸零時才結束遊戲
            if (lives <= 0) {
                lives = 0
                gameOver = true
                handler.removeCallbacks(gameLoop)
                return true
            }
        }

        // 2. 所有符號往左移一格
        for (i in 1..6) {
            lane[i] = lane[i + 1]
        }

        // 3. 第 7 格依機率生成新符號
        val isFieldEmpty = (1..6).all { lane[it] == null }
        lane[7] = if (isFieldEmpty || Random.nextFloat() < spawnChance) {
            HalfSymbol.random()
        } else {
            null
        }

        // 4. 隨時間逐漸加速
        val elapsedSec = (SystemClock.elapsedRealtime() - gameStartTimeMs) / 1000L
        currentIntervalMs = (baseIntervalMs - (elapsedSec / 10L) * 100L)
            .coerceAtLeast(minIntervalMs)

        return tookDamage
    }

    private fun pressOK() {
        if (gameOver) return
        val targetIndex = findLeftmostTargetIndex() ?: return
        val targetSymbol = lane[targetIndex] ?: return

        if (playerSymbol.matches(targetSymbol)) {
            lane[targetIndex] = null
            score++
            flashTargetIndex = targetIndex
            invalidate()
            handler.postDelayed({
                flashTargetIndex = null
                invalidate()
            }, 160)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(gameLoop)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()

        canvas.drawColor(bgOuter)

        val padX = w * 0.05f
        val topLcd = h * 0.08f
        val lcdH = h * 0.56f
        val bezelRect = RectF(padX, topLcd, w - padX, topLcd + lcdH)
        paint.color = lcdBezel
        canvas.drawRoundRect(bezelRect, 24f, 24f, paint)

        val lcdMargin = 16f
        val lcdRect = RectF(
            bezelRect.left + lcdMargin,
            bezelRect.top + lcdMargin,
            bezelRect.right - lcdMargin,
            bezelRect.bottom - lcdMargin
        )
        // 扣命瞬間背景閃紅
        paint.color = if (hurtFlash) lcdBgHurt else lcdBg
        canvas.drawRoundRect(lcdRect, 14f, 14f, paint)

        drawStatusBar(canvas, lcdRect)

        val digitsTop = lcdRect.top + lcdRect.height() * 0.25f
        val digitsBottom = lcdRect.bottom - lcdRect.height() * 0.12f
        val digitAreaW = lcdRect.width() - 40f
        val cellW = digitAreaW / 8f
        val startX = lcdRect.left + 20f
        val leftmostTarget = findLeftmostTargetIndex()

        for (i in 0..7) {
            val cellLeft = startX + i * cellW
            val cellRect = RectF(
                cellLeft + cellW * 0.08f,
                digitsTop,
                cellLeft + cellW * 0.92f,
                digitsBottom
            )

            if (i == 0) {
                paint.color = playerHighlight
                canvas.drawRoundRect(
                    RectF(cellRect.left - 8f, cellRect.top - 8f, cellRect.right + 8f, cellRect.bottom + 8f),
                    10f, 10f, paint
                )
            } else if (i == leftmostTarget) {
                paint.color = targetHighlight
                canvas.drawRoundRect(
                    RectF(cellRect.left - 6f, cellRect.top - 6f, cellRect.right + 6f, cellRect.bottom + 6f),
                    8f, 8f, paint
                )
            }

            drawZeroSegments(canvas, cellRect, null, isGhost = true)

            if (i == 0) {
                if (flashTargetIndex != null) {
                    drawZeroSegments(canvas, cellRect, null, isGhost = false, forceFull = true)
                } else {
                    drawZeroSegments(canvas, cellRect, playerSymbol, isGhost = false)
                }
            } else {
                if (flashTargetIndex == i) {
                    drawZeroSegments(canvas, cellRect, null, isGhost = false, forceFull = true)
                } else {
                    val sym = lane[i]
                    if (sym != null) {
                        drawZeroSegments(canvas, cellRect, sym, isGhost = false)
                    }
                }
            }
        }

        val btnTop = bezelRect.bottom + h * 0.05f
        val btnBottom = h * 0.93f
        val totalBtnW = w - padX * 2
        val gap = 24f
        val singleBtnW = (totalBtnW - gap * 2) / 3f

        btnCCW.set(padX, btnTop, padX + singleBtnW, btnBottom)
        btnOK.set(btnCCW.right + gap, btnTop, btnCCW.right + gap + singleBtnW, btnBottom)
        btnCW.set(btnOK.right + gap, btnTop, btnOK.right + gap + singleBtnW, btnBottom)

        drawButton(canvas, btnCCW, "↺ 逆時鐘", btnBg)
        drawButton(canvas, btnOK, "OK", btnOkBg)
        drawButton(canvas, btnCW, "↻ 順時鐘", btnBg)

        if (gameOver) {
            paint.color = Color.argb(190, 20, 24, 18)
            canvas.drawRect(0f, 0f, w, h, paint)

            paint.color = lcdBg
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.MONOSPACE
            paint.textSize = h * 0.13f
            canvas.drawText("GAME OVER", w / 2f, h * 0.40f, paint)

            paint.textSize = h * 0.07f
            canvas.drawText("SCORE: $score", w / 2f, h * 0.54f, paint)

            val rw = w * 0.32f
            val rh = h * 0.16f
            btnRestart.set(w / 2f - rw / 2f, h * 0.63f, w / 2f + rw / 2f, h * 0.63f + rh)
            drawButton(canvas, btnRestart, "PLAY AGAIN", btnOkBg)
        }
    }

    private fun drawStatusBar(canvas: Canvas, lcdRect: RectF) {
        val y = lcdRect.top + lcdRect.height() * 0.17f

        // 繪製 3 顆愛心（實心 ♥ 代表剩餘生命，空心 ♡ 代表已扣除）
        paint.textAlign = Paint.Align.LEFT
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = lcdRect.height() * 0.15f
        val heartSpacing = paint.textSize * 1.15f
        for (i in 0 until 3) {
            if (i < lives) {
                paint.color = heartOn
                canvas.drawText("♥", lcdRect.left + 26f + i * heartSpacing, y, paint)
            } else {
                paint.color = heartOff
                canvas.drawText("♡", lcdRect.left + 26f + i * heartSpacing, y, paint)
            }
        }

        // 繪製分數
        paint.color = segOn
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = Typeface.MONOSPACE
        paint.textSize = lcdRect.height() * 0.13f
        canvas.drawText("SCORE %04d".format(score), lcdRect.right - 26f, y, paint)
    }

    private fun drawButton(canvas: Canvas, rect: RectF, label: String, color: Int) {
        paint.color = color
        canvas.drawRoundRect(rect, 22f, 22f, paint)

        paint.color = btnTextColor
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = rect.height() * 0.36f
        val baseline = rect.centerY() - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(label, rect.centerX(), baseline, paint)
    }

    private fun drawZeroSegments(
        canvas: Canvas,
        rect: RectF,
        symbol: HalfSymbol?,
        isGhost: Boolean,
        forceFull: Boolean = false
    ) {
        val t = (rect.width() * 0.18f).coerceAtMost(rect.height() * 0.11f)
        val halfH = rect.centerY()
        val gap = t * 0.25f

        val segA = RectF(rect.left + gap, rect.top, rect.right - gap, rect.top + t)
        val segD = RectF(rect.left + gap, rect.bottom - t, rect.right - gap, rect.bottom)
        val segF = RectF(rect.left, rect.top + gap, rect.left + t, halfH - gap / 2f)
        val segB = RectF(rect.right - t, rect.top + gap, rect.right, halfH - gap / 2f)
        val segE = RectF(rect.left, halfH + gap / 2f, rect.left + t, rect.bottom - gap)
        val segC = RectF(rect.right - t, halfH + gap / 2f, rect.right, rect.bottom - gap)

        paint.color = if (isGhost) segOff else segOn

        if (isGhost || forceFull) {
            listOf(segA, segB, segC, segD, segE, segF).forEach {
                canvas.drawRoundRect(it, t * 0.3f, t * 0.3f, paint)
            }
            return
        }

        val activeSegs = when (symbol) {
            HalfSymbol.TOP -> listOf(segA, segB, segF)
            HalfSymbol.RIGHT -> listOf(segA, segB, segC, segD)
            HalfSymbol.BOTTOM -> listOf(segC, segD, segE)
            HalfSymbol.LEFT -> listOf(segA, segD, segE, segF)
            null -> emptyList()
        }
        activeSegs.forEach {
            canvas.drawRoundRect(it, t * 0.3f, t * 0.3f, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            val x = event.x
            val y = event.y
            if (gameOver) {
                if (btnRestart.contains(x, y)) {
                    startGame()
                }
            } else {
                when {
                    btnCCW.contains(x, y) -> {
                        playerSymbol = playerSymbol.rotateCCW()
                        invalidate()
                    }
                    btnCW.contains(x, y) -> {
                        playerSymbol = playerSymbol.rotateCW()
                        invalidate()
                    }
                    btnOK.contains(x, y) -> {
                        pressOK()
                    }
                }
            }
            return true
        }
        return super.onTouchEvent(event)
    }
}
