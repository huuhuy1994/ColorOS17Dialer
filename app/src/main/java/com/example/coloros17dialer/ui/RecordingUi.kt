package com.example.coloros17dialer.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.example.coloros17dialer.R
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.record.CallRecorder
import com.example.coloros17dialer.core.record.CallRecording
import com.example.coloros17dialer.core.record.RecordingStore
import com.example.coloros17dialer.core.record.ShizukuBridge
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.util.formatCallDuration
import com.example.coloros17dialer.ui.glass.LiquidGlassBottomSheet
import com.example.coloros17dialer.ui.glass.UnifiedGlassTokens

/** Các tấm kính của chức năng ghi âm: lưu ý lần đầu, thiết lập và danh sách bản ghi. */
object RecordingUi {
    const val REQUEST_MIC = 4301

    fun showConsent(activity: Activity, palette: UnifiedGlassTokens.Palette, onAgree: () -> Unit) {
        LiquidGlassBottomSheet.showActions(
            context = activity,
            palette = palette,
            title = "Trước khi ghi âm",
            subtitle = "Nên báo cho người bên kia biết cuộc gọi được ghi âm và chỉ dùng bản ghi cho mục đích hợp pháp. " +
                "Bản ghi nằm trong bộ nhớ riêng của ứng dụng, không gửi đi đâu; gỡ ứng dụng thì bản ghi cũng mất.",
            actions = listOf(
                LiquidGlassBottomSheet.ActionRow(
                    R.drawable.ic_check_circle, "Tôi đã hiểu, tiếp tục", palette.accentEmerald, onAgree
                )
            )
        )
    }

    // ---- thiết lập --------------------------------------------------------------------------

