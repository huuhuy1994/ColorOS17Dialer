-keepattributes *Annotation*
-keep class com.example.coloros17dialer.service.** { *; }
-keep class com.example.coloros17dialer.ui.glass.** {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
