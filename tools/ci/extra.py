# Chỉ dùng khi chụp thử: màn hình đặt tiện ích lên một nền giống màn hình chính
import pathlib
R=pathlib.Path(".")
(R/"app/src/main/java/com/example/coloros17dialer/widget/WidgetThu.kt").write_text('''package com.example.coloros17dialer.widget
import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
class WidgetThu : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val d = resources.displayMetrics.density
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B4A9E.toInt(), 0xFF6B3A6E.toInt(), 0xFFC98A5A.toInt())) }
        for ((w, h) in listOf(372 to 156, 372 to 76, 200 to 150)) {
            val f = FrameLayout(this)
            f.addView(SlateGlassDialerWidgetProvider.build(this, w, h).apply(this, f))
            col.addView(f, LinearLayout.LayoutParams((w * d).toInt(), (h * d).toInt()).apply { topMargin = (26 * d).toInt() })
        }
        setContentView(col)
    }
}
''')
m=R/"app/src/main/AndroidManifest.xml"; s=m.read_text(); s=s.replace("</application>",'    <activity android:name=".widget.WidgetThu" android:exported="true"/>\n    </application>',1); m.write_text(s)