    fun showSetup(activity: Activity, palette: UnifiedGlassTokens.Palette, onClosed: () -> Unit = {}) {
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        fun rebuild() {
            content.removeAllViews()
            buildSetupContent(activity, palette, content) { rebuild() }
        }
        rebuild()
        // Quay lại từ màn hình Cài đặt thì cập nhật ngay các dấu đã xong.
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused -> if (focused) rebuild() }
        val dialog = LiquidGlassBottomSheet.showContent(
            activity, palette,
            title = "Thiết lập ghi âm cuộc gọi",
            subtitle = "Chọn một trong hai cách. Có cả hai thì ứng dụng ưu tiên ghi hai chiều.",
            content = content,
            closeLabel = "Xong",
            onDismiss = onClosed
        )
        dialog.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener(focusListener)
    }

    private fun buildSetupContent(
        activity: Activity,
        palette: UnifiedGlassTokens.Palette,
        host: LinearLayout,
        refresh: () -> Unit
    ) {
        val ui = Kit(activity, palette)

        val mic = ui.card()
        mic.addView(ui.text("Cách 1 · Ghi bằng mic", 15.5f, palette.textPrimary, bold = true))
        mic.addView(
            ui.note(
                "Tiếng của bạn luôn rõ. Tiếng người bên kia chỉ rõ khi mở loa ngoài; " +
                    "đeo tai nghe thì gần như không thu được."
            )
        )
        val hasMic = CallRecorder.hasMicPermission(activity)
        ui.step(mic, "Quyền micro", hasMic, "Cho phép") {
            if (activity.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) || !micAskedBefore(activity)) {
                markMicAsked(activity)
                activity.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            } else {
                openAppInfo(activity)
            }
        }
        val hasA11y = CallRecorder.isAccessibilityEnabled(activity)
        ui.step(mic, "Trợ năng “Ghi âm cuộc gọi (Điện thoại)”", hasA11y, "Bật") {
            open(activity, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        if (!hasA11y) {
            mic.addView(
                ui.note(
                    "Mục này nằm trong Trợ năng › Ứng dụng đã tải xuống. Nếu máy báo “Cài đặt bị hạn chế”: " +
                        "mở Thông tin ứng dụng, bấm ⋮ ở góc trên, chọn “Cho phép cài đặt bị hạn chế”, rồi bật lại."
                )
            )
            mic.addView(ui.linkButton("Mở Thông tin ứng dụng") { openAppInfo(activity) })
        }
        mic.addView(
            ui.note(
                "Một số ứng dụng ngân hàng yêu cầu tắt quyền trợ năng của ứng dụng cài ngoài. " +
                    "Khi gặp thông báo đó, tắt mục trợ năng này rồi bật lại sau."
            )
        )
        host.addView(mic, ui.matchWrap())

        val two = ui.card()
        two.addView(ui.text("Cách 2 · Ghi hai chiều bằng Shizuku", 15.5f, palette.textPrimary, bold = true))
        two.addView(
            ui.note(
                "Thu thẳng tiếng cuộc gọi nên rõ cả hai bên, kể cả khi đeo tai nghe. " +
                    "Cần cài thêm ứng dụng Shizuku và bắt đầu lại nó sau mỗi lần khởi động máy."
            )
        )
        two.addView(
            ui.note(
                "Lưu ý: cách này cần bật gỡ lỗi (ADB). Từ 1/3/2026 ứng dụng ngân hàng phải tự thoát khi máy đang " +
                    "bật ADB, nên cần tắt gỡ lỗi trước khi mở ứng dụng ngân hàng; khi đó Shizuku có thể dừng theo."
            )
        )
        when (ShizukuBridge.state(activity)) {
            ShizukuBridge.State.UNSUPPORTED ->
                two.addView(ui.note("Máy này không hỗ trợ (cần Android 12 trở lên và Shizuku bản mới)."))
            ShizukuBridge.State.NOT_INSTALLED ->
                ui.step(two, "Cài Shizuku", false, "Tải") { openShizukuStore(activity) }
            ShizukuBridge.State.NOT_RUNNING -> {
                ui.step(two, "Bắt đầu Shizuku", false, "Mở") { ShizukuBridge.launchApp(activity) }
                two.addView(
                    ui.note(
                        "Trong Shizuku chọn “Bắt đầu bằng gỡ lỗi không dây”, làm theo hướng dẫn ghép nối rồi bấm Bắt đầu. " +
                            "Nếu quyền không có tác dụng, bật “Tắt giám sát quyền” trong Tùy chọn nhà phát triển."
                    )
                )
            }
            ShizukuBridge.State.NOT_GRANTED ->
                ui.step(two, "Cho phép ứng dụng dùng Shizuku", false, "Cho phép") {
                    ShizukuBridge.requestPermission { refresh() }
                }
            ShizukuBridge.State.READY -> ui.step(two, "Shizuku đã sẵn sàng", true, "") {}
        }
        host.addView(two, ui.matchWrap(12f))
    }

    private fun micAskedBefore(activity: Activity): Boolean =
        activity.getSharedPreferences("recording_ui", Activity.MODE_PRIVATE).getBoolean("mic_asked", false)

    private fun markMicAsked(activity: Activity) {
        activity.getSharedPreferences("recording_ui", Activity.MODE_PRIVATE).edit().putBoolean("mic_asked", true).apply()
    }

    private fun open(activity: Activity, intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: Throwable) {
        false
    }

    private fun openAppInfo(activity: Activity) {
        open(activity, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
    }

    private fun openShizukuStore(activity: Activity) {
        val id = ShizukuBridge.PACKAGE
        if (!open(activity, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")))) {
            open(activity, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id")))
        }
    }

    // ---- danh sách bản ghi ------------------------------------------------------------------

    /** [onlyNumbers] null: mọi bản ghi. Ngược lại chỉ hiện bản ghi của các số đã chuẩn hóa này. */
    fun showRecordings(
        activity: Activity,
        palette: UnifiedGlassTokens.Palette,
        title: String = "Bản ghi âm cuộc gọi",
        onlyNumbers: Set<String>? = null
    ) {
        val app = activity.applicationContext
        Thread {
            RecordingStore.cleanUp(app, DialerPrefs(app).recordKeepDays)
            val repo = TelecomRepository(app)
            val names = HashMap<String, String>()
            val list = RecordingStore.list(app).filter {
                onlyNumbers == null || VietnamesePhoneClassifier.normalizeNumber(it.number) in onlyNumbers
            }
            for (r in list) names.getOrPut(r.number) { displayName(repo, r.number) }
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    RecordingsSheet(activity, palette, title, list, names).show()
                }
            }
        }.start()
    }

    private fun displayName(repo: TelecomRepository, number: String): String = when {
        number.isEmpty() -> "Số ẩn / cuộc gọi nhóm"
        else -> repo.findContactNameByNumber(number) ?: VietnamesePhoneClassifier.formatDisplayNumber(number)
    }

    /** Vài khối dựng giao diện dùng chung trong tệp này. */
    private class Kit(val activity: Activity, val palette: UnifiedGlassTokens.Palette) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()

        fun matchWrap(top: Float = 0f) = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(top) }

        fun card() = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 20f, rimStrength = 0.7f)
        }

        fun text(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

        fun note(value: String) = text(value, 12.5f, palette.textSecondary).apply {
            setPadding(0, dp(4f), 0, dp(6f))
        }

        fun linkButton(label: String, onClick: () -> Unit) = text(label, 13f, palette.accentCobalt, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 14f)
            setOnClickListener { onClick() }
            UnifiedGlassTokens.attachSpringPress(this)
        }

        fun step(host: LinearLayout, title: String, done: Boolean, action: String, onClick: () -> Unit) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6f), 0, dp(6f))
            }
            row.addView(
                ImageView(activity).apply {
                    setImageResource(if (done) R.drawable.ic_check_circle else R.drawable.ic_status_warning)
                    setColorFilter(if (done) palette.accentEmerald else palette.accentAmber)
                },
                LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { marginEnd = dp(10f) }
            )
            row.addView(
                text(title, 14f, palette.textPrimary),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (!done) {
                row.addView(
                    linkButton(action, onClick),
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = dp(10f) }
                )
            }
            host.addView(row, matchWrap())
        }

        fun circle(iconRes: Int, tint: Int, description: String, onClick: () -> Unit) = FrameLayout(activity).apply {
            background = UnifiedGlassTokens.glassCard(palette, d, radiusDp = 21f, tintColor = tint, tintStrength = 0.24f)
            contentDescription = description
            addView(
                ImageView(activity).apply {
                    setImageResource(iconRes)
                    setColorFilter(tint)
                },
                FrameLayout.LayoutParams(dp(19f), dp(19f), Gravity.CENTER)
            )
            setOnClickListener { onClick() }
            UnifiedGlassTokens.attachSpringPress(this)
        }
    }

    private class RecordingsSheet(
        private val activity: Activity,
        private val palette: UnifiedGlassTokens.Palette,
        private val title: String,
        list: List<CallRecording>,
        private val names: Map<String, String>
    ) {
        private val ui = Kit(activity, palette)
        private val items = list.toMutableList()
        private val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        private val handler = Handler(Looper.getMainLooper())
        private var shown = PAGE

        private var player: MediaPlayer? = null
        private var playing: CallRecording? = null
        private var speed = 1f
        private var seekBar: SeekBar? = null
        private var timeTv: TextView? = null
        private var dragging = false

        private val tick = object : Runnable {
            override fun run() {
                val p = player ?: return
                try {
                    if (!dragging) {
                        seekBar?.progress = p.currentPosition
                        timeTv?.text = "${formatCallDuration(p.currentPosition.toLong())} / ${formatCallDuration(p.duration.toLong())}"
                    }
                } catch (_: Throwable) {
                    return
                }
                handler.postDelayed(this, 250L)
            }
        }

        fun show() {
            render()
            val subtitle = if (items.isEmpty()) {
                "Chưa có bản ghi nào. Trong cuộc gọi, bấm ô “Ghi âm” để bắt đầu."
            } else {
                "${items.size} bản ghi · ${Formatter.formatShortFileSize(activity, RecordingStore.totalBytes(items))}"
            }
            LiquidGlassBottomSheet.showContent(
                activity, palette, title, subtitle, content, "Đóng", onDismiss = { stopPlayer() }
            )
        }

        private fun render() {
            content.removeAllViews()
            seekBar = null
            timeTv = null
            for (r in items.take(shown)) content.addView(row(r), ui.matchWrap(8f))
            if (items.size > shown) {
                content.addView(ui.linkButton("Xem thêm ${items.size - shown} bản ghi") {
                    shown += PAGE
                    render()
                }, ui.matchWrap(10f))
            }
        }

        private fun row(r: CallRecording): View {
            val active = playing === r
            val box = ui.card()
            val top = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            val isRunning = active && player?.isPlaying == true
            val play = ui.circle(
                if (isRunning) R.drawable.ic_pause else R.drawable.ic_play,
                palette.accentEmerald,
                if (isRunning) "Tạm dừng" else "Nghe"
            ) { toggle(r) }
            top.addView(play, LinearLayout.LayoutParams(ui.dp(42f), ui.dp(42f)).apply { marginEnd = ui.dp(12f) })
            val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            col.addView(ui.text(names[r.number] ?: r.number, 15f, palette.textPrimary, bold = true).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val time = DateUtils.formatDateTime(
                activity, r.startedAtMs,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH
            )
            val kind = if (r.incoming) "Gọi đến" else "Gọi đi"
            val engine = if (r.twoWay) "hai chiều" else "bằng mic"
            col.addView(ui.text("$kind · $time · ${formatCallDuration(r.durationMs)} · $engine", 12f, palette.textSecondary))
            top.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(
                ui.circle(R.drawable.ic_sliders, palette.textSecondary, "Tùy chọn bản ghi") { showOptions(r) },
                LinearLayout.LayoutParams(ui.dp(42f), ui.dp(42f)).apply { marginStart = ui.dp(8f) }
            )
            box.addView(top, ui.matchWrap())
            if (active) box.addView(playerRow(), ui.matchWrap(8f))
            return box
        }

        private fun playerRow(): View {
            val line = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            val bar = SeekBar(activity).apply {
                max = player?.duration?.coerceAtLeast(1) ?: 1
                progress = player?.currentPosition ?: 0
                progressTintList = android.content.res.ColorStateList.valueOf(palette.accentEmerald)
                thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                contentDescription = "Vị trí đang nghe"
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                        if (fromUser) timeTv?.text = formatCallDuration(value.toLong())
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) {
                        dragging = true
                    }

                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        dragging = false
                        try {
                            player?.seekTo(sb?.progress ?: 0)
                        } catch (_: Throwable) {
                        }
                    }
                })
            }
            seekBar = bar
            line.addView(bar, LinearLayout.LayoutParams(0, ui.dp(40f), 1f))
            val t = ui.text("", 11.5f, palette.textSecondary)
            timeTv = t
            line.addView(t)
            line.addView(
                ui.linkButton(speedLabel()) {
                    speed = when (speed) {
                        1f -> 1.5f
                        1.5f -> 2f
                        else -> 1f
                    }
                    applySpeed()
                    render()
                },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = ui.dp(8f) }
            )
            return line
        }

        private fun speedLabel() = if (speed == 1f) "1x" else if (speed == 2f) "2x" else "1,5x"

        /** Đổi tốc độ khi đang phát; lúc tạm dừng thì áp dụng ở lần phát kế tiếp. */
        private fun applySpeed() {
            val p = player ?: return
            try {
                if (p.isPlaying) p.playbackParams = p.playbackParams.setSpeed(speed)
            } catch (_: Throwable) {
            }
        }

        private fun toggle(r: CallRecording) {
            val current = player
            if (playing === r && current != null) {
                try {
                    if (current.isPlaying) {
                        current.pause()
                    } else {
                        current.start()
                        applySpeed()
                    }
                } catch (_: Throwable) {
                }
                render()
                return
            }
            stopPlayer()
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                p.setDataSource(r.file.absolutePath)
                p.setOnCompletionListener {
                    try {
                        it.seekTo(0)
                    } catch (_: Throwable) {
                    }
                    render()
                }
                p.prepare()
                p.start()
                player = p
                playing = r
                applySpeed()
                handler.post(tick)
            } catch (_: Throwable) {
                p.release()
                Toast.makeText(activity, "Không mở được bản ghi này", Toast.LENGTH_SHORT).show()
            }
            render()
        }

        private fun stopPlayer() {
            handler.removeCallbacks(tick)
            player?.release()
            player = null
            playing = null
        }

        private fun showOptions(r: CallRecording) {
            val name = names[r.number] ?: r.number
            val actions = ArrayList<LiquidGlassBottomSheet.ActionRow>()
            if (r.number.isNotEmpty()) {
                actions.add(LiquidGlassBottomSheet.ActionRow(R.drawable.ic_phone_filled, "Gọi lại", palette.accentEmerald) {
                    TelecomRepository(activity).placeCall(r.number)
                })
            }
            actions.add(LiquidGlassBottomSheet.ActionRow(R.drawable.ic_share_vcard, "Chia sẻ", palette.accentCobalt) {
                if (!RecordingStore.share(activity, r)) {
                    Toast.makeText(activity, "Không chia sẻ được bản ghi", Toast.LENGTH_SHORT).show()
                }
            })
            actions.add(LiquidGlassBottomSheet.ActionRow(R.drawable.ic_backup_json, "Lưu ra thư mục Music của máy") {
                val app = activity.applicationContext
                Thread {
                    val ok = RecordingStore.exportToMusic(app, r, name)
                    handler.post {
                        Toast.makeText(
                            app,
                            if (ok) "Đã lưu vào ${RecordingStore.EXPORT_PATH}" else "Không lưu được. Kiểm tra dung lượng trống.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.start()
            })
            actions.add(LiquidGlassBottomSheet.ActionRow(R.drawable.ic_trash_delete, "Xóa bản ghi", palette.accentCoral) {
                confirmDelete(r, name)
            })
            LiquidGlassBottomSheet.showActions(activity, palette, name, formatCallDuration(r.durationMs), actions)
        }

        private fun confirmDelete(r: CallRecording, name: String) {
            LiquidGlassBottomSheet.showActions(
                activity, palette, "Xóa bản ghi với $name?", "Xóa rồi không lấy lại được.",
                listOf(
                    LiquidGlassBottomSheet.ActionRow(R.drawable.ic_trash_delete, "Xóa", palette.accentCoral) {
                        if (playing === r) stopPlayer()
                        if (RecordingStore.delete(r)) items.remove(r)
                        render()
                    }
                )
            )
        }

        private companion object {
            const val PAGE = 60
        }
    }
}
